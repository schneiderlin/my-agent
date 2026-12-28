(ns agent.media (:require [my-agent-runner.kernel.bridge :as bridge]))
(defn show-image! [args] (bridge/request! :media/show-image args))
(defn render! [args] (bridge/request! :media/render args))
