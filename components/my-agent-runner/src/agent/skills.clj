(ns agent.skills (:refer-clojure :exclude [load]) (:require [my-agent-runner.kernel.bridge :as bridge]))
(defn load [args] (bridge/request! :skills/load args))
