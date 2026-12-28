(ns com.zihao.my-agent-web.rf2.ui.trajectory.paths
  (:require
   [com.zihao.re-frame-runtime.interface :as paths]))

(def module-id :trajectory)
(def root-path (paths/module-root module-id))

(def expanded-path (paths/field-path root-path :expanded?))
(def selected-segment-path (paths/field-path root-path :selected-segment-id))
