(ns com.zihao.agent-rf2-chat-surface.ui.composer.paths
  (:require
   [com.zihao.re-frame-runtime.interface :as paths]))

(def module-id :composer)
(def root-path (paths/module-root module-id))
(def threads-path (paths/field-path root-path :threads))

(defn thread-root-path
  [thread-id]
  (paths/child-path threads-path thread-id))

(defn thread-field-path
  [thread-id field]
  (paths/field-path (thread-root-path thread-id) field))

(defn root
  [db thread-id]
  (paths/read-module db (thread-root-path thread-id)))

(defn assoc-root
  [db thread-id value]
  (paths/assoc-module db (thread-root-path thread-id) value))

(defn update-root
  [db thread-id f & args]
  (apply paths/update-module db (thread-root-path thread-id) f args))
