(ns com.zihao.cell.interface
  (:require [malli.core :as malli]))

(defmacro hint [_description expr] expr)

(defn- invalid! [id path phase]
  (throw (ex-info (str "Invalid " (name phase) " at " path " (" id ")")
                  {:cell id :path path :phase phase})))

(defn- validate! [{:keys [id schema]} path phase value]
  (when-not (malli/validate (get schema phase) value)
    (invalid! id path phase))
  value)

(defn- run [resources overrides path {:keys [id requires impl]} input call]
  (let [override (find overrides id)
        f (if override (val override) impl)]
    (when-not f
      (throw (ex-info "Cell not implemented" {:cell id :path path :phase :implementation})))
    (when-not (or override (every? #(contains? resources %) requires))
      (invalid! id path :resources))
    (f (assoc (select-keys resources requires) :call call) input)))

(defn invoke
  "Invoke a Cell with only its declared resources and a path-local call.
   :overrides replaces implementations by ID for this tree only. A declared
   :execution needs a matching executor, which controls when validation and
   execution happen. Unmarked Cells return their value directly."
  ([cell input] (invoke cell {} input))
  ([cell resources input] (invoke cell resources input {}))
  ([root resources input {:keys [overrides executors]}]
   (letfn [(visit [path {:keys [id execution] :as cell} value]
             (let [call (fn [step child data] (visit (conj path step) child data))
                   start (fn [extra] (run (merge resources extra) overrides path cell value call))
                   validate (partial validate! cell path)]
               (if (nil? execution)
                 (do (validate :input value)
                     (validate :output (start nil)))
                 (if-let [execute (get executors execution)]
                   (execute {:path path :cell cell :input value :start start :validate validate})
                   (invalid! id path :execution)))))]
     (visit [(:id root)] root input))))
