(ns com.zihao.my-agent-graphite-ui.thread-attention.view
  "The one dot a Thread carries, wherever a Thread is named.

   A row in the Thread list and a chip that names a Thread elsewhere (who sent
   this, what a tool just created) read the same states, so they paint the same
   element: this is that element, and the only implementation of it. A second
   copy is how the two surfaces would drift into two visual languages for one
   fact.

   The dot carries no visible text, so its accessible name carries the state."
  (:require
   [com.zihao.my-agent-graphite-ui.icons :as icons]
   [com.zihao.my-agent-graphite-ui.shared-attrs :as sx]))

(def default-copy
  "Fallback accessible names. A host that localizes passes the same keys."
  {:status-active "Agent working"
   :status-waiting-user "Waiting for you"
   :status-unread "Unread"
   :status-failed "Failed"})

(defn- attention-label
  "The indicator has no visible text, so its accessible name carries the state."
  [copy attention]
  (case attention
    :waiting-user (:status-waiting-user copy)
    :running (:status-active copy)
    :unread-completed (:status-unread copy)
    :unread-failed (:status-failed copy)))

(defn indicator
  "One state dot for one Thread, or nil when there is nothing to show.

   A folded branch's dot stands for everything inside it."
  ([mobile? copy attention]
   (indicator mobile? copy attention false))
  ([mobile? copy attention branch-dot?]
   (when attention
     (let [copy (merge default-copy copy)
           label (attention-label copy attention)]
       [:span (sx/merge-ui-attrs
               {:data-attention (name attention)
                :role "img"
                :title label
                :aria-label label}
               (sx/attrs "graphite-chat__thread-attention" :threadAttention)
               (when branch-dot?
                 (sx/attrs "graphite-chat__branch-attention"
                           (if mobile? :mobileBranchAttention :threadBranchAttention)))
               (case attention
                 :waiting-user {:class "graphite-chat__thread-attention-waiting-user"
                                :style {:display "inline-flex" :width 16 :height 16 :color "#d5610b"}}
                 :running (sx/attrs "graphite-chat__thread-attention-running" :threadAttentionRunning)
                 :unread-completed (sx/attrs "graphite-chat__thread-attention-unread" :threadAttentionUnread)
                 :unread-failed (sx/attrs "graphite-chat__thread-attention-unread-failed" :threadAttentionUnreadFailed)))
        (when (= :waiting-user attention)
          (icons/icon :circle-question-mark {:size 16}))]))))
