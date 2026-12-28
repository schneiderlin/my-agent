(ns com.zihao.agent-rf2-chat-surface.ui.conversation.paths
  (:require
   [com.zihao.re-frame-runtime.interface :as paths]))

(def module-id :conversation)
(def root-path (paths/module-root module-id))

(defn thread-root-path [thread-id]
  (paths/child-path root-path :threads thread-id))

(def copied-step-reference-path (paths/field-path root-path :copied-step-reference))
(def collapsed-tool-sections-path (paths/field-path root-path :collapsed-tool-sections))
(def diff-enhancements-path (paths/field-path root-path :diff-enhancements))
(def diff-context-path (paths/field-path root-path :diff-context))
(def last-intent-path (paths/field-path root-path :last-intent))
(def truncate-pending-path (paths/field-path root-path :truncate-pending))

(defn root
  [db]
  (paths/read-module db root-path))

(defn assoc-root
  [db value]
  (paths/assoc-module db root-path value))

(defn update-root
  [db f & args]
  (apply paths/update-module db root-path f args))
