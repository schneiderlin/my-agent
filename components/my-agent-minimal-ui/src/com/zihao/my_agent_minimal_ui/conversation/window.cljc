(ns com.zihao.my-agent-minimal-ui.conversation.window
  (:require [com.zihao.agent-session-state.interface.chat :as chat]))

(defn group-page-size [n]
  (min chat/max-window-limit (quot chat/child-window-budget (max 1 n))))

(defn group-pages [groups offsets]
  ;; A closing panel can still be mounted. Only an absent offset defaults to page one.
  (let [open (for [[id total] groups
                   :let [offset (get offsets id 0)]
                   :when (and (some? offset) (pos? total))]
               [id total (if (< offset total) offset 0)])
        size (group-page-size (count open))]
    (into {} (for [[id total start] open]
               [id {:start start :limit (min size (- total start))}]))))
