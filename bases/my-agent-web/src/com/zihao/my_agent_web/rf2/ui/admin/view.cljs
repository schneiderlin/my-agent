(ns com.zihao.my-agent-web.rf2.ui.admin.view
  (:require
   [clojure.string :as str]
   [com.zihao.agent-rf2-chat-surface.interface :as chat-surface]
   [com.zihao.my-agent-web.rf2.i18n :as i18n]
   [com.zihao.my-agent-web.rf2.route :as route]
   [com.zihao.my-agent-web.rf2.route-event :as route-event]
   [com.zihao.my-agent-web.rf2.ui.admin.event :as event]
   [com.zihao.my-agent-web.rf2.ui.admin.model :as model]
   [com.zihao.my-agent-web.rf2.ui.admin.sub :as sub]
   [com.zihao.my-agent-web.rf2.ui.design-system :as ds]
   [com.zihao.my-agent-web.rf2.ui.providers.model :as providers-model]
   [com.zihao.my-agent-web.ui.icons :as icons]
   [re-frame.core :as rf]))

(defn- provider-props [{:keys [provider] :as status}]
  (assoc status
         :row-id (model/provider-row-id status)
         :label (or (:name status) (providers-model/provider-label provider))))

(defn- account-props [account]
  (assoc account
         :account-state (model/account-state account)
         :threads-link (route-event/link-attrs (route/admin-threads-path (:user-id account)))
         :providers (mapv provider-props (:providers account))))

(defn- save-provider! [provider-changed! user-id {:keys [provider preset-id]} action form]
  ;; Keep the secret out of component state and traced events.
  (let [api-key (when (= :save action) (.get (js/FormData. form) "api-key"))]
    (if (and (not= :remove action) (str/blank? api-key))
      (js/Promise.reject (js/Error. "Missing API key"))
      (-> (chat-surface/post-json!
           "/api/admin/api-key"
           (merge {:user-id user-id :api-key api-key}
                  (if provider {:provider provider} {:preset-id preset-id})))
          (.then #(provider-changed! user-id %))))))

(defn render
  [{:keys [accounts state locale account-created! account-changed! provider-changed! reload!
           initial-search expanded-account-id]}]
  [ds/admin
   {:accounts (mapv account-props accounts)
    :state state
    :t (i18n/translator (or locale :zh))
    :icon icons/icon
    :home-link (route-event/link-attrs "/")
    :index-link (route-event/link-attrs (route/admin-thread-index-path))
    :initial-search initial-search
    :expanded-account-id expanded-account-id
    :filter-accounts model/filter-accounts
    :reload! reload!
    :create-account! (fn [identity-type identity-value]
                       (-> (chat-surface/post-json! "/api/admin/accounts"
                                                   {:identity-type identity-type
                                                    :identity-value identity-value})
                           (.then account-created!)))
    :save-active! (fn [user-id active]
                    (-> (chat-surface/post-json! "/api/admin/account/status"
                                                {:user-id user-id :active active})
                        (.then #(account-changed! (select-keys % [:user-id :active])))))
    :save-account-label! (fn [user-id label]
                           (-> (chat-surface/post-json! "/api/admin/account/label"
                                                       {:user-id user-id :admin-label label})
                               (.then (fn [updated]
                                        (account-changed! (select-keys updated [:user-id :admin-label]))
                                        (:admin-label updated)))))
    :save-provider! (partial save-provider! provider-changed!)}])

(rf/reg-view ^{:rf/id ::panel} panel
  "Super-admin account and provider-key workspace."
  []
  (let [{:keys [accounts state]} @(subscribe [sub/render-model-id])]
    [render {:accounts accounts
             :state state
             :locale @(subscribe (i18n/locale-query))
             :reload! #(dispatch [event/reload-id])
             :account-created! #(dispatch [event/account-created-id %])
             :account-changed! #(dispatch [event/account-changed-id %])
             :provider-changed! #(dispatch [event/provider-changed-id %1 %2])}]))
