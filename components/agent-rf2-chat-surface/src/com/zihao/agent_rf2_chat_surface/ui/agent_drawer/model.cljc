(ns com.zihao.agent-rf2-chat-surface.ui.agent-drawer.model)

(def open-path [:ui :agent-drawer :open?])

(defn open?
  [state]
  (true? (get-in state open-path)))

(defn set-open
  [state value]
  (assoc-in state open-path (boolean value)))

(defn open
  [state]
  (set-open state true))

(defn close
  [state]
  (set-open state false))

(defn toggle
  [state]
  (set-open state (not (open? state))))
