(ns com.zihao.re-frame-runtime.paths
  "Pure app-db path helpers for re-frame2 UI modules.")

(def default-ui-root [:ui])

(defn path?
  [value]
  (vector? value))

(defn ensure-path
  [value attr]
  (when-not (path? value)
    (throw (ex-info "Expected an app-db path vector"
                    {:attr attr
                     :value value})))
  value)

(defn child-path
  "Append non-nil child segments to an app-db path."
  [root & segments]
  (let [root (ensure-path root :root)]
    (into root (remove nil?) segments)))

(defn module-root
  "Return the conventional root path for a module.

  Arity 1 uses `[:ui]` as the parent path. Arity 3 uses an instance slot
  for reusable modules with multiple mounted instances."
  ([module-id]
   (module-root default-ui-root module-id))
  ([parent-path module-id]
   (child-path parent-path module-id))
  ([parent-path module-id instance-id]
   (child-path parent-path module-id :instances instance-id)))

(defn field-path
  [module-path field]
  (child-path module-path field))

(defn read-module
  [db module-path]
  (get-in db (ensure-path module-path :module-path)))

(defn assoc-module
  [db module-path value]
  (assoc-in db (ensure-path module-path :module-path) value))

(defn update-module
  [db module-path f & args]
  (apply update-in db (ensure-path module-path :module-path) f args))

