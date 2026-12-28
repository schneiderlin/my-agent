(ns com.zihao.my-agent-graphite-ui.admin-threads.view
  (:require
   [com.zihao.my-agent-graphite-ui.conversation.view :as conversation]
   [com.zihao.my-agent-graphite-ui.shell-style :as sx]
   [com.zihao.my-agent-graphite-ui.thread-selector.view :as selector]))

(defn- account-label
  [{:keys [identity-type identity-value]}]
  (str identity-value " · " identity-type))

(defn render
  [{:keys [status account session-user-id active-thread-id threads icon back-link
           selector-props conversation-props]}]
  [:div (sx/merge-attrs
         {:class "my-agent-web-scope" :data-page "admin-threads" :data-state (name status)}
         :adminThreadPage)
   [:header (sx/attrs :adminThreadMasthead)
    [:a (sx/merge-attrs back-link :adminThreadBack)
     (icon :arrow-left {:size 15}) "Accounts"]
    [:div (sx/attrs :adminThreadIdentity)
     [:span (sx/attrs :adminThreadEyebrow) "Read-only inspection"]
     [:strong (account-label (or account {:identity-type "account" :identity-value session-user-id}))]]
    [:span (sx/attrs :adminThreadReadOnly) "READ ONLY"]]
   (case status
     :loading [:main (sx/attrs :adminThreadCentered) "Loading Threads…"]
     :forbidden [:main (sx/attrs :adminThreadCentered) [:p {:role "alert"} "Admin access required."]]
     :error [:main (sx/attrs :adminThreadCentered) [:p {:role "alert"} "Unable to load this account’s Threads."]]
     :empty [:main (sx/attrs :adminThreadCentered) "This account has no Threads."]
     [:main (sx/attrs :adminThreadLayout)
      [:aside (sx/attrs :adminThreadRail)
       [selector/panel selector-props]]
      [:section (sx/attrs :adminThreadWorkspace)
       [:header (sx/attrs :adminThreadSheetHeader)
        [:h1 (sx/attrs :adminThreadSheetTitle)
         (or (:title (some #(when (= active-thread-id (:id %)) %) threads))
             "Child Thread")]
        [:span (sx/attrs :adminThreadSheetSubtitle)
         "Messages, thinking, tool calls, and results"]]
       (if-not active-thread-id
         [:div (sx/attrs :adminThreadCentered) "Select a Thread to inspect."]
         [:div (sx/attrs :adminThreadConversation)
          [conversation/panel conversation-props]])
       [:footer (sx/attrs :adminThreadFooter)
        (icon :eye {:size 14})
        "Inspection mode — changes and replies are disabled"]]])])
