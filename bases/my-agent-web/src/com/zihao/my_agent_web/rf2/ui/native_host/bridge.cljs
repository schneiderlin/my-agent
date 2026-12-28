(ns com.zihao.my-agent-web.rf2.ui.native-host.bridge
  "Low-level nativeCommand ABI leaf with no UI or router dependencies."
  (:require
   [com.zihao.my-agent-runner-state.interface :as state]))

(defn available?
  []
  (fn? (aget js/window "nativeCommand")))

(defn request!
  "Calls the native bridge without treating the response as Runner state.

   A call site names a declared command as a keyword and this is where it becomes
   the wire name, so both Runner UIs send one vocabulary and an undeclared
   command fails at the call site instead of answering `unsupported-action`."
  [action payload]
  (if-let [native-command (aget js/window "nativeCommand")]
    (.call native-command js/window
           (clj->js {:action (state/action-name action) :payload (or payload {})}))
    (js/Promise.reject (js/Error. "Native host is unavailable"))))
