(ns my-agent-runner.delivery
  "Directory announcements only. The Server initiates result delivery."
  (:require [my-agent-runner.directories :as directories]
            [my-agent-runner.logging :as log]))

(defn advertise!
  "Return the new observer state only after successful IO; failed sends retry.
   A replacement connection receives a fresh report even if paths are unchanged."
  [config transport previous]
  (when transport
    (let [choices (directories/directories config)]
      (when (or (not (identical? transport (:transport previous)))
                (not= choices (:directories previous)))
        ((:send-directories! transport) choices))
      {:transport transport :directories choices})))

(defn start! [_store config transport interval-ms]
  (when-not (pos? interval-ms) (throw (ex-info "Directory interval must be positive" {})))
  (let [stop (promise)
        worker (future
                 (loop [previous nil]
                   (when-not (realized? stop)
                     (let [next (try (advertise! config @transport previous)
                                     (catch Exception error
                                       (log/log! :result-delivery-retry (log/error-fields error))
                                       previous))]
                       (when-not (= :stopped (deref stop interval-ms :tick)) (recur next))))))]
    {:stop stop :worker worker}))

(defn stop! [{:keys [stop worker]}] (deliver stop :stopped) @worker nil)
