(ns com.zihao.my-agent-web.rf2.ui.knowledge-graph.model
  (:require
   [clojure.string :as str]))

(def settings-storage-key "my-agent/knowledge-graph/render-settings/v1")
(def state-path [:ui :knowledge-graph])
(def activity-path [:ui :graph-activity])
(def sync-path [:ui :graph-sync])

(def extraction-phases [:extract :audit :merge])

(def empty-snapshot
  {:nodes []
   :propositions []
   :edges []
   :logical-edges []
   :imp-links []
   :chains []
   :clusters []
   :sessions {}
   :file-sources {}
   :node-sessions {}})

(defn loading
  [state]
  (assoc state :status :loading :error nil))

(defn loaded
  [_state snapshot]
  {:status :ready
   :snapshot (merge empty-snapshot (or snapshot {}))
   :error nil})

(defn load-failed
  [state error]
  (assoc state :status :error :error error))

(defn runtime-model
  [state]
  {:state (or (:status state) :loading)
   :snapshot (or (:snapshot state) empty-snapshot)
   :error (:error state)})

(defn activity-model [{:keys [extractions error command-error]}]
  ;; Live first, then newest first. A completion or cancellation supersedes
  ;; earlier failures even though it has no row in the panel.
  (let [source-id #(get-in % [:source :id])
        by-source (group-by source-id extractions)
        latest (map (comp first by-source) (distinct (map source-id extractions)))
        {runs "running" failures "failed"} (group-by :status latest)]
    {:runs runs :failures failures :loading? (nil? extractions)
     :error (or error command-error)}))

(defn poll-delay [owners rows]
  (let [graph? (contains? owners :graph)]
    (cond
      (some #(and (= "running" (:status %))
                  (or graph? (contains? owners (get-in % [:source :id])))) rows) 1500
      graph? 30000)))

(defn thread-run [extractions thread-id]
  ;; The server orders live runs first, then newest history first.
  (some #(when (= thread-id (get-in % [:source :id]))
           (select-keys % [:id :status])) extractions))

(defn extraction-phase
  [run]
  (case (:phase run)
    "queued" :queued
    "extracting" :extract
    "auditing" :audit
    "merging" :merge
    :extract))

(defn phase-state
  [run phase]
  (let [active (extraction-phase run)
        phase-index (zipmap extraction-phases (range))]
    (cond
      (= :queued active) :pending
      (= phase active) :active
      (< (get phase-index phase) (get phase-index active)) :complete
      :else :pending)))

(defn stage-summary
  [run]
  (let [phase (extraction-phase run)
        stage (get-in run [:stages (case phase :extract :extractor :audit :auditor nil)])
        turns (:stage-turns run)]
    {:phase phase
     :model (when-not (= "unknown" (:model stage)) (:model stage))
     :turns turns}))

(defn elapsed-ms
  [started-at now-ms]
  (max 0 (- now-ms (or started-at now-ms))))

(defn format-duration
  [duration-ms]
  (let [seconds (quot (max 0 (or duration-ms 0)) 1000)]
    (if (< seconds 60)
      (str seconds "s")
      (str (quot seconds 60) "m " (mod seconds 60) "s"))))

(defn should-refresh-snapshot? [{:keys [status snapshot request-id]} revision]
  (and (= :ready status) (nil? request-id) (some? revision)
       (not= revision (:graph-revision snapshot))))

(defn should-auto-open-extractions?
  [active-observed? extraction-dismissed? active-count]
  (and (not active-observed?)
       (not extraction-dismissed?)
       (pos? active-count)))

(def default-settings
  {:node-size 2
   :edge-width 1
   :arrowhead-size 2
   :regions {:enabled? true
             :padding 32
             :opacity 0.15
             :labels? true
             :label-size 14}
   :physics {:node-repulsion -240
             :edge-attraction 1
             :edge-length 40
             :central-pull 0.12
             :cluster-pull 0.15
             :friction 0.4
             :depth-anchor :off
             :depth-strength 0.8
             :depth-spacing 60
             :base-ring-radius 220}})

(defn- finite-number?
  [value]
  #?(:clj (and (number? value)
               (not (Double/isNaN (double value)))
               (not (Double/isInfinite (double value))))
     :cljs (and (number? value) (js/Number.isFinite value))))

(defn- clamp
  [value low high fallback]
  (let [value (if (finite-number? value) value fallback)]
    (min high (max low value))))

(defn sanitize-settings
  [candidate]
  (let [candidate (if (map? candidate) candidate {})
        regions (if (map? (:regions candidate)) (:regions candidate) {})
        physics (if (map? (:physics candidate)) (:physics candidate) {})
        defaults default-settings
        default-regions (:regions defaults)
        default-physics (:physics defaults)
        depth-anchor (if (contains? #{:off :vertical :radial} (:depth-anchor physics))
                       (:depth-anchor physics)
                       (:depth-anchor default-physics))]
    {:node-size (clamp (:node-size candidate) 1 6 (:node-size defaults))
     :edge-width (clamp (:edge-width candidate) 0.5 4 (:edge-width defaults))
     :arrowhead-size (clamp (:arrowhead-size candidate) 1 8 (:arrowhead-size defaults))
     :regions
     {:enabled? (if (boolean? (:enabled? regions))
                  (:enabled? regions)
                  (:enabled? default-regions))
      :padding (clamp (:padding regions) 8 96 (:padding default-regions))
      :opacity (clamp (:opacity regions) 0.05 0.5 (:opacity default-regions))
      :labels? (if (boolean? (:labels? regions))
                 (:labels? regions)
                 (:labels? default-regions))
      :label-size (clamp (:label-size regions) 10 24 (:label-size default-regions))}
     :physics
     {:node-repulsion (- (clamp (some-> (:node-repulsion physics) -)
                                120 480
                                (- (:node-repulsion default-physics))))
      :edge-attraction (clamp (:edge-attraction physics) 0.2 4
                              (:edge-attraction default-physics))
      :edge-length (clamp (:edge-length physics) 20 100 (:edge-length default-physics))
      :central-pull (clamp (:central-pull physics) 0.02 0.3 (:central-pull default-physics))
      :cluster-pull (clamp (:cluster-pull physics) 0 0.4 (:cluster-pull default-physics))
      :friction (clamp (:friction physics) 0.1 0.8 (:friction default-physics))
      :depth-anchor depth-anchor
      :depth-strength (clamp (:depth-strength physics) 0.1 2
                             (:depth-strength default-physics))
      :depth-spacing (clamp (:depth-spacing physics) 30 140
                            (:depth-spacing default-physics))
      :base-ring-radius (clamp (:base-ring-radius physics) 80 400
                               (:base-ring-radius default-physics))}}))

(defn matching-node-ids
  [nodes query]
  (let [query (some-> query str/trim str/lower-case)]
    (when-not (str/blank? query)
      (->> nodes
           (keep (fn [{:keys [id name statement]}]
                   (when (or (str/includes? (str/lower-case (or name "")) query)
                             (str/includes? (str/lower-case (or statement "")) query))
                     id)))
           set))))

(defn node-by-id
  [nodes node-id]
  (some #(when (= node-id (:id %)) %) nodes))

(defn source-label
  [snapshot source-id]
  (or (get-in snapshot [:sessions source-id])
      (get-in snapshot [:file-sources source-id])
      source-id))

(defn selected-node-model
  [snapshot node-id]
  (when-let [{:keys [provenance] :as node} (node-by-id (:propositions snapshot) node-id)]
    (assoc node
           :sources
           (->> provenance
                (map (fn [{:keys [chat-id message-id]}]
                       (cond-> {:id chat-id :label (source-label snapshot chat-id)}
                         (contains? (:sessions snapshot) chat-id)
                         (assoc :target (cond-> {:thread-id chat-id}
                                          (not (str/blank? message-id)) (assoc :row-id message-id))))))
                distinct
                vec))))
