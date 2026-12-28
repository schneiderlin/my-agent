(ns agent.compact
  "Server-owned context projection. Requests run at the next complete Turn boundary."
  (:require [my-agent-runner.kernel.bridge :as bridge]))

(defn status []
  (bridge/request! :compact/request {:operation "status" :instructions nil}))

(defn request!
  "Schedule compaction after this Turn; optional :instructions guide its summary.
   This does not change the current cell's context or inspect/reset kernel heap."
  ([] (request! {}))
  ([args] (bridge/request! :compact/request {:operation "request" :instructions (:instructions args)})))
