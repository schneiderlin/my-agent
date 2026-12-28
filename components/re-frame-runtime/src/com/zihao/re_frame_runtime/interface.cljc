(ns com.zihao.re-frame-runtime.interface
  "Public API for the re-frame2 runtime: app-db path helpers for UI modules and, in ClojureScript,
  the Reagent adapter plus bootstrap/read helpers for a running frame."
  (:require
   [com.zihao.re-frame-runtime.paths :as paths]
   #?(:cljs [com.zihao.re-frame-runtime.app :as app])))

(def default-ui-root
  "Conventional app-db root path of UI module state, `[:ui]`. The arity-1 `module-root` nests module
  state under it."
  paths/default-ui-root)

(defn path?
  "Tests whether a value is usable as an app-db path.

  Parameters:
  - `value` — value to test.

  Returns: true for a vector, false for anything else (lists, nil, maps)."
  [value]
  (paths/path? value))

(defn ensure-path
  "Validates an app-db path and returns it unchanged.

  Parameters:
  - `value` — candidate app-db path.
  - `attr` — optional name of the config attribute the path came from, used in the error data.

  Returns: `value` when it is a vector.

  Throws `ex-info` with `{:attr attr :value value}` when `value` is not a vector."
  [value attr]
  (paths/ensure-path value attr))

(defn child-path
  "Appends child segments to an app-db path.

  Parameters:
  - `root` — parent app-db path vector.
  - `segments` — the vararg list (zero or more) of child segments; nil segments are dropped.

  Returns: the extended path vector.

  Throws `ex-info` when `root` is not a vector."
  [root & segments]
  (apply paths/child-path root segments))

(defn module-root
  "Returns the conventional app-db root path of a module.

  Parameters:
  - `module-id` — module id keyword; with one argument the parent is `default-ui-root`.
  - `parent-path` — parent app-db path vector when the module is nested elsewhere.
  - `instance-id` — instance slot for a reusable module mounted more than once; the path becomes
    `<parent-path>/<module-id>/:instances/<instance-id>`.

  Returns: the module root path vector."
  ([module-id]
   (paths/module-root module-id))
  ([parent-path module-id]
   (paths/module-root parent-path module-id))
  ([parent-path module-id instance-id]
   (paths/module-root parent-path module-id instance-id)))

(defn field-path
  "Returns the app-db path of one field of a module.

  Parameters:
  - `module-path` — module root path vector.
  - `field` — field key inside the module state.

  Returns: the field path vector.

  Throws `ex-info` when `module-path` is not a vector."
  [module-path field]
  (paths/field-path module-path field))

(defn read-module
  "Reads a module's state out of app-db.

  Parameters:
  - `db` — app-db map.
  - `module-path` — module root path vector.

  Returns: the value stored at `module-path`, or nil when nothing is stored.

  Throws `ex-info` when `module-path` is not a vector."
  [db module-path]
  (paths/read-module db module-path))

(defn assoc-module
  "Replaces a module's state in app-db.

  Parameters:
  - `db` — app-db map.
  - `module-path` — module root path vector.
  - `value` — the module state to store.

  Returns: the updated app-db.

  Throws `ex-info` when `module-path` is not a vector."
  [db module-path value]
  (paths/assoc-module db module-path value))

(defn update-module
  "Updates a module's state in app-db with a function.

  Parameters:
  - `db` — app-db map.
  - `module-path` — module root path vector.
  - `f` — function applied to the current module state.
  - `args` — the vararg list (zero or more) of extra arguments passed to `f`.

  Returns: the updated app-db.

  Throws `ex-info` when `module-path` is not a vector."
  [db module-path f & args]
  (apply paths/update-module db module-path f args))

#?(:cljs
   (def default-adapter
     "The Reagent substrate adapter map re-frame2 is installed with: `:kind :rf.adapter/reagent`
     plus the substrate operations re-frame2 calls (`:current-frame`, `:current-component`, `:atom`,
     `:ratom?`, and the context-provider hook). Pass another adapter to `init!` through `:adapter`
     to render with a different substrate."
     app/default-adapter))

#?(:cljs
   (defn dispatch-sync-all!
     "Dispatches several events synchronously, one after another.

     Parameters:
     - `events` — sequence of event vectors.
     - `opts` — dispatch options passed to every `dispatch-sync` call.

     Returns: `{:ok? true :events <vector of the dispatched events> :sync? true}`."
     [events opts]
     (app/dispatch-sync-all! events opts)))

#?(:cljs
   (defn dispatch-all!
     "Queues several events through the normal asynchronous dispatch.

     Parameters:
     - `events` — sequence of event vectors.
     - `opts` — dispatch options passed to every `dispatch` call.

     Returns: `{:ok? true :events <vector of the queued events> :sync? false}`."
     [events opts]
     (app/dispatch-all! events opts)))

#?(:cljs
   (defn init!
     "Initializes re-frame2 for a Reagent app and dispatches the bootstrap events.

     Parameters:
     - `opts` — bootstrap options:
       - `:adapter` — adapter map; defaults to `default-adapter`.
       - `:sync-events` — event vectors dispatched with `dispatch-sync` after initialization.
       - `:events` — event vectors dispatched asynchronously after the sync events.
       - `:dispatch-opts` — dispatch options passed to both dispatch passes.

     Returns: `{:ok? true :sync-events <vector> :events <vector>}`."
     ([]
      (app/init!))
     ([opts]
      (app/init! opts))))

#?(:cljs
   (defn frame-ids
     "Lists the ids of the frames re-frame2 currently knows about.

     Returns: collection of frame ids."
     []
     (app/frame-ids)))

#?(:cljs
   (defn frame-db
     "Reads the app-db of one frame.

     Parameters:
     - `frame-id` — id of the frame to read.

     Returns: the frame's app-db value."
     [frame-id]
     (app/frame-db frame-id)))
