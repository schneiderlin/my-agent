(ns com.zihao.my-agent-web.rf2.ui.error-dialog.paths
  (:require
   [com.zihao.re-frame-runtime.interface :as paths]))

(def module-id :error-dialog)
(def root-path (paths/module-root module-id))

(def dismissed-signature-path (paths/field-path root-path :dismissed-signature))

(defn root
  [db]
  (paths/read-module db root-path))

(defn assoc-root
  [db value]
  (paths/assoc-module db root-path value))

(defn update-root
  [db f & args]
  (apply paths/update-module db root-path f args))
