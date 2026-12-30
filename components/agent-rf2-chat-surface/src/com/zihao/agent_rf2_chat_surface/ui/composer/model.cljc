(ns com.zihao.agent-rf2-chat-surface.ui.composer.model
  "Composer state and intent.

   The input's text lives in the token input element, not here. What this
   namespace keeps per Thread is a **checkpoint**: the last value committed at a
   boundary (the element going away, a blur, a pause, a send). It is read once to
   seed a fresh element and never rendered, because re-frame2 drains a queued
   dispatch in a later macrotask — a model copy is always one turn behind the
   text on screen.

   The composer decides three things: which suggestions the Thread's own data can
   offer, which command an action becomes, and what a send is worth as text (the
   caller hands the text over; the element's codec produced it)."
  (:require
   [clojure.string :as str]
   [com.zihao.agent-rf2-chat-surface.model :as chat-model]
   [com.zihao.agent-rf2-chat-surface.preferences :as preferences]
   [com.zihao.agent-rf2-chat-surface.host.intent :as host-intent]
   [com.zihao.agent-rf2-chat-surface.host.model :as host]
   [com.zihao.agent-rf2-chat-surface.session.model :as session]
   [com.zihao.agent-rf2-chat-surface.ui.composer.reference :as reference]
   [com.zihao.agent-rf2-chat-surface.ui.composer.paths :as paths]))

(def set-draft-action "composer/set-draft")  ;; kept for hosts that reference the name
(def submit-action "composer/submit")
(def cancel-action "composer/cancel")
(def upload-images-action "composer/upload-images")
(def remove-attachment-action "composer/remove-attachment")

(def ^:private token-trigger-by-type
  "How one token is written back into plain text.

   The submitted text is what the model reads, so a token's serialized form is the
   same shape this composer has always produced: `@path`, `$skill`, `/command`."
  {"file" "@"
   "mention" "@"
   "skill" "$"
   "command" "/"
   "slash" "/"})

(def skill-trigger
  "The declarative `$` trigger: the Thread's own frozen skill catalog lists the
   suggestions, so no request is involved."
  {:char "$" :type "skill" :source :skill})

(def default-state
  {:draft []                            ; checkpoint, not the live text
   :draft-revision 0                    ; bumped when someone *puts* a draft in the box
   :submit-pending? false
   :cancel-pending? false
   :error nil
   :attachments []
   :uploading-images? false
   :input-revision 0
   :last-intent nil})

(defn normalize-id
  [value]
  (cond
    (keyword? value) (name value)
    (string? value) value
    (nil? value) nil
    :else (str value)))

(defn blank->nil
  [value]
  (let [value* (some-> value normalize-id str/trim)]
    (when-not (str/blank? value*)
      value*)))

;; ---------------------------------------------------------------------------
;; The draft value. A token is a map the token input owns the identity of; this
;; namespace only needs its type (to serialize it) and its label/value.

(defn- draft-token
  [value]
  (when-let [value* (blank->nil (:value value))]
    ;; Everything the token input put on the token (its id, status and data) rides
    ;; along: the caller hands the same value back, and a dropped field would make
    ;; the element see a different value than the one it just produced.
    (let [type (or (blank->nil (:type value)) "file")]
      (assoc value
             :type type
             :value value*
             :label (or (blank->nil (:label value))
                        (str (get token-trigger-by-type type "") value*))))))

(defn- draft-segment
  [segment]
  (cond
    (string? segment) (when (seq segment) segment)
    (map? segment) (draft-token segment)
    (nil? segment) nil
    :else (blank->nil segment)))

(defn draft-value
  "The draft as a token value: strings for plain text, token maps for references.

   A host that hands over a plain string draft (`:composer-default-draft`, a
   restored draft) becomes one text segment; anything unreadable is dropped."
  [value]
  (cond
    (string? value) (vec (remove nil? [(when (seq value) value)]))
    (sequential? value) (vec (keep draft-segment value))
    :else []))

(defn token-text
  "Serialize the stable address, not the chip's display title."
  [token]
  (when (map? token)
    (let [type (normalize-id (:type token))
          value (normalize-id (:value token))]
      (if (= type "thread")
        (reference/text value)
        (str (get token-trigger-by-type type "") value)))))

#?(:cljs
   (defn draft-from-js
     "One token value as Clojure data.

     The input element hands over plain JS (a `value` property, a `valuechange`
     detail), so the read side keywordizes its keys: a token whose `:value` arrived
     as the string key `\"value\"` would read as an empty token and vanish from
     the draft."
     [value]
     (when (some? value)
       (try
         (js->clj value :keywordize-keys true)
         (catch :default _ nil)))))

(defn draft-text
  "What a caller sends for this value, using the same codec the element uses.

   Only for callers that do not hold the element (tests, a host that seeds a
   draft); the composer takes the text from the element at submit time."
  [draft]
  (->> (draft-value draft)
       (map (fn [segment]
              (if (map? segment) (token-text segment) segment)))
       (apply str)))

(defn has-content?
  "Whether a value holds anything worth sending: a token, or text that is not blank.

  The element owns the text, so this only ever answers for a value it handed over.
  It is what keeps a send button from offering a send the command would refuse."
  [value]
  (boolean (some (fn [segment]
                   (if (map? segment)
                     (some? (blank->nil (token-text segment)))
                     (some? (blank->nil segment))))
                 (draft-value value))))

(defn box-content
  "Whether the box holds anything to send, from what the element last reported.

  `report` is `[seed-key has-content?]`, the last change the element reported and
  the seed identity it described. A seed written onto a freshly mounted element
  changes nothing, so it reports nothing: a key with no report of its own answers
  from the seed, which is exactly what that element was mounted with."
  [report {:keys [value-key draft-seed]}]
  (let [[reported-key reported-content] report]
    (if (and (some? reported-key) (= reported-key value-key))
      (boolean reported-content)
      (has-content? draft-seed))))

(defn attachments-value
  [value]
  (if (sequential? value)
    (vec (filter map? value))
    []))

(declare module-state update-local update-local-for-thread)

(defn active-thread-id
  [state]
  (chat-model/current-active-thread-id state))

(defn- model-info [state thread-id]
  (let [row (or (get-in (session/data state session/index-key) [:sessions thread-id])
                (get-in state [:thread-details-by-id thread-id]))
        config (get-in (session/current state) [:metadata :config])
        id (or (blank->nil (:model-id row)) (blank->nil (:model-id config)))
        ;; Display names can be identical across accounts. Never infer an account
        ;; from the label or reuse an older session binding after a model change.
        model (when id (some #(when (= id (:id %)) %) (:models state)))
        frozen (when (= id (:model-id config)) config)
        label (or (blank->nil (:name model)) (blank->nil (:model-label row))
                  (blank->nil (:name frozen)) (blank->nil (:remote-model frozen)))
        plan? (= "chatgpt-plan" (normalize-id (:provider-source (or model frozen))))
        account (when plan? (some #(when (= (:provider-id (or model frozen)) (str "chatgpt-plan:" (:id %))) %)
                                  (:plan-accounts state)))
        error (:plan-error (session/current state))
        problem (when (and plan? (= id (:model-id error)))
                  (cond
                    (#{"usage_limit_reached" "subscription_sharing_usage_limit_exceeded"} (:chatgpt-code error)) :quota
                    (= "Authentication" (normalize-id (:category error))) :auth))]
    (when (or id label)
      (cond-> {:label (or label id)
       :provider (or (:label account) (blank->nil (:provider-label model)) (blank->nil (:provider-label frozen))
                     (when plan? "ChatGPT") (blank->nil (:provider-id model)))
       :connection (cond
                     (or (:models-error state) (:models-loading? state) (nil? (:models state))) :unknown
                     (nil? model) :unavailable
                     (false? (:credential-present? model)) :unavailable
                     (or plan? (:credential-present? model)) :connected
                     :else :unknown)
       :chatgpt-plan? plan?}
        (:email account) (assoc :email (:email account))
        problem (assoc :problem problem)))))

(defn module-state-for-thread
  [state thread-id]
  (let [local (merge default-state
                     (when-let [thread-id (blank->nil thread-id)]
                       (paths/root state thread-id)))]
    (assoc local
           :draft (draft-value (:draft local))
           :attachments (attachments-value (:attachments local)))))

(defn module-state
  [state]
  (module-state-for-thread state (active-thread-id state)))

(defn active-thread-execution-available?
  [state]
  (if (session/enabled? state)
    (let [resource (session/resource state (session/read-key state (active-thread-id state)))]
      (and (= :success (:status resource))
           (not (get-in resource [:data :execution-held?]))
           (not (contains? #{:stopped :cancelled :failed} (get-in resource [:data :status])))))
    (not (false? (:execution-available? (chat-model/resolved-active-thread state))))))

(defn authoritative-submitting?
  [state]
  (if (session/enabled? state)
    (boolean (session/current-turn (session/current state)))
    (boolean (or (:submitting? state)
                 (get-in state [:ui :submitting?])))))

(defn- update-local-for-thread
  [state thread-id f & args]
  (if-let [thread-id (blank->nil thread-id)]
    (apply paths/update-root
           state
           thread-id
           (fn [local & f-args]
             (apply f (merge default-state (or local {})) f-args))
           args)
    state))

(defn- update-local
  [state f & args]
  (apply update-local-for-thread state (active-thread-id state) f args))

(defn- record-intent
  [state intent]
  (update-local state assoc :last-intent intent))

;; ---------------------------------------------------------------------------
;; Suggestions. The composer offers what the Thread already says about itself;
;; it never invents a vocabulary of its own.

(defn skill-items
  "The active Thread's frozen skill catalog as suggestion items.

   The Session freezes the merged catalog at creation (`[:metadata :config
   :creation-context :skills]`), and the details surface reads the same rows, so
   the composer cannot advertise a skill the Thread does not have."
  [state]
  (->> (get-in (session/current state) [:metadata :config :creation-context :skills])
       (keep (fn [skill]
               (when-let [name (blank->nil (:name skill))]
                 {:value name
                  :label (str "$" name)
                  :keywords (vec (keep blank->nil [(:description skill)
                                                   (:scope skill)
                                                   (:source skill)]))})))
       (reduce (fn [items item]
                 (if (some #(= (:value item) (:value %)) items)
                   items
                   (conj items item)))
               [])
       vec))

(defn filter-items
  "The items a suggestion menu shows for one query.

   A loaded list is not filtered by the element, so the source narrows it here:
   label first, then the item's own keywords."
  [items query]
  (let [query* (str/lower-case (or (some-> query str) ""))]
    (if (str/blank? query*)
      (vec items)
      (->> items
           (filter (fn [item]
                     (or (str/includes? (str/lower-case (or (:label item) "")) query*)
                         (some #(str/includes? (str/lower-case %) query*) (:keywords item)))))
           vec))))

(def thread-trigger {:char "@" :type "thread" :source :thread :spaces true})

(defn thread-items [state]
  ;; Search the account index, not the filtered sidebar. Archived Threads
  ;; remain addressable, as in session/thread-id-by-handle.
  (let [rows (if (session/enabled? state)
               (vals (:sessions (session/data state session/index-key)))
               (:threads state))]
    (->> rows
         (sort-by #(or (:created-at %) 0) >)
         (keep (fn [row]
                 (when-let [{:keys [value label] :as token} (reference/token row)]
                   {:value value :token token
                    :label (if (= label value) value (str label " · " value))
                    :keywords (vec (keep blank->nil [(:id row)]))})))
         vec)))

(defn pasted-reference [items text]
  (when (str/starts-with? text "[Thread: ")
    (some #(when (= text (reference/text (:value %))) (:token %)) items)))

(defn triggers-for
  "The triggers a given item set can open.

   A trigger whose source has nothing to offer is not declared at all, so no kind
   can pop an empty list."
  [skill-items thread-items]
  (cond-> []
    (seq skill-items) (conj skill-trigger)
    (seq thread-items) (conj thread-trigger)))

(defn completion-triggers
  "The triggers the active Thread can open."
  [state]
  (triggers-for (skill-items state) (thread-items state)))

(defn completion-sources
  "The sources behind `completion-triggers`, as `{source-key (fn [query context] items)}`.

  The items are passed by value: the render model is rebuilt whenever the Thread
  or its catalog changes, and the binding re-reads these options on every render,
  so a fresh map per render is how a Thread switch reaches the menu."
  ([skill-items] (completion-sources skill-items nil))
  ([skill-items thread-items]
   (cond-> {}
     (seq skill-items) (assoc :skill (fn [query _] (filter-items skill-items query)))
     (seq thread-items) (assoc :thread (fn [query _] (filter-items thread-items query))))))

;; ---------------------------------------------------------------------------
;; The draft checkpoint. The text lives in the token input; these are the few
;; moments worth a snapshot in state.

(defn checkpoint-draft
  "Stores one value as the Thread's draft checkpoint.

   Called at a boundary the element cannot survive on its own: it is going away
   (a Thread switch, a route change), it lost focus, the reader paused, or the
   message was sent. An unchanged value writes nothing, so boundaries that fire
   twice (blur then unmount) cost nothing."
  [state thread-id value]
  (let [thread-id (blank->nil thread-id)
        value (draft-value value)]
    (if (or (nil? thread-id)
            (= value (:draft (module-state-for-thread state thread-id))))
      state
      (update-local-for-thread state thread-id assoc
                               :draft value
                               :error nil))))

(defn- set-draft-for-thread
  "Puts one value in one Thread's box as a host write: the value plus a new seed.

   Unlike `checkpoint-draft` this advances `:draft-revision`, which is part of the
   seed identity — that is what tells a mounted input \"this is a new value for the
   same Thread\" and makes it take the value."
  [state thread-id value]
  (-> (checkpoint-draft state thread-id value)
      (update-local-for-thread thread-id update :draft-revision (fnil inc 0))))

(defn set-draft
  "Puts one value in the active Thread's box: a host prefill, a reset, a restore."
  [state value]
  (set-draft-for-thread state (active-thread-id state) value))

(defn- default-draft
  "The value the box falls back to: the host's configured default, or empty."
  [state]
  (draft-value (:composer-default-draft (host/host-config state))))

(defn- submit-attachments
  [state]
  (attachments-value (:attachments (module-state state))))

(defn context-reference-names
  [text]
  (->> (re-seq #"@([A-Za-z][A-Za-z0-9_-]*)" (or text ""))
       (map second)
       set))

(defn suggestion-props
  "The suggestion half of the composer's props, read off one render model.

   A trigger and the source that fills it travel together: the shared composer
   mounts a menu only for a trigger that has one, and the token input asks the
   source for its items. Reading both here keeps the host from wiring a trigger
   with a source under another name — the failure that leaves `$` doing nothing."
  [{:keys [completion-triggers skill-items thread-items]}]
  (let [triggers (vec completion-triggers)]
    {:completion-triggers triggers
     :sources (when (seq triggers) (completion-sources skill-items thread-items))}))

(defn resolve-context-resources
  [text available-resources]
  (let [references (context-reference-names text)]
    (->> (or available-resources {})
         (keep (fn [[reference resource]]
                 (let [reference (normalize-id reference)]
                   (when (and (contains? references reference)
                              (map? resource))
                     (assoc resource :reference reference)))))
         vec)))

(defn- send-eligibility [state local]
  (let [running? (authoritative-submitting? state)
        steer? (host/capability? state :steer)
        available? (active-thread-execution-available? state)]
    {:running? running?
     :execution-available? available?
     :steer-supported? steer?
     :can-send? (boolean (and (blank->nil (active-thread-id state)) available?
                              (not (:uploading-images? local))
                              (not (:submit-pending? local))
                              (or (not running?) steer?)))}))

(defn can-submit?
  "Use live input presence for the view and the submitted text for the event."
  [{:keys [can-send? attachments annotation-busy? annotation-drafts]} content?]
  (boolean (and can-send? (not annotation-busy?)
                (or content? (seq attachments) (seq annotation-drafts)))))

(defn submit-command-intent
  "The command one send becomes, or nil when this surface cannot send it.

  `text` is the message the caller read from the input at submit time; it is not
  re-derived from state, because the model's copy is a checkpoint, not the live
  text."
  ([state] (submit-command-intent state nil))
  ([state {:keys [context-resources text annotation-drafts annotation-busy?]}]
   (let [local (module-state state)
         text (or text "")
         eligibility (assoc (send-eligibility state local)
                            :attachments (:attachments local)
                            :annotation-drafts annotation-drafts
                            :annotation-busy? annotation-busy?)]
     (when (can-submit? eligibility (blank->nil text))
       (host-intent/submit state
                           {:source :composer :action submit-action
                            :thread-id (blank->nil (active-thread-id state))
                            :text text :attachments (:attachments local)
                            :context-resources (when-not (session/enabled? state)
                                                 (resolve-context-resources text context-resources))})))))

(defn cancel-command-intent
  [state]
  (let [{:keys [cancel-pending?]} (module-state state)]
    (when-not cancel-pending?
      (when-let [thread-id (blank->nil (active-thread-id state))]
        (host-intent/cancel state
                            {:source :composer
                             :action cancel-action
                             :thread-id thread-id})))))

(defn submit-requested
  "Records one submit: the message becomes a command, or the composer explains why not.

  `submit-options`:
  - `:text` — the message the caller read from the input at submit time (the
    element owns the text, so the caller hands it over; a checkpoint in state may
    be one turn behind).
  - `:draft` — optional; the value the input held, stored as the Thread's
    checkpoint so a Thread switch right after sending still restores what was in
    the box.
  - `:context-resources` — host context a legacy reference may resolve against."
  ([state] (submit-requested state nil))
  ([state submit-options]
   (let [submit-options (or submit-options {})]
     (if-let [intent (submit-command-intent state submit-options)]
       (-> state
           ;; The box empties *now*, in the same event that accepts the send, and
           ;; keeps a copy only so a failure can put the message back. Waiting for
           ;; the result would put a dispatch, a render and a second dispatch
           ;; between the click and an empty box — three chances to not happen.
           (update-local assoc
                         :submit-pending? true
                         :sent-draft (draft-value (:draft submit-options))
                         :sent-upload-ids (set (keep :upload-id (submit-attachments state)))
                         :error nil)
           (record-intent intent)
           (set-draft (default-draft state)))
       (cond
         (nil? (blank->nil (active-thread-id state)))
         (update-local state assoc :error :thread-required)

         (not (active-thread-execution-available? state))
         (update-local state assoc :error :runtime-unavailable)

         (:uploading-images? (module-state state))
         (update-local state assoc :error :uploads-pending)

         :else state)))))

(defn submit-succeeded
  "Finishes one accepted send: the uploads it carried leave the strip.

  The input is cleared by the surface that holds the element (it compares what is
  still in the box with what was sent); state only drops the attachments the
  message took with it."
  ([state]
   (submit-succeeded state (active-thread-id state)))
  ([state thread-id]
   (update-local-for-thread state thread-id
                            (fn [local]
                              (let [sent (:sent-upload-ids local)]
                                (-> local
                                    (cond-> (contains? local :sent-upload-ids)
                                      (assoc :attachments
                                             (vec (remove #(contains? sent (:upload-id %))
                                                          (:attachments local)))))
                                    (dissoc :sent-upload-ids :sent-draft)
                                    (assoc :submit-pending? false
                                           :error nil)))))))

(defn- failure-message
  ([error]
   (failure-message error :command-failed))
  ([error fallback]
   (or (:message error)
       (get-in error [:response-body :error])
       fallback)))

(defn submit-failed
  ([state error]
   (submit-failed state (active-thread-id state) error))
  ([state thread-id error]
   (let [restore (:sent-draft (module-state-for-thread state thread-id))]
     (-> state
         ;; A send nobody accepted gives the message back, through the seed the box
         ;; is filled by, so the caller has no second write path to keep right. The
         ;; error goes on last: a draft write clears it.
         (cond-> restore (set-draft-for-thread thread-id restore))
         (update-local-for-thread thread-id dissoc :sent-draft)
         (update-local-for-thread thread-id assoc
                                  :submit-pending? false
                                  :error (if (and (session/enabled? state)
                                                  (nil? (:http-status error)))
                                           :submit-outcome-unknown
                                           (failure-message error)))))))

(defn cancel-requested
  [state]
  (if-let [intent (cancel-command-intent state)]
    (-> state
        (update-local assoc
                      :cancel-pending? true
                      :error nil)
        (record-intent intent))
    (if (nil? (blank->nil (active-thread-id state)))
      (update-local state assoc :error :no-active-thread)
      state)))

(defn cancel-succeeded
  ([state]
   (cancel-succeeded state (active-thread-id state)))
  ([state thread-id]
   (update-local-for-thread state thread-id assoc
                            :cancel-pending? false
                            :error nil)))

(defn cancel-failed
  ([state error]
   (cancel-failed state (active-thread-id state) error))
  ([state thread-id error]
   (update-local-for-thread state thread-id assoc
                            :cancel-pending? false
                            :error (failure-message error))))

(defn upload-requested
  [state]
  (update-local state assoc
                :uploading-images? true
                :error nil))

(defn upload-succeeded
  ([state attachments]
   (upload-succeeded state (active-thread-id state) attachments))
  ([state thread-id attachments]
   (update-local-for-thread state thread-id
                            (fn [local]
                              (-> local
                                  (update :attachments into
                                          (attachments-value
                                           (if (session/enabled? state)
                                             (mapv #(assoc % :upload-id (:id %)
                                                            :preview-url (str "/api/images/" (:id %))) attachments)
                                             attachments)))
                                  (assoc :uploading-images? false
                                         :error nil))))))

(defn upload-failed
  ([state error]
   (upload-failed state (active-thread-id state) error))
  ([state thread-id error]
   (update-local-for-thread state thread-id assoc
                            :uploading-images? false
                            :error (failure-message error :upload-failed))))

(defn remove-attachment
  [state upload-id]
  (if-let [upload-id* (blank->nil upload-id)]
    (update-local state update :attachments
                  (fn [attachments]
                    (->> (attachments-value attachments)
                         (remove #(= upload-id* (normalize-id (:upload-id %))))
                         vec)))
    state))

;; ---------------------------------------------------------------------------
;; The send gesture. `preferences` owns the account preference and the one
;; gesture rule; this render model only carries the shortcut the token input
;; binds.

(defn- images-supported? [state]
  (or (not (session/enabled? state))
      (true? (get-in (session/current state) [:metadata :config :supports-images]))))

(defn can-upload? [state]
  (and (some? (blank->nil (active-thread-id state)))
       (images-supported? state)
       (not (:uploading-images? (module-state state)))))

(defn build-render-model
  [state]
  (let [{:keys [draft submit-pending? cancel-pending? error
                last-intent attachments uploading-images?] :as local} (module-state state)
        thread-id (active-thread-id state)
        skill-items (skill-items state)
        thread-items (when (host/capability? state :completions) (thread-items state))]
    (assoc (send-eligibility state local)
     :module local
     :active-thread-id thread-id
     :model-info (model-info state thread-id)
     ;; The seed for a fresh element, and the identity that says "this is that
     ;; Thread's draft". Neither is the live text.
     :draft-seed (draft-value draft)
     :value-key [(blank->nil thread-id) (or (:draft-revision local) 0)]
     :default-draft (default-draft state)
     :submit-pending? (boolean submit-pending?)
     :cancel-pending? (boolean cancel-pending?)
     :submitting? (boolean submit-pending?)
     :submit-shortcut (preferences/submit-shortcut state)
     :error error
     :last-intent last-intent
     :attachments attachments
     :resume-request (when (and (session/enabled? state) (:execution-held? (session/current state)))
                       {:intent {:source :composer :op "session/resume" :thread-id thread-id
                                 :request (session/request thread-id "resume" {})}})
     :images-supported? (images-supported? state)
     :can-upload? (can-upload? state)
     :uploading-images? (boolean uploading-images?)
     ;; One capability gates the whole suggestion path: a trigger without a
     ;; source would render a menu nothing can fill.
     :completion-triggers (if (host/capability? state :completions)
                            (triggers-for skill-items thread-items)
                            [])
     :thread-items thread-items
     :skill-items skill-items)))
