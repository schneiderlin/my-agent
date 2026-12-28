(ns com.zihao.my-agent-web.rf2.ui.error-dialog.model
  (:require
   [clojure.string :as str]
   [com.zihao.agent-rf2-chat-surface.interface :as command-model]
   [com.zihao.my-agent-web.rf2.ui.error-dialog.paths :as paths]))

(def dismiss-action "error-dialog/dismiss")

(defn- text-value
  [value]
  (let [value* (cond
                 (keyword? value) (name value)
                 (nil? value) nil
                 :else (str value))]
    (when-not (str/blank? (or value* ""))
      value*)))

(defn attr-value
  [value]
  (or (text-value value) ""))

(defn response-message
  [payload]
  (cond
    (map? payload)
    (or (get-in payload [:error :message])
        (when (string? (:error payload))
          (:error payload))
        (:message payload)
        (some-> (get-in payload [:error :code]) name))

    (string? payload)
    payload

    :else
    nil))

(defn command-error-message
  [command-error]
  (or (text-value (response-message (get-in command-error [:error :response-body])))
      (text-value (get-in command-error [:error :message]))
      (text-value (get-in command-error [:error :response-text]))
      (when command-error "Command failed.")))

(defn error-signature
  [command-error]
  (when command-error
    {:status-key (or (:status-key command-error)
                     (command-model/status-key command-error))
     :thread-id (:thread-id command-error)
     :command-id (:command-id command-error)
     :updated-at-ms (:updated-at-ms command-error)
     :message (command-error-message command-error)}))

(defn dismissed?
  [state command-error]
  (= (get-in state paths/dismissed-signature-path)
     (error-signature command-error)))

(defn dismiss
  [state error-dialog]
  (if-let [signature (or (:signature error-dialog)
                        (error-signature error-dialog))]
    (assoc-in state paths/dismissed-signature-path signature)
    state))

(defn build-render-model
  [state]
  (let [command-error (command-model/latest-error-status state)
        message (command-error-message command-error)]
    (if (and command-error
             message
             (not (dismissed? state command-error)))
      {:open? true
       :signature (error-signature command-error)
       :message message
       :source (:source command-error)
       :action (:action command-error)
       :op (:op command-error)
       :status-key (or (:status-key command-error)
                       (command-model/status-key command-error))
       :http-status (get-in command-error [:error :http-status])}
      {:open? false})))
