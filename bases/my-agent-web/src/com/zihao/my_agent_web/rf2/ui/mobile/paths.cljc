(ns com.zihao.my-agent-web.rf2.ui.mobile.paths
  (:require
   [com.zihao.re-frame-runtime.interface :as paths]))

(def module-id :mobile)
(def root-path (paths/module-root module-id))

(def layout-mode-path (paths/child-path paths/default-ui-root :layout-mode))
(def thread-view-path (paths/child-path paths/default-ui-root :mobile :thread-view?))
(def details-open-path (paths/child-path paths/default-ui-root :mobile :details-open?))

(defn root
  [db]
  (paths/read-module db root-path))

(defn assoc-root
  [db value]
  (paths/assoc-module db root-path value))

(defn update-root
  [db f & args]
  (apply paths/update-module db root-path f args))
