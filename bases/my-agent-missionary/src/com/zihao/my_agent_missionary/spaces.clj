(ns com.zihao.my-agent-missionary.spaces
  "Authenticated host commands. No browser action accepts a Bot actor or a provider identity."
  (:require [com.zihao.agent-sqlite.interface :as sqlite]
            [com.zihao.my-agent-missionary.spaces.avatar :as avatar]
            [com.zihao.my-agent-missionary.spaces.conversation :as chat]
            [com.zihao.my-agent-missionary.spaces.execution :as execution]
            [com.zihao.my-agent-missionary.spaces.observation :as observation]
            [com.zihao.my-agent-missionary.spaces.sandbox :as sandbox]
            [com.zihao.my-agent-missionary.spaces.store :as store]
            [com.zihao.my-agent-missionary.spaces.work :as work]
            [com.zihao.my-agent-missionary.spaces.workspace :as workspace]))

(defn open! [{:keys [db] :as resources}]
  (store/open! db)
  (store/upgrade-private-chats! db)
  (let [host (merge {:clock #(System/currentTimeMillis) :wake-limit 12 :revision (atom nil)
                     :lease-gates (vec (repeatedly 64 #(Object.)))} resources)]
    (sandbox/recover! host)
    host))

(defn session-options [host]
  {:validate-agent! #(work/validate-agent! host (work/account %1) %2)
   :resolve-execution! (partial execution/resolve! host)
   :delivery-by-source chat/delivery
   :on-create! work/on-create! :on-delete! work/on-delete! :admit-mail! work/admit-mail!})

(defn- write! [{:keys [db active? resolve-definition! resolve-behavior! freeze-model! sandbox sessions]} uid
               {:keys [op space member bot thread machine quota settings title share-history? image kind target]}]
  (when (and (= op :grant-compute) (not= 0 quota))
    (store/require! (and sandbox ((:available? sandbox) uid machine)) :sandbox_unavailable))
  (sqlite/with-write-transaction [tx db]
    (case op
      :set-avatar (avatar/save! tx uid kind target image)
      :save-bot (let [saved (store/save-bot! tx uid bot settings)]
                  (if (contains? (:settings saved) :tool-ids)
                    (resolve-behavior! (:settings saved))
                    (resolve-definition! uid (:definition saved)))
                  (freeze-model! uid (get-in saved [:settings :model-id]) nil)
                  (when image (avatar/save! tx uid "bot" (:id saved) image))
                  saved)
      :create-space (let [id (store/create-space! tx uid title)]
                      (when image (avatar/save! tx uid "space" id image))
                      id)
      :add-member (do (store/admin! tx space uid)
                      (store/require! (active? member) :unknown_member)
                      (store/join! tx space member))
      :remove-member (do (if (= uid member) (store/member! tx space uid) (store/admin! tx space uid))
                         (store/leave! tx space member))
      :remove-bot (do (store/member! tx space uid)
                      (when-not (= uid (:owner (store/bot tx bot))) (store/admin! tx space uid))
                      (store/unsubscribe! tx space bot))
      :grant-compute (sandbox/grant! tx uid space machine quota)
      :attach (let [scope (get-in ((:metadata-for sessions) uid thread) [:metadata :config :collaboration])]
                (store/require! (true? share-history?) :history_confirmation_required)
                (store/require! (and (= :sandbox (:kind scope)) (:bot scope)) :ineligible_thread)
                (store/attach! tx space uid thread (:bot scope)))
      :detach (do ((:metadata-for sessions) uid thread)
                  (store/visible! tx space uid thread)
                  (store/one tx "DELETE FROM space_links WHERE thread=? AND space=?" thread space)))))

(defn service [{:keys [db sessions revision active?] :as host}]
  {:command! (fn [uid {:keys [op space bot body] :as request}]
               (store/require! (active? uid) :account_disabled)
               (let [result (case op
                              :post (chat/post! host space uid body)
                              :invite-bot (work/invite! host uid space bot)
                              :create-sandbox (work/create! host uid nil request)
                              (write! host uid request))]
                 (case op
                   (:detach :remove-bot :remove-member) (reset! revision [:revoked space])
                   :save-bot (do
                               (sqlite/with-write-lock db
                                 (let [name (:name (store/owned! db uid (:id result)))]
                                   (doseq [{:keys [id title]} (store/private-chats db (:id result))
                                           :when (not= title name)]
                                     ((:rename! sessions) uid id name))))
                               (reset! revision :directory))
                   (:set-avatar :create-space :add-member :invite-bot :attach) (reset! revision :directory)
                   nil)
                 result))
   :avatar (fn [uid version] (sqlite/with-write-lock db (avatar/read-image db uid version)))
   :private-task (partial work/private-task host)
   :create-task (partial work/create-task host)
   :workspace (partial workspace/directory host)
   :detail (partial workspace/detail host)
   :directory (partial store/directory db)
   :view (fn [uid space] (sqlite/with-write-lock db (store/view db uid space)))
   :history (fn [uid space after]
              (sqlite/with-write-lock db (store/member! db space uid) (store/history db space after)))
   :shared (fn [uid space thread]
             (sqlite/with-write-lock db (store/visible! db space uid thread) (observation/snapshot db thread)))
   :options-changed! #(reset! revision [:options %])
   :directory-flow (partial workspace/directory-flow host)
   :posts-flow (partial observation/posts host)
   :observe (partial observation/observe host)
   :sleep-idle! #(sandbox/sleep-idle! host)
   :sleep! (fn [uid thread]
             ((:metadata-for sessions) uid thread)
             (sandbox/operate! host thread :sleep nil))
   :deleted! (fn [thread]
               (sqlite/with-write-lock db (store/one db "DELETE FROM space_links WHERE thread=?" thread))
               (reset! revision [:deleted thread])
               (when-let [lease (store/one db "SELECT * FROM space_sandboxes WHERE thread=?" thread)]
                 (sandbox/release! host lease)))})
