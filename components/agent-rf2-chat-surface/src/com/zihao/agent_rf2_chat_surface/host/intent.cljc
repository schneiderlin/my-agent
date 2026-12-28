(ns com.zihao.agent-rf2-chat-surface.host.intent
  "Builds the intent a UI action sends to the Missionary session API.

   Every builder is pure and returns either an intent map (with the `:request`
   the command layer sends) or nil when the host does not advertise the
   capability, which keeps the affordance out of the UI."
  (:require
   [clojure.string :as str]
   [com.zihao.agent-rf2-chat-surface.host.model :as host]
   [com.zihao.agent-rf2-chat-surface.session.model :as session]))

(defn- supported?
  [db capability]
  (host/capability? db capability))

(defn submit
  [db {:keys [source action thread-id text attachments context-resources]}]
  (when (supported? db :submit)
    (let [[turn-id turn] (session/current-turn (session/current db))]
      (if (:external? turn)
        (when (and (= :running (:status turn)) (supported? db :steer)
                   (not (str/blank? text)) (empty? attachments))
          {:source source :action action :op "session/steer" :thread-id thread-id
           :request (session/request thread-id "steer" {:turn-id turn-id :text text})})
        {:source source :action action :op "session/submit" :thread-id thread-id
         :request (session/request thread-id "messages"
                                   (cond-> {:text text
                                            :image-ids (mapv :upload-id attachments)}
                                     (seq context-resources)
                                     (assoc :context-resources (vec context-resources))))}))))

(defn cancel
  [db {:keys [source action thread-id]}]
  (when (supported? db :cancel)
    (when-let [[turn-id _] (session/current-turn (session/current db))]
      {:source source :action action :op "session/cancel" :thread-id thread-id
       :request (session/request thread-id "cancel" {:turn-id turn-id})})))

(defn copy-step-reference
  [_db {:keys [source action thread-id step-id step-reference]}]
  {:source source
   :action action
   :thread-id thread-id
   :step-id step-id
   :step-reference step-reference})

(defn rename-thread
  [db {:keys [source action thread-id title]}]
  (when (supported? db :rename-thread)
    {:source source :action action :op "session/rename" :thread-id thread-id :title title
     :request (session/request thread-id "rename" {:title title})}))

(defn archive-thread
  [db {:keys [source action thread-id total]}]
  (when (supported? db :archive-thread)
    (when thread-id
      {:source source :action action :op "session/archive" :thread-id thread-id
       :request (if total
                  (session/request thread-id "archive-tree" {:total total})
                  (session/request thread-id "archive" {:archived true}))})))

(defn unarchive-thread
  [db {:keys [source action thread-id]}]
  (when (supported? db :archive-thread)
    (when thread-id
      {:source source :action action :op "session/unarchive" :thread-id thread-id
       :request (session/request thread-id "archive" {:archived false})})))

(defn generate-thread-title
  [db {:keys [source action thread-id]}]
  (when (and (supported? db :generate-thread-title) thread-id)
    {:source source :action action :op "session/generate-title" :thread-id thread-id
     :request (session/request thread-id "generate-title" {})}))

;; Thread tags. The vocabulary is the account's, so its commands are not Thread
;; commands; a Thread's membership is one replacement of its tag set.

(defn create-tag
  [db {:keys [source action name color]}]
  (when (and (supported? db :thread-tags) (seq name))
    {:source source :action action :op "tags/new"
     :request {:url (session/tags-url) :method :post
               :body (cond-> {:name name} color (assoc :color color))}}))

(defn update-tag
  [db {:keys [source action tag-id name]}]
  (when (and (supported? db :thread-tags) tag-id (seq name))
    {:source source :action action :op "tags/update" :tag-id tag-id
     :request {:url (session/tag-url tag-id) :method :patch :body {:name name}}}))

(defn delete-tag
  [db {:keys [source action tag-id]}]
  (when (and (supported? db :thread-tags) tag-id)
    {:source source :action action :op "tags/delete" :tag-id tag-id
     :request {:url (session/tag-url tag-id) :method :delete}}))

(defn set-thread-tags
  [db {:keys [source action thread-id tag-ids]}]
  (when (and (supported? db :thread-tags) thread-id)
    {:source source :action action :op "threads/tags" :thread-id thread-id
     :request {:url (session/session-url thread-id "tags") :method :put
               :body {:tag-ids (vec (or tag-ids []))}}}))

;; The session API has no endpoint for the actions below. Retry, regenerate and
;; branching arrive as ready-made round actions from the session projection
;; (`session/round-action`), so they never travel through this namespace. The
;; remaining builders return nil on purpose: every caller already treats nil as
;; "this host cannot do that".
(defn retry [_db _params] nil)
(defn regenerate [_db _params] nil)
(defn truncate [_db _params] nil)
(defn fork [_db _params] nil)
(defn enhance-diff [_db _params] nil)
