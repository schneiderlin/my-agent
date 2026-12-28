(ns com.zihao.my-agent-web.rf2.ui.details.paths
  (:require
   [com.zihao.re-frame-runtime.interface :as paths]))

(def module-id :details)
(def root-path (paths/module-root module-id))

(def expanded-sections-path (paths/field-path root-path :expanded-sections))
(def editor-path (paths/field-path root-path :model-editor))
