(ns com.zihao.my-agent-web.rf2.ui.mobile.model
  (:require
   [clojure.string :as str]
   [com.zihao.agent-rf2-chat-surface.interface.thread :as chat-model]
   [com.zihao.my-agent-web.rf2.ui.learning-machine.model :as learning-model]
   [com.zihao.my-agent-web.rf2.ui.mobile.paths :as paths]))

(def set-layout-mode-action "mobile/set-layout-mode")
(def back-to-threads-action "mobile/back-to-threads")
(def open-details-action "mobile/open-details")
(def close-details-action "mobile/close-details")

(defn normalize-layout-mode
  [layout-mode]
  (case layout-mode
    :mobile :mobile
    "mobile" :mobile
    :desktop :desktop
    "desktop" :desktop
    :desktop))

(defn set-layout-mode
  [state layout-mode]
  (assoc-in state paths/layout-mode-path
            (normalize-layout-mode layout-mode)))

(defn open-thread-view
  [state thread-id]
  (let [thread-id (chat-model/normalize-thread-id thread-id)]
    (if (str/blank? thread-id)
      state
      (-> state
          (assoc-in paths/thread-view-path true)
          (assoc-in paths/details-open-path false)))))

(defn back-to-thread-list
  [state]
  (-> state
      (assoc-in paths/thread-view-path false)
      (assoc-in paths/details-open-path false)))

(defn open-details
  [state]
  (assoc-in state paths/details-open-path true))

(defn close-details
  [state]
  (assoc-in state paths/details-open-path false))

(defn build-render-model
  [state]
  (let [active-thread-id (chat-model/current-active-thread-id state)
        active-thread (chat-model/resolved-active-thread state)
        learning (learning-model/state-flags (learning-model/derived-state state))]
    {:layout-mode (normalize-layout-mode (get-in state paths/layout-mode-path))
     :thread-view? (boolean (get-in state paths/thread-view-path))
     :details-open? (boolean (get-in state paths/details-open-path))
     :active-thread-id active-thread-id
     :active-thread active-thread
     :workdirs (vec (or (:workdirs state) []))
     :learning? (:workflow? learning)
     :learning-waiting? (:waiting? learning)
     :learning-plan? (:plan? learning)
     :learning-question-collapsed? (:question-collapsed? learning)
     :thread-title (or (:title active-thread) "Untitled thread")
     :details-enabled? (boolean active-thread-id)}))
