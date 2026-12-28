(ns com.zihao.my-agent-web.rf2.ui.native-host.diagnostics
  (:require [com.zihao.my-agent-runner-state.interface :as state]))

(defn- context
  []
  {:pathname (.-pathname js/window.location)
   :visibility (.-visibilityState js/document)
   :app-children (or (some-> (.getElementById js/document "app")
                             .-children
                             .-length)
                     -1)
   :timestamp (.toISOString (js/Date.))})

(defn report!
  "Reports bounded metadata to the native Runner log. Never pass credentials or payloads."
  ([event]
   (report! event nil))
  ([event details]
   (when-let [native-command (aget js/window "nativeCommand")]
     (-> (.call native-command
                js/window
                (clj->js {:action (state/action-name :web-diagnostic)
                          :payload (merge (context)
                                          {:event event}
                                          details)}))
         ;; Diagnostics must never alter application behavior.
         (.catch (fn [_] nil))))))
