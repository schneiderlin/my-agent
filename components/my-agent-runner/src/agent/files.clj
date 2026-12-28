(ns agent.files (:require [my-agent-runner.kernel.bridge :as bridge]))
(defn edit! [args] (bridge/request! :files/edit args))
