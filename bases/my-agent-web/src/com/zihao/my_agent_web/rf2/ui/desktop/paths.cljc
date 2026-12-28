(ns com.zihao.my-agent-web.rf2.ui.desktop.paths
  (:require
   [com.zihao.re-frame-runtime.interface :as paths]))

(def details-open-path
  (paths/child-path paths/default-ui-root :desktop :details-open?))

(def rail-width-path
  (paths/child-path paths/default-ui-root :desktop :rail-width))
