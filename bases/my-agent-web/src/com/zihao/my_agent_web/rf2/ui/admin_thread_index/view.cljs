(ns com.zihao.my-agent-web.rf2.ui.admin-thread-index.view
  (:require
   [com.zihao.my-agent-web.rf2.i18n :as i18n]
   [re-frame.core :as rf]
   [com.zihao.my-agent-web.rf2.route :as route]
   [com.zihao.my-agent-web.rf2.route-event :as route-event]
   [com.zihao.my-agent-web.rf2.ui.admin-thread-index.model :as model]
   [com.zihao.my-agent-web.rf2.ui.admin-thread-index.sub :as sub]
   [com.zihao.my-agent-web.rf2.ui.design-system :as ds]
   [com.zihao.my-agent-web.ui.icons :as icons]))

(defn- thread-detail-path
  [thread return-to]
  (route/with-query
   (route/admin-threads-path (:user-id thread) (:thread-id thread))
   {:return-to return-to}))

(defn render
  [{:keys [status filters threads accounts tag-catalogue next-cursor previous-cursor
           locale navigate!]}]
  (let [list-path (route/admin-thread-index-path (model/route-query filters))
        labels (into {} (map (juxt :user-id model/account-label)) accounts)
        navigate-cursor! (fn [cursor direction]
                           (navigate!
                            (route/admin-thread-index-path
                             (model/route-query filters (assoc cursor :direction direction)))))]
    [ds/admin-thread-index
     {:status status
      :filters filters
      :threads (mapv #(assoc % :account-label (model/account-label %)
                               :detail-link (route-event/link-attrs (thread-detail-path % list-path)))
                     threads)
      :accounts (mapv #(assoc % :account-label (get labels (:user-id %))) accounts)
      :tag-catalogue (mapv #(assoc % :owner-label (get labels (:user-id %) (:user-id %))) tag-catalogue)
      :t (i18n/translator (or locale :zh))
      :icon icons/icon
      :admin-link (route-event/link-attrs "/admin")
      :apply-filters! #(navigate! (route/admin-thread-index-path (model/route-query %)))
      :reset-filters! #(navigate! (route/admin-thread-index-path))
      :previous! (when previous-cursor #(navigate-cursor! previous-cursor "previous"))
      :next! (when next-cursor #(navigate-cursor! next-cursor "next"))}]))

(rf/reg-view ^{:rf/id ::panel} panel
  "Super-admin global Thread index."
  []
  (let [state @(subscribe [sub/render-model-id])]
    [render (assoc state
                   :locale @(subscribe (i18n/locale-query))
                   :navigate! #(dispatch [route-event/navigate-id %]))]))
