(ns com.zihao.agent-rf2-chat-surface.interface.conversation-runtime
  (:require [com.zihao.agent-rf2-chat-surface.interface.conversation-window :as plan]
            [com.zihao.agent-rf2-chat-surface.ui.annotation :as annotation]
            [com.zihao.agent-rf2-chat-surface.ui.conversation.event]
            [com.zihao.agent-rf2-chat-surface.ui.conversation.navigation :as navigation]
            [com.zihao.agent-rf2-chat-surface.ui.conversation.sub :as sub]
            [re-frame.core :as rf]))

(def message-navigation navigation/controls)
(def render-model-id sub/render-model-id)
(def item-id sub/item-id)
(def turn-ids-id sub/turn-ids-id)
(def outline-id sub/outline-id)
(def window-group-id sub/window-group-id)
(def ref-row-id sub/ref-row-id)
(def row-ref sub/row-ref)
(def notes-for-reply ::annotation/for-reply)
(def mutate-note! annotation/mutate!)

(defn landing-options [{:keys [session-key media-base window]} opts]
  (if (and (:prefer-group? opts) (:anchor-row-id opts) session-key)
    (plan/landing-options
     opts (if window
            (for [[id children] (:children window)] [id (:keys children)])
            (let [turns @(rf/subscribe [turn-ids-id session-key])
                  outline @(rf/subscribe [outline-id session-key turns media-base])]
              (for [{:keys [group-id members]} outline :when group-id]
                [group-id (map ref-row-id members)]))))
    opts))

(defn anchor-node [^js node anchor-id]
  (some (fn [^js element]
          (cond
            (= anchor-id (.getAttribute element "data-group-id"))
            (.querySelector element "[data-action='conversation/toggle-tool-group']")
            (or (= anchor-id (.getAttribute element "data-row-id"))
                (= anchor-id (.getAttribute element "data-step-id"))) element))
        (array-seq (.querySelectorAll node "[data-row-id], [data-step-id], [data-group-id]"))))

(defn resume-scroll!
  "Keep a detached reader's position across a hidden tab's resource release.
   Read the last scroll event because the empty transcript already clamped the DOM."
  [^js node state previous current]
  (when (and node (get-in current [:context :thread-id]))
    (let [{:keys [following? last-scroll-top suspended-top]} @state]
      (cond
        (:anchor-row-id current) (swap! state dissoc :suspended-top)
        (and (:has-items? previous) (:loading? current) (not following?))
        (swap! state assoc :suspended-top last-scroll-top)
        (and suspended-top (:has-items? current))
        (do (set! (.-scrollTop node) suspended-top)
            (swap! state #(-> % (dissoc :suspended-top)
                              (assoc :following? false :last-scroll-top (.-scrollTop node)))))))))
