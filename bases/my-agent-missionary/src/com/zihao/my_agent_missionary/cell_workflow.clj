(ns com.zihao.my-agent-missionary.cell-workflow
  "My Agent refusals and workflow diagnostics."
  (:require [com.zihao.cell-missionary.interface :as runtime]
            [missionary.core :as m]))

(def schemas
  {:cell/refusal [:map [:code :keyword] [:message :string] [:status {:optional true} :int]]})

(def refused [:map [:refusal (:cell/refusal schemas)]])

(defn guard [body]
  (try
    (body)
    (catch clojure.lang.ExceptionInfo error
      (let [{:keys [code status message]} (ex-data error)]
        (if code
          {:refusal (cond-> {:code code :message (or message (ex-message error))}
                      status (assoc :status status))}
          (throw error))))))

(defn step
  "Preserve the host's workflow error code and diagnostic resource name."
  ([root resources input] (step root resources input {}))
  ([root resources input options]
   (m/sp
     (try
       (m/? (runtime/task root resources input options))
       (catch missionary.Cancelled e (throw e))
       (catch Exception e
         (let [resource (case (:id root)
                          :http/create-request "workflows/thread-request-http.edn"
                          :tool/create-request "workflows/thread-request-tool.edn"
                          (str "workflows/" (name (:id root)) ".edn"))]
           (throw (ex-info (str "Workflow " resource " failed: " (ex-message e))
                           {:code :workflow_failed :resource resource} e))))))))
