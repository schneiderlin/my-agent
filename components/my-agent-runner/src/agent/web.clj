(ns agent.web (:require [my-agent-runner.kernel.bridge :as bridge]))
(defn search [args] (bridge/request! :web/search args))
(defn fetch [args] (bridge/request! :web/fetch args))
