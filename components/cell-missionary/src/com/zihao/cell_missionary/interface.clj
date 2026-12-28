(ns com.zihao.cell-missionary.interface
  (:require [com.zihao.cell.interface :as cell]
            [missionary.core :as m]))

(defn- check! [id path phase valid?]
  (when-not valid?
    (throw (ex-info (str "Invalid " (name phase) " at " path " (" id ")")
                    {:cell id :path path :phase phase}))))

(defn pending-waits
  "Unanswered requests in one run. Wait IDs are local to this run."
  [{:keys [read!]}]
  (m/sp
    (into {} (keep (fn [[id entry]]
                     (when-not (contains? entry :answer) [id (:request entry)])))
          (m/? (read!)))))

(defn resolve!
  "Persist the externally validated answer once. Repeated identical deliveries are safe."
  [{:keys [update!]} id answer]
  (update! (fn [entries]
             (let [entry (get entries id)]
               (cond
                 (nil? entry) (throw (ex-info "Unknown wait" {:id id}))
                 (not (contains? entry :answer)) (assoc-in entries [id :answer] answer)
                 (= answer (:answer entry)) entries
                 :else (throw (ex-info "Conflicting answer" {:id id})))))))

(defn- await! [{:keys [update! await-answer!]} path k request]
  (m/sp
    (let [id [path k]
          entries (m/? (update! (fn [entries]
                                  (if-let [entry (get entries id)]
                                    (if (= request (:request entry)) entries
                                        (throw (ex-info "Wait request changed" {:id id})))
                                    (assoc entries id {:request request})))))
          entry (get entries id)]
      (if (contains? entry :answer)
        (:answer entry)
        (m/? (await-answer! id))))))

(defn- replay [{:keys [load! save! waits]} {:keys [path cell input validate]} start]
  (m/sp
    (let [id (:id cell)
          key [:call path]
          identity-record {:cell id :input input}
          saved (m/? (load! key))]
      (if saved
        (check! id path :replay (= identity-record (select-keys saved [:cell :input])))
        (m/? (save! key identity-record)))
      (if (contains? saved :output)
        (validate :output (:output saved))
        (let [checkpoint {:load! (fn [k] (load! [:checkpoint path k]))
                          :save! (fn [k v] (save! [:checkpoint path k] v))}
              scope (cond-> {:checkpoint checkpoint}
                      waits (assoc :await! (partial await! waits path)))
              result (m/? (start scope))]
          (m/? (save! key (assoc identity-record :output result)))
          result)))))

(defn- execute [journal seen factories {:keys [path cell input validate start] :as invocation}]
  (m/sp
    (validate :input input)
    (let [run (fn [scope]
                (m/sp
                  (let [extra (reduce-kv (fn [env k factory] (assoc env k (factory scope)))
                                         (select-keys scope [:checkpoint])
                                         (select-keys factories (:requires cell)))]
                    (validate :output (m/? (start extra))))))]
      (if journal
        (do (check! (:id cell) path :duplicate-step
                    (not (contains? (first (swap-vals! seen conj path)) path)))
            (m/? (replay journal invocation run)))
        (m/? (run {}))))))

(defn task
  "Build a cold task. :overrides maps Cell ids to (fn [env input] task) for
   this root and its descendants. Overrides keep both schemas and see only
   supplied, declared resources, but need not provide the original dependencies.
   The root must declare :missionary/task. Synchronous children return ordinary
   values and recompute when their enclosing task replays unfinished work.
   Optional :journal is private to one run, with cold (:load! key) and
   (:save! key value) tasks. Use stable unique steps and a single active runner.
   Cells declaring :checkpoint get the same operations scoped to their path.
   :scoped-resources maps required resource names to factories receiving this
   checkpoint and, with :journal :waits, an invocation-local (await! key request).
   A wait store provides cold read!, atomic update! returning the new map and
   await-answer! which must observe answers already committed before subscription."
  ([root resources input] (task root resources input {}))
  ([root resources input {:keys [overrides journal scoped-resources]}]
   (m/sp
     (check! (:id root) [(:id root)] :execution (= :missionary/task (:execution root)))
     (let [executor (partial execute journal (when journal (atom #{})) scoped-resources)]
       (m/? (cell/invoke root resources input
                         {:overrides overrides :executors {:missionary/task executor}}))))))
