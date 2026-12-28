(ns com.zihao.my-agent-web.rf2.ui.plugins.event
  (:require [com.zihao.agent-rf2-chat-surface.interface :as chat-surface]
            [com.zihao.my-agent-web.rf2.route :as route]
            [com.zihao.my-agent-web.rf2.ui.plugins.model :as model]
            [com.zihao.my-agent-web.rf2.ui.runner-picker.model :as picker]
            [re-frame.core :as rf]))

(def load-id ::load)
(def select-id ::select)
(def sync-target-id ::sync-target)
(def install-id ::install)

(defn- request [db path operation method url body]
  (let [token (random-uuid)]
    {:db (assoc-in db (conj path :request-id) token)
     :fx [[::request {:request (cond-> {:method method :url url} body (assoc :body body))
                      :reply [::reply path operation token]}]]}))

(rf/reg-fx
 ::request
 (fn [_ {:keys [request reply]}]
   (let [{:keys [dispatch]} (rf/capture-frame)]
     (-> (chat-surface/request! request)
         (.then #(dispatch (conj reply :ok %)))
         (.catch #(dispatch (conj reply :error (chat-surface/error->data %))))))))

(rf/reg-event
 load-id
 (fn [{:keys [db]} _]
   (let [path (conj model/path :catalogue)]
     (when (and (model/available? db) (not= :loading (get-in db (conj path :status))))
       ;; Recheck installed versions on entry without losing pending installs or queries.
       (request (-> db
                    (update-in (conj model/path :by-runner)
                               #(into {} (filter (comp :request-id val)) %))
                    (assoc-in path {:status :loading}))
                path :catalogue :get "/api/plugins" nil)))))

(defn- runner-path [id] (conj model/path :by-runner id))
(defn- runner-url [id] (str "/api/runners/" (js/encodeURIComponent id) "/plugins"))

(defn- select-runner [db {:keys [id online?]}]
  (let [db (assoc-in db (conj model/path :selected-id) id)
        path (runner-path id)]
    (if (and online? (not (get-in db (conj path :request-id))))
      (request (assoc-in db path {:status :loading}) path :runner :get (runner-url id) nil)
      {:db db})))

(rf/reg-event
 select-id
 (fn [{:keys [db]} [_ id]]
   (when (model/available? db)
     (select-runner db (picker/selected-runner (model/runners db) id)))))

;; The Runner list and the official catalogue arrive independently.
(rf/reg-event
 sync-target-id
 (fn [{:keys [db]} _]
   (when (and (= route/plugins-settings-section-id (:settings-section-id (route/route db)))
              (model/available? db))
     (let [{:keys [selected-id catalogue by-runner]} (get-in db model/path)]
       (when (seq (:plugins catalogue))
         (let [selected (picker/selected-runner (model/runners db) selected-id)]
           (cond
             (nil? selected) (when-let [runner (model/default-runner db)] (select-runner db runner))
             (and (:online? selected) (nil? (get by-runner selected-id))) (select-runner db selected))))))))

(rf/reg-event
 install-id
 (fn [{:keys [db]} [_ plugin-id]]
   (let [{:keys [selected-id catalogue]} (get-in db model/path)
         runner (picker/selected-runner (model/runners db) selected-id)
         path (runner-path selected-id)
         status (get-in db path)
         plugin (some #(when (= plugin-id (:id %)) %) (:plugins catalogue))]
     (when (and (model/available? db) plugin
                (= :install (model/install-state runner status plugin)))
       (request (update-in db path assoc :installing plugin-id :error nil)
                path :install :post (runner-url selected-id) {:plugin-id plugin-id})))))

(rf/reg-event
 ::reply
 (fn [{:keys [db]} [_ path operation token outcome data]]
   (when (and (model/available? db) (= token (get-in db (conj path :request-id))))
     (let [error (some-> (get-in data [:response-body :error :code]) keyword)
           state (dissoc (get-in db path) :request-id :installing)]
       {:fx (when (= [operation outcome] [:catalogue :ok]) [[:dispatch [sync-target-id]]])
        :db (assoc-in db path
                      (case [operation outcome]
                        [:catalogue :ok] {:status :ready :plugins (:plugins data)}
                        [:runner :ok] (-> data
                                          (assoc :status :ready)
                                          (update :installed #(into {} (map (juxt :id :version)) %)))
                        [:install :ok] (assoc-in state [:installed (get-in data [:plugin :id])]
                                                 (get-in data [:plugin :version]))
                        [:install :error] (assoc state :error (or error :install-failed))
                        {:status :error :error error}))}))))
