(ns com.zihao.agent-rf2-chat-surface.ui.thread-open
  (:require [com.zihao.re-frame-component.interface :as component]
            [com.zihao.re-frame-workspace.interface.click :as click]))

(defn tree-label-attrs [id on-thread-open]
  (when on-thread-open
    {:draggable true
     :on-drag-start (fn [e] (.setData (.-dataTransfer e) "application/x-my-agent-thread" id))
     :on-click-capture (component/tree-row-capture (click/capture-new-tab #(on-thread-open id %)))}))

(defn reference [props address on-open-thread]
  (component/thread-ref
   (cond-> props
     on-open-thread
     (assoc :on-open (fn [_] (on-open-thread address)))
     on-open-thread
     (assoc-in [:attrs :on-click-capture]
               (click/capture-new-tab #(on-open-thread (merge address %)))))))
