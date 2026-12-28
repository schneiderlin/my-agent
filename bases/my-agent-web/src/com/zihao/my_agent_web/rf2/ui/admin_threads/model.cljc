(ns com.zihao.my-agent-web.rf2.ui.admin-threads.model
  "Administrator thread workspace: one account's thread rail plus the live
   session resource for the selected thread.

   There is no history projection here. The conversation is the same
   `:agent/session` resource an owner reads, addressed with the target account,
   so rounds, tool calls and later deltas arrive through the shared surface.

   The workspace state is also the shared panels' scope state: the read-only
   selector and conversation read it by path, so the Thread selection and the
   inspected account carry the shared surface's own vocabulary
   (`:active-thread-id`, `:session-user-id`, `:session-media-base`,
   `:session-resource?`) instead of a second, mirrored projection of this map.
   Page-only fields (`:status`, `:account`, `:request-id`, `:return-to`,
   `:requested-thread-id`) ride alongside and the panels ignore them.")

(def state-path [:ui :admin-thread-workspace])

(defn admin-image-base
  "Media base for one account. Items append `<image-id>/raw`."
  [user-id]
  (when (seq user-id) (str "/api/admin/assets/" user-id "/")))

(defn loading
  "Page-entry load of one account's rail.

   Switching accounts drops the previous account's rows and selection, so the
   lifecycle never reads them as this account's inspected Session.

   The account fields are the ones the shared read-only panels read: they make
   those panels address the inspected account's Session resource and media
   instead of the signed-in administrator's. This is the only writer of them."
  [state user-id thread-id return-to request-id]
  (let [state (if (= user-id (:session-user-id state))
                state
                (dissoc state :threads :active-thread-id :account))]
    (assoc state
           :status :loading
           :session-user-id user-id
           :session-media-base (admin-image-base user-id)
           :session-resource? true
           :requested-thread-id thread-id
           :return-to return-to
           :request-id request-id)))

(defn inspected-session
  "The account Session this page is reading as `[user-id thread-id]`, or nil
   while that account's rail is still loading."
  [state]
  (let [{:keys [session-user-id active-thread-id]} state]
    (when (and (seq session-user-id) (seq active-thread-id))
      [session-user-id active-thread-id])))

(defn request-current?
  [state user-id request-id]
  (and (= user-id (:session-user-id state))
       (= request-id (:request-id state))))

(defn selected-thread
  "The requested row when this account owns it, else the newest row."
  [threads requested-thread-id]
  (or (some #(when (= requested-thread-id (:id %)) %) threads)
      (first threads)))

(defn- selector-row
  "One summary row in the shape the shared thread selector reads. Wire keys
   arrive as kebab-case keywords."
  [{:keys [thread-id title updated-at user-id]}]
  {:id thread-id
   :title title
   :updated-at updated-at
   :parent-thread-id nil
   :workdir-path nil
   :user-id user-id})

(defn list-loaded
  [state response]
  (let [threads (mapv selector-row (:threads response))
        selected (selected-thread threads (:requested-thread-id state))
        account (some #(when (= (:session-user-id state) (:user-id %)) %)
                      (:accounts response))]
    (-> state
        (assoc :status (if selected :ready :empty)
               :account account
               :threads threads
               :active-thread-id (:id selected)))))

(defn thread-selected
  [state thread-id]
  (assoc state :active-thread-id thread-id :status :ready))

(defn failed
  [state http-status]
  (assoc state :status (if (= 403 http-status) :forbidden :error)))

(defn render-model
  [state]
  (merge {:status :loading :threads []} state))
