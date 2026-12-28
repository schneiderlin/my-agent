(ns com.zihao.my-agent-missionary.admin
  "Administrator console boundary.

   One privileged role with no second tier: cross-account session, trace and
   media reads plus account and provider administration. Reads over another
   account are authorized by the role alone and are not audited; see
   `docs/decisions/missionary-admin-console.md`.

   The session list here is a one-shot page over session summary rows, not a live
   index. Live thread reading stays on the flow connection: the browser
   subscribes to `:agent/session` with a target `:user-id`."
  (:require [clojure.string :as str]
            [com.zihao.agent-account.interface :as account]
            [com.zihao.agent-model.interface :as models]
            [com.zihao.agent-model.interface.provider-presets :as provider-presets]
            [com.zihao.my-agent-missionary.json :as json])
  (:import [java.time LocalDate LocalTime ZoneOffset]
           [java.time.format DateTimeParseException]))

(def ^:private page-size 50)
(def ^:private max-body 16384)

(defn- fail! [status code]
  (throw (ex-info (name code) {:status status :code code})))

;; Request bodies arrive with wire (snake_case) keys; the console reads the same
;; kebab-case keywords the rest of the Server uses.
(defn- kebab-keys [value]
  (cond
    (map? value) (into {} (map (fn [[k v]] [(keyword (str/replace (name k) "_" "-"))
                                            (kebab-keys v)])) value)
    (vector? value) (mapv kebab-keys value)
    :else value))

;; ---------------------------------------------------------------------------
;; Account views

(defn- primary-identity
  "The identity a list shows beside a label. GitHub first, the same order the
   Runner account display uses."
  [identities]
  (or (some #(when (= "github" (:kind %)) %) identities)
      (first identities)))

(defn- account-view
  [{:keys [user_id label role active created_at identities]} providers]
  (let [{:keys [kind value]} (primary-identity identities)]
    {:user_id user_id
     :identity_type (or kind "account")
     :identity_value (or value user_id)
     :identities (vec (or identities []))
     :admin_label label
     :admin (= "admin" role)
     :active (= 1 active)
     :created_at created_at
     :providers providers}))

(defn- provider-status [provider]
  {:provider (:id provider)
   :name (:name provider)
   :configured (boolean (:credential-present? provider))})

(defn- provider-views
  "Offer preset rows even before the account has a catalogue. Only return key status."
  [model-store uid]
  (let [providers (models/list-providers model-store uid)
        presets (mapv (fn [preset]
                        (-> (provider-status (provider-presets/matching-provider preset providers))
                            (assoc :preset-id (:id preset) :name (:name preset))))
                      provider-presets/presets)
        preset-provider-ids (set (keep :provider presets))]
    (into presets (comp (remove #(preset-provider-ids (:id %))) (map provider-status))
          providers)))

(defn- save-provider-key!
  [model-store uid {:keys [provider preset-id api-key] :as data}]
  (when-not (and (contains? data :api-key)
                 (or (and (nil? preset-id) (string? provider))
                     (and (nil? provider) (string? preset-id))))
    (fail! 400 :invalid_provider))
  (let [matches? (if preset-id #(= preset-id (:preset-id %)) #(= provider (:provider %)))]
    ;; Recheck the catalogue at write time so a repeated first save updates the
    ;; same provider rather than creating another provider and default model.
    (locking model-store
      (let [status (or (some #(when (matches? %) %) (provider-views model-store uid))
                       (fail! 404 :provider_not_found))]
        (if-let [id (:provider status)]
          (do (models/set-credential! model-store uid id api-key)
              (assoc status :configured (some? api-key)))
          (let [created (models/create-provider! model-store uid {:preset-id preset-id} api-key)]
            (assoc (provider-status created) :preset-id preset-id)))))))

;; ---------------------------------------------------------------------------
;; Session page

(defn- day-bound
  "\"YYYY-MM-DD\" to the first or last millisecond of that UTC day."
  [value end?]
  (when (and (string? value) (not (str/blank? value)))
    (try
      (let [date (LocalDate/parse value)
            local (if end? (.atTime date (LocalTime/of 23 59 59 999000000))
                        (.atStartOfDay date))]
        (.toEpochMilli (.toInstant local ZoneOffset/UTC)))
      (catch DateTimeParseException _ (fail! 400 :invalid_filter)))))

(defn- filters-of
  "Console filters from the request body. Blank means absent; an unparseable
   date is a client error rather than a silently dropped filter."
  [request]
  (let [archive (:archive request)
        _ (when-not (or (nil? archive) (= "" archive)
                        (contains? #{"active" "archived" "all"} archive))
            (fail! 400 :invalid_filter))
        tag-ids (:tag-ids request)
        _ (when-not (or (nil? tag-ids)
                        (and (vector? tag-ids) (every? string? tag-ids)))
            (fail! 400 :invalid_filter))
        filters {:query (or (:query request) "")
                 :user-id (or (:user-id request) "")
                 :tag-ids (vec (or tag-ids []))
                 :archive (if (str/blank? archive) "active" archive)
                 :created-from (day-bound (:created-from request) false)
                 :created-to (day-bound (:created-to request) true)
                 :updated-from (day-bound (:updated-from request) false)
                 :updated-to (day-bound (:updated-to request) true)}
        {:keys [created-from created-to updated-from updated-to]} filters]
    (when (and created-from created-to (> created-from created-to))
      (fail! 400 :invalid_filter))
    (when (and updated-from updated-to (> updated-from updated-to))
      (fail! 400 :invalid_filter))
    filters))

(defn- summary-matches?
  [{:keys [query user-id tag-ids archive created-from created-to updated-from updated-to]} row]
  (let [title (str/lower-case (or (:title row) ""))
        needle (str/lower-case (str/trim query))
        activity-at (or (:activity-at row) 0)
        created-at (or (:created-at row) 0)]
    (and (or (str/blank? needle) (str/includes? title needle))
         (or (str/blank? user-id) (= user-id (:user-id row)))
         ;; Selected tags narrow the page: every one of them must be present.
         (or (empty? tag-ids)
             (let [present (into #{} (map :id) (:tags row))]
               (every? present tag-ids)))
         (case archive
           "archived" (true? (:archived? row))
           "all" true
           (not (true? (:archived? row))))
         (or (nil? created-from) (<= created-from created-at))
         (or (nil? created-to) (<= created-at created-to))
         (or (nil? updated-from) (<= updated-from activity-at))
         (or (nil? updated-to) (<= activity-at updated-to)))))

(defn- newer-first
  "Activity descends, then id descends so equal millisecond stamps still page
   deterministically."
  [a b]
  (let [x (or (:activity-at a) 0), y (or (:activity-at b) 0)]
    (cond (> x y) -1 (< x y) 1 :else (compare (str (:id b)) (str (:id a))))))

(defn- cursor-of [row]
  {:updated_at (or (:activity-at row) 0) :thread_id (:id row)})

(defn- cursor-index
  "Position of the cursor row in one filtered, ordered page of rows."
  [rows updated-at thread-id]
  (first (keep-indexed (fn [index row]
                         (when (and (= updated-at (or (:activity-at row) 0))
                                    (= thread-id (:id row)))
                           index))
                       rows)))

(defn- slice-page
  "Keyset page over an in-memory, newest-first vector. Cursors are page edges:
   `:previous_cursor` is the page's first row and `:next_cursor` its last, which
   is what the console round-trips through the URL."
  [rows cursor direction size]
  (let [previous? (= "previous" direction)
        index (when cursor
                (cursor-index rows (some-> (:updated-at cursor) str parse-long)
                              (:thread-id cursor)))
        _ (when (and cursor (nil? index)) (fail! 400 :invalid_cursor))
        start (if previous?
                (if index (max 0 (- index size)) 0)
                (if index (inc index) 0))
        stop (if previous? (or index 0) (min (count rows) (+ start size)))
        page (subvec rows start stop)]
    {:rows page
     :next_cursor (when (and (if previous? (pos? stop) (< stop (count rows)))
                             (seq page))
                    (cursor-of (peek page)))
     :previous_cursor (when (and (pos? start) (seq page)) (cursor-of (first page)))}))

(defn- tag-catalogue
  "The tags this console can filter by: every tag that appears on any Thread row,
   deduplicated by id and labelled with its owning account. A tag nobody uses
   would filter to nothing, so it is not offered."
  [rows]
  (->> rows
       (mapcat (fn [row] (map #(assoc % :user_id (:user-id row)) (:tags row))))
       (reduce (fn [acc tag] (if (contains? acc (:id tag)) acc (assoc acc (:id tag) tag))) {})
       vals
       (sort-by (fn [{:keys [name]}] [(str/lower-case (str name)) (str name)]))
       vec))

(defn- thread-view [account row]
  {:thread_id (:id row)
   :user_id (:user-id row)
   :title (or (:title row) "")
   :created_at (or (:created-at row) 0)
   :updated_at (or (:activity-at row) 0)
   :archived_at (when (true? (:archived? row)) (or (:activity-at row) 0))
   ;; Resolved here because the console reads other owners' vocabularies.
   :tags (vec (:tags row))
   :identity_type (:identity_type account)
   :identity_value (:identity_value account)
   :admin_label (:admin_label account)
   :account_active (boolean (:active account))})

(defn session-page
  "One filtered, newest-first page of every account's session summaries.

   `rows` is `agent-session`'s administrator summary read; `accounts` is the
   account projection used for the sidebar and the per-thread account columns.
   The three-arity form is the wire behaviour; the size argument exists so paging
   tests do not need fifty fixtures."
  ([rows accounts request] (session-page rows accounts request page-size))
  ([rows accounts request size]
   (let [catalogue (tag-catalogue rows)
         filters (filters-of request)
         direction (if (= "previous" (:cursor-direction request)) "previous" "next")
         cursor (when (:cursor-thread-id request)
                  {:updated-at (:cursor-updated-at request)
                   :thread-id (:cursor-thread-id request)})
         matching (->> rows (filter #(summary-matches? filters %)) (sort newer-first) vec)
         {:keys [rows next_cursor previous_cursor]} (slice-page matching cursor direction size)
         index (into {} (map (fn [view] [(:user_id view) view])) accounts)]
     {:threads (mapv (fn [row] (thread-view (get index (:user-id row)) row)) rows)
      :accounts (mapv #(select-keys % [:user_id :identity_type :identity_value
                                       :admin_label :active])
                      accounts)
      :tag_catalogue catalogue
      :next_cursor next_cursor
      :previous_cursor previous_cursor})))

;; ---------------------------------------------------------------------------
;; Boundary

(defn- asset-request
  "\"/api/admin/assets/<user>/<image>/raw\" to [user-id image-id]."
  [uri]
  (let [parts (str/split uri #"/")]
    (when (and (= 7 (count parts))
               (= ["api" "admin" "assets"] (subvec parts 1 4))
               (= "raw" (peek parts))
               (not (str/blank? (nth parts 4)))
               (not (str/blank? (nth parts 5))))
      [(nth parts 4) (nth parts 5)])))

(defn- image-response [{:keys [media_type bytes]}]
  {:status 200
   :headers {"content-type" media_type
             "cache-control" "no-store"
             "x-content-type-options" "nosniff"}
   :body bytes})

(defn service
  "host supplies the trusted handles this surface reads: the account authority,
   the model store, the administrator summary read, the media read that ignores
   ownership, and the bounded JSON body reader."
  [{:keys [accounts models summaries read-image input]}]
  (letfn [(account-views [actor]
            (mapv (fn [{:keys [user_id] :as user}]
                    (account-view user (provider-views models user_id)))
                  (account/admin-accounts accounts actor)))
          (one-account [actor uid]
            (or (some #(when (= uid (:user_id %)) %) (account-views actor))
                (fail! 404 :user_not_found)))
          (create-account! [actor data]
            (let [{:keys [identity-type identity-value]} data]
              (when-not (and (string? identity-type) (string? identity-value))
                (fail! 400 :invalid_identity))
              (let [uid (:user_id (account/create-user! accounts actor {:label ""}))]
                (account/bind-identity! accounts actor uid identity-type identity-value)
                (one-account actor uid))))
          (unknown! [] (fail! 404 :not_found))]
    (fn [actor request]
      (let [uri (:uri request)
            method (:request-method request)]
        (when (str/starts-with? uri "/api/admin/")
          ;; Checked before any read or write, and before parsing input.
          (account/require-admin! accounts actor)
          (if-let [[target-id image-id] (asset-request uri)]
            (if (= :get method)
              (let [image (read-image image-id)]
                (when-not (= target-id (:user-id image)) (fail! 404 :image_not_found))
                (image-response image))
              (fail! 405 :method_not_allowed))
            (cond
              (and (= :get method) (= "/api/admin/accounts" uri))
              (json/response 200 (account-views actor))

              (and (= :post method) (= "/api/admin/accounts" uri))
              (json/response 201 (create-account! actor (kebab-keys (input request max-body))))

              (and (= :post method) (= "/api/admin/account/status" uri))
              (let [{:keys [user-id active]} (kebab-keys (input request max-body))]
                (when-not (boolean? active) (fail! 400 :invalid_active))
                (account/set-active! accounts actor user-id active)
                (json/response 200 (one-account actor user-id)))

              (and (= :post method) (= "/api/admin/account/label" uri))
              (let [{:keys [user-id admin-label]} (kebab-keys (input request max-body))]
                (account/set-label! accounts actor user-id admin-label)
                (json/response 200 (one-account actor user-id)))

              (and (= :post method) (= "/api/admin/api-key" uri))
              (let [{:keys [user-id] :as data} (kebab-keys (input request max-body))]
                (when-not (some #(= user-id (:user_id %)) (account/admin-accounts accounts actor))
                  (fail! 404 :user_not_found))
                (json/response 200 (save-provider-key! models user-id data)))

              (and (= :post method) (= "/api/admin/threads" uri))
              (json/response 200
                             (session-page (summaries) (account-views actor)
                                           (kebab-keys (input request max-body))))

              :else (unknown!))))))))
