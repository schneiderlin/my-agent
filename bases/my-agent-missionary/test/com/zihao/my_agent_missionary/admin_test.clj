(ns com.zihao.my-agent-missionary.admin-test
  "Administrator console boundary: the one-shot session page and the account,
   provider and media routes it serves."
  (:require [clojure.data.json :as json]
            [clojure.java.io :as io]
            [clojure.test :refer [deftest is testing]]
            [com.zihao.agent-account.interface :as account]
            [com.zihao.agent-model.interface :as models]
            [com.zihao.my-agent-missionary.admin :as admin]
            [com.zihao.my-agent-missionary.http :as http])
  (:import [java.nio.file Files]
           [java.nio.file.attribute FileAttribute]))

(def ^:private account-view
  {:user_id "alice" :identity_type "email" :identity_value "alice@example.com"
   :admin_label "" :admin false :active true})

(def ^:private other-view
  {:user_id "bob" :identity_type "email" :identity_value "bob@example.com"
   :admin_label "Bob" :admin true :active false})

(def ^:private day (* 24 60 60 1000))

(defn- summary [id uid title activity-at & {:keys [archived?]}]
  {:id id :user-id uid :title title :activity-at activity-at :created-at 100
   :archived? (boolean archived?)})

(defn- error-code [f]
  (try (f) nil (catch clojure.lang.ExceptionInfo e (:code (ex-data e)))))

(deftest session-page-filters-orders-and-pages-in-memory
  (let [rows [(summary "a" "alice" "Alpha work" (* 3 day))
              (summary "b" "bob" "Beta work" (* 2 day))
              (summary "c" "alice" "Archived alpha" day :archived? true)]
        accounts [account-view other-view]
        page (fn [request] (admin/session-page rows accounts request))]
    (testing "the default page hides archived sessions and is newest first"
      (let [{:keys [threads accounts next_cursor previous_cursor]} (page {})]
        (is (= ["a" "b"] (mapv :thread_id threads)))
        (is (= ["alice@example.com" "bob@example.com"] (mapv :identity_value threads)))
        (is (= [true false] (mapv :account_active threads)))
        (is (= ["alice" "bob"] (mapv :user_id accounts)))
        (is (nil? next_cursor))
        (is (nil? previous_cursor))))
    (testing "filters combine instead of replacing each other"
      (is (= ["c"] (mapv :thread_id (:threads (page {:archive "archived"})))))
      (is (= ["a" "b" "c"] (mapv :thread_id (:threads (page {:archive "all"})))))
      (is (= ["a" "c"] (mapv :thread_id (:threads (page {:query "ALPHA" :archive "all"})))))
      (is (= ["b"] (mapv :thread_id (:threads (page {:user-id "bob"})))))
      (is (empty? (:threads (page {:query "nothing matches"})))))
    (testing "date filters are inclusive day bounds over created and activity time"
      (is (= ["b"] (mapv :thread_id (:threads (page {:updated-from "1970-01-03"
                                                     :updated-to "1970-01-03"})))))
      (is (= ["c"] (mapv :thread_id (:threads (page {:updated-from "1970-01-02"
                                                     :updated-to "1970-01-02"
                                                     :archive "all"})))))
      (is (empty? (:threads (page {:created-from "2000-01-01"})))))
    (testing "cursors page through the filtered order and back again"
      (let [p1 (admin/session-page rows accounts {} 1)
            p2 (admin/session-page rows accounts
                                   {:cursor-updated-at (:updated_at (:next_cursor p1))
                                    :cursor-thread-id (:thread_id (:next_cursor p1))}
                                   1)
            back (admin/session-page rows accounts
                                     {:cursor-updated-at (:updated_at (:previous_cursor p2))
                                      :cursor-thread-id (:thread_id (:previous_cursor p2))
                                      :cursor-direction "previous"}
                                     1)]
        (is (= ["a"] (mapv :thread_id (:threads p1))))
        (is (= ["b"] (mapv :thread_id (:threads p2))))
        (is (nil? (:next_cursor p2)))
        (is (= ["a"] (mapv :thread_id (:threads back))))))
    (testing "a cursor that matches no row is a client error, not a silent restart"
      (is (= :invalid_cursor (error-code #(page {:cursor-updated-at "1" :cursor-thread-id "gone"})))))
    (testing "an unparseable date or archive value is a client error, not a dropped filter"
      (is (= :invalid_filter (error-code #(page {:created-from "not-a-day"}))))
      (is (= :invalid_filter (error-code #(page {:archive "everything"})))))))

(defn- with-console [f]
  (let [dir (.toFile (Files/createTempDirectory "admin-console" (make-array FileAttribute 0)))
        accounts (account/open! {:db-path (str (io/file dir "accounts.sqlite"))
                                :origin "https://app.example"
                                :session-ms 10000 :grant-ms 1000 :magic-cooldown-ms 100})
        admin (:user_id (account/bootstrap-admin! accounts "Operator"))
        _ (account/bind-identity! accounts admin admin "email" "operator@example.com")
        member (:user_id (account/create-user! accounts admin {:label "Member"}))
        _ (account/bind-identity! accounts admin member "email" "member@example.com")
        model-store (models/service (str (io/file dir "models.sqlite")))
        provider (models/create-provider! model-store member
                                          {:name "OpenAI" :protocol :openai-chat-completions
                                           :base-url "https://api.example"}
                                          "sk-original")
        summaries (atom [(summary "session-1" member "Member work" 300)])
        images (atom {"image-1" {:user-id member :media_type "image/png" :bytes (byte-array [1 2 3])}})
        handler (admin/service {:accounts accounts
                                :models model-store
                                :summaries (fn [] @summaries)
                                :read-image (fn [id] (or (get @images id)
                                                         (throw (ex-info "image_not_found"
                                                                         {:status 404 :code :image_not_found}))))
                                :input http/input})]
    (try
      (f {:handler handler :admin admin :member member :provider (:id provider)
          :model-store model-store})
      (finally (doseq [file (reverse (file-seq dir))] (io/delete-file file))))))

(defn- request [method uri body]
  (cond-> {:request-method method :uri uri}
    body (assoc :headers {"content-type" "application/json"} :body (json/write-str body))))

(defn- call [handler actor method uri body]
  (some-> (handler actor (request method uri body)) :body (json/read-str :key-fn keyword)))

(deftest console-routes-require-an-active-administrator
  (with-console
    (fn [{:keys [handler admin member]}]
      (is (= :admin_required (error-code #(handler member (request :get "/api/admin/accounts" nil)))))
      (is (= :admin_required
             (error-code #(call handler member :post "/api/admin/account/label"
                                {:user_id member :admin_label "Mine"}))))
      ;; A path the console does not serve is a 404, not a fall-through to the
      ;; product routes.
      (is (= :not_found
             (error-code #(handler admin (request :get "/api/admin/unknown" nil)))))
      ;; Non-console paths stay somebody else's business.
      (is (nil? (handler admin (request :get "/api/sessions" nil)))))))

(deftest console-account-routes-project-without-exposing-credentials
  (with-console
    (fn [{:keys [handler admin member provider]}]
      (let [accounts (call handler admin :get "/api/admin/accounts" nil)
            account (first (filter #(= member (:user_id %)) accounts))]
        (is (= ["member@example.com"] [(:identity_value account)]))
        (is (= "Member" (:admin_label account)))
        (is (true? (:active account)))
        (is (false? (:admin account)))
        (is (= [{:provider provider :name "OpenAI" :configured true}]
               (filterv (complement :preset-id) (:providers account)))))
      (is (= "Renamed"
             (:admin_label (call handler admin :post "/api/admin/account/label"
                                 {:user_id member :admin_label "Renamed"}))))
      (is (= "Renamed"
             (:admin_label (first (filter #(= member (:user_id %))
                                          (call handler admin :get "/api/admin/accounts" nil))))))
      (testing "provider key writes answer with status only"
        (let [updated (call handler admin :post "/api/admin/api-key"
                            {:user_id member :provider provider :api_key "sk-rotated"})]
          (is (= {:provider provider :name "OpenAI" :configured true} updated))
          (is (not (contains? updated :key_suffix)))
          (is (not (re-find #"sk-" (pr-str updated))))))
      (testing "disabling keeps the account visible, with its identities intact"
        (let [disabled (call handler admin :post "/api/admin/account/status"
                             {:user_id member :active false})]
          (is (false? (:active disabled)))
          (is (= [{:kind "email" :value "member@example.com"}] (:identities disabled)))))
      (testing "creating an account binds the identity in one call"
        (let [created (call handler admin :post "/api/admin/accounts"
                            {:identity_type "email" :identity_value "new@example.com"})]
          (is (= "new@example.com" (:identity_value created)))
          (is (true? (:active created)))
          (is (false? (:admin created)))
          (is (= #{"operator@example.com" "member@example.com" "new@example.com"}
                 (set (map :identity_value
                           (call handler admin :get "/api/admin/accounts" nil))))))))))

(deftest administrator-can-configure-the-first-preset-key-for-an-account
  (with-console
    (fn [{:keys [handler admin member model-store]}]
      (let [created (call handler admin :post "/api/admin/accounts"
                          {:identity_type "email" :identity_value "fresh@example.com"})
            uid (:user_id created)
            preset (some #(when (= "kimi" (:preset-id %)) %) (:providers created))
            save! #(call handler %1 :post "/api/admin/api-key" %2)
            request {:user_id uid :preset_id "kimi" :api_key "sk-first"}]
        (is (= {:provider nil :preset-id "kimi" :name "Kimi" :configured false} preset))
        (is (= :admin_required (error-code #(save! member request))))
        (is (= :provider_not_found (error-code #(save! admin (assoc request :preset_id "unknown")))))
        (is (empty? (models/list-providers model-store uid)))
        (let [status (save! admin request)
              provider-id (:provider status)
              [model :as initial-models] (models/list-models model-store uid)]
          (is (string? provider-id))
          (is (= (assoc preset :provider provider-id :configured true) status))
          (is (= [provider-id (:preset_id request)] ((juxt :provider-id :preset-id) model)))
          (is (= status (save! admin (assoc request :api_key "sk-rotated"))))
          (is (= [provider-id] (mapv :id (models/list-providers model-store uid))))
          (is (= initial-models (models/list-models model-store uid)))
          (is (= (assoc status :configured false)
                 (save! admin {:user_id uid :provider provider-id :api_key nil}))))))))

(deftest console-session-page-and-media-routes
  (with-console
    (fn [{:keys [handler admin member]}]
      (let [page (call handler admin :post "/api/admin/threads" {:archive "all"})]
        (is (= ["session-1"] (mapv :thread_id (:threads page))))
        (is (= #{"operator@example.com" "member@example.com"}
               (set (map :identity_value (:accounts page)))))
        (is (= "Member work" (:title (first (:threads page))))))
      ;; The image belongs to another account than the one in the path.
      (is (= :image_not_found
             (error-code #(handler admin (request :get "/api/admin/assets/missing/image-1/raw" nil)))))
      (let [response (handler admin (request :get (str "/api/admin/assets/" member "/image-1/raw") nil))]
        (is (= 200 (:status response)))
        (is (= "image/png" (get-in response [:headers "content-type"])))
        (is (= [1 2 3] (mapv int (:body response))))))))

(deftest session-page-filters-by-tag-and-offers-the-tags-it-can-page
  (let [rows [(assoc (summary "a" "alice" "Alpha" (* 3 day))
                     :tags [{:id "tag-plan" :name "plan" :color "blue"}])
              (assoc (summary "b" "bob" "Beta" (* 2 day))
                     :tags [{:id "tag-plan" :name "plan" :color "blue"}
                            {:id "tag-bug" :name "bug" :color "red"}])
              (summary "c" "alice" "Gamma" day)
              (assoc (summary "gone" "bob" "Archived" day :archived? true)
                     :tags [{:id "tag-done" :name "done" :color "gray"}])]
        accounts [account-view other-view]
        page (fn [request] (admin/session-page rows accounts request))]
    (testing "selected tags narrow the page and every one of them must be present"
      (is (= ["a" "b"] (mapv :thread_id (:threads (page {:tag-ids ["tag-plan"]})))))
      (is (= ["b"] (mapv :thread_id (:threads (page {:tag-ids ["tag-plan" "tag-bug"]})))))
      (is (empty? (:threads (page {:tag-ids ["tag-bug" "tag-done"]})))))
    (testing "the tag filter combines with the other filters"
      (is (= ["b"] (mapv :thread_id (:threads (page {:tag-ids ["tag-plan"]
                                                     :user-id "bob"}))))))
    (testing "each row carries the tags it was read with"
      (is (= [["plan"] ["plan" "bug"] []]
             (mapv #(mapv :name (:tags %)) (:threads (page {}))))))
    (testing "the catalogue offers every tag in the console, owner included, so an
              empty tag is never a filter that cannot match"
      (is (= [["bug" "bob"] ["done" "bob"] ["plan" "alice"]]
             (mapv (juxt :name :user_id) (:tag_catalogue (page {}))))))
    (testing "a malformed tag filter is a client error, not a dropped filter"
      (is (= :invalid_filter (error-code #(page {:tag-ids "tag-plan"}))))
      (is (= :invalid_filter (error-code #(page {:tag-ids [1]})))))))
