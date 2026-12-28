(ns com.zihao.agent-rf2-chat-surface.ui.thread-title.paths
  (:require
   [com.zihao.re-frame-runtime.interface :as paths]))

(def module-id :thread-title)
(def root-path (paths/module-root module-id))

(def edit-path (paths/field-path root-path :edit))
(def last-intent-path (paths/field-path root-path :last-intent))

(defn root
  [db]
  (paths/read-module db root-path))

(defn assoc-root
  [db value]
  (paths/assoc-module db root-path value))

(defn update-root
  [db f & args]
  (apply paths/update-module db root-path f args))
