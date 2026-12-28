(ns com.zihao.my-agent-web.rf2.ui.thread-list.paths
  (:require
   [com.zihao.re-frame-runtime.interface :as paths]))

(def module-id :thread-list)
(def root-path (paths/module-root module-id))

(def new-thread-modal-path (paths/child-path paths/default-ui-root :new-thread-modal))
(def add-workdir-modal-path (paths/child-path paths/default-ui-root :add-workdir-modal))

(def command-intent-path (paths/field-path root-path :last-command-intent))

(defn root
  [db]
  (paths/read-module db root-path))

(defn assoc-root
  [db value]
  (paths/assoc-module db root-path value))

(defn update-root
  [db f & args]
  (apply paths/update-module db root-path f args))
