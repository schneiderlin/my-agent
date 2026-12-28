(ns com.zihao.my-agent-web.rf2.ui.thread-attention.paths
  "State paths and the browser storage key for Thread attention.")

(def attention-path
  "Read position the shared Thread selector projects its unread indicator from."
  [:ui :thread-attention])

(def hidden-path
  "Whether the page is hidden. A hidden page is not reading anything."
  [:ui :page-hidden?])

(defn storage-key
  "One account's read position in this browser. Attention is browser presentation
   state, not a second record of the Thread."
  [user-id]
  (str "my-agent/thread-attention/" user-id))
