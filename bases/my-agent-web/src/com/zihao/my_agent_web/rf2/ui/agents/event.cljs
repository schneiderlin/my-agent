(ns com.zihao.my-agent-web.rf2.ui.agents.event
  (:require [com.zihao.agent-rf2-chat-surface.interface :as chat-surface]
            [com.zihao.my-agent-web.rf2.ui.agents.model :as model]
            [com.zihao.my-agent-web.rf2.ui.thread-list.paths :as thread-paths]
            [re-frame.core :as rf]))

(def load-id ::load)
(def loaded-id ::loaded)
(def load-failed-id ::load-failed)
(def edit-id ::edit)
(def save-id ::save)
(def delete-id ::delete)
(def cancel-delete-id ::cancel-delete)
(def mutated-id ::mutated)
(def mutation-failed-id ::mutation-failed)
(def request-fx-id ::request)

(rf/reg-fx
 request-fx-id
 (fn [_ {:keys [request success failure]}]
   (let [{:keys [dispatch]} (rf/capture-frame)]
     (-> (chat-surface/request! request)
         (.then #(dispatch (conj success %)))
         (.catch #(dispatch (conj failure (chat-surface/error->data %))))))))

(defn- begin-load [db]
  (let [token (random-uuid)]
    {:db (update-in db model/directory-path assoc :status :loading :request-id token)
     :fx [[request-fx-id {:request {:method :get :url model/api-path}
                          :success [loaded-id token] :failure [load-failed-id token]}]]}))

(rf/reg-event
 load-id
 (fn [{:keys [db]} [_ force?]]
   (when (and (model/available? db)
              (or force? (not= :loading (get-in db (conj model/directory-path :status)))))
     (begin-load db))))

(rf/reg-event
 loaded-id
 (fn [{:keys [db]} [_ token directory]]
   (when (and (model/available? db)
              (= token (get-in db (conj model/directory-path :request-id))))
     {:db (cond-> (assoc-in db model/directory-path (assoc directory :status :success))
            (when-let [id (get-in db (conj model/editor-path :confirm-delete))]
              (not (model/find-agent directory id)))
            (update-in model/editor-path dissoc :confirm-delete)
            ;; Pin the first resolved default while the dialog remains open.
            ;; Later refreshes may invalidate that choice but cannot replace it.
            (and (get-in db (conj thread-paths/new-thread-modal-path :open?))
                 (nil? (get-in db (conj thread-paths/new-thread-modal-path :agent-id))))
            (assoc-in (conj thread-paths/new-thread-modal-path :agent-id)
                      (:default-agent-id directory)))})))

(rf/reg-event
 load-failed-id
 (fn [{:keys [db]} [_ token _error]]
   (when (and (model/available? db)
              (= token (get-in db (conj model/directory-path :request-id))))
     {:db (update-in db model/directory-path assoc :status :error :request-id nil)})))

(rf/reg-event
 edit-id
 (fn [{:keys [db]} [_ mode id]]
   (let [directory (get-in db model/directory-path)
         agent (model/find-agent directory id)
         draft (case mode
                 nil nil
                 :new {:mode :new}
                 :edit (when (and agent (not (:builtin agent))) (assoc agent :mode :edit))
                 :inspect (when (:builtin agent) (assoc agent :mode :inspect))
                 :copy (when agent (model/copy-draft agent (:tools directory)))
                 nil)]
     (when (and (model/available? db)
                (not (get-in db (conj model/editor-path :pending)))
                (or (nil? mode) (and (= :success (:status directory)) draft)))
       {:db (assoc-in db model/editor-path {:draft draft})}))))

(defn- begin-mutation [db method id body]
  (let [token (random-uuid)]
    {:db (update-in db model/editor-path assoc :pending token :error nil :notice nil)
     :fx [[request-fx-id {:request (cond-> {:method method :url (str model/api-path
                                                                    (when id (str "/" (js/encodeURIComponent id))))}
                                    body (assoc :body body))
                          :success [mutated-id token method]
                          :failure [mutation-failed-id token method]}]]}))

(rf/reg-event
 save-id
 (fn [{:keys [db]} [_ values]]
   (let [{:keys [draft pending]} (get-in db model/editor-path)
         {:keys [mode id]} draft
         directory (get-in db model/directory-path)
         agent (model/find-agent directory id)]
     (when (and (model/available? db) (not pending) (= :success (:status directory))
                (or (contains? #{:copy :new} mode)
                    (and (= :edit mode) agent (not (:builtin agent)))))
       (let [{:keys [body error]} (model/validate (:tools directory) values)]
         (if error
           {:db (assoc-in db (conj model/editor-path :error) error)}
           (begin-mutation db (if (= :edit mode) :put :post) id body)))))))

(rf/reg-event
 delete-id
 (fn [{:keys [db]} [_ id]]
   (let [{:keys [pending confirm-delete]} (get-in db model/editor-path)
         directory (get-in db model/directory-path)
         agent (model/find-agent directory id)]
     (when (and (model/available? db) (not pending) (= :success (:status directory))
                agent (not (:builtin agent)))
       (if (= confirm-delete id)
         (begin-mutation db :delete id nil)
         {:db (assoc-in db model/editor-path {:confirm-delete id})})))))

(rf/reg-event
 cancel-delete-id
 (fn [{:keys [db]} _]
   {:db (update-in db model/editor-path dissoc :confirm-delete :error)}))

(rf/reg-event
 mutated-id
 (fn [{:keys [db]} [_ token method _result]]
   (when (and (model/available? db) (= token (get-in db (conj model/editor-path :pending))))
     (begin-load (assoc-in db model/editor-path
                           {:notice (if (= :delete method) :agents/deleted :agents/saved)})))))

(rf/reg-event
 mutation-failed-id
 (fn [{:keys [db]} [_ token method error]]
   (when (and (model/available? db) (= token (get-in db (conj model/editor-path :pending))))
     (let [gone? (= 404 (:http-status error))
           db (update-in db model/editor-path assoc :pending nil :error
                         (cond gone? :agents/gone
                               (= :delete method) :agents/delete-failed
                               :else :agents/save-failed))]
       (if gone? (begin-load db) {:db db})))))
