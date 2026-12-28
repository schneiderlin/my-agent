(ns code-intelligence.review.wiring
  (:require [code-intelligence.review.rf2 :as rf2]
            [datahike.api :as d]))

(def ^:private deferred
  '#{.then .catch .finally .addEventListener .addListener .on .requestAnimationFrame
     js/setTimeout js/setInterval js/queueMicrotask js/requestAnimationFrame js/requestIdleCallback})

(defn- head-id [v] (when (vector? v) (first v)))

(defn- events [args]
  (for [arg args :when (vector? arg)
        event (if (vector? (first arg)) arg [arg])]
    (head-id event)))

(defn facts
  "Keep only ID expressions and their sites, not the workspace's syntax trees."
  [path forms qualify {:keys [mock-scope helpers]}]
  (let [rows (volatile! [])
        value #(if (map? %) (update-vals % qualify) (qualify %))]
    (letfn [(visit [node delayed? mocked? site]
              (when (coll? node)
                (let [head (first node)
                      call (when (and (seq? node) (symbol? head)) (qualify head))
                      arg (second node)
                      site (if (:row (meta node)) (meta node) site)
                      emit (fn [role kind expr]
                             ;; Assertions in view tests document real vector IDs, but
                             ;; mocked dispatch and subscribe need no live registry.
                             (when (and (or (not mocked?) (= role :head))
                                        (or (= role :frame) (some? expr)))
                               (vswap! rows conj {:path path :line (:row site) :column (:col site)
                                                  :role role :kind kind :expr expr})))
                      ref! #(emit :use :event (qualify %))
                      reg (if (= call 're-frame.events/reg-event) :event (rf2/registrations call))]
                  (when-not (and (seq? node) (#{'comment 'quote 'ns} head))
                    (cond
                      (and (seq? node) (#{'def 'defonce} head) (symbol? arg))
                      (emit :definition (qualify arg) (value (last node)))

                      (#{:event :sub :fx} reg)
                      (do (emit :register reg (qualify arg))
                          (when (= reg :sub)
                            (doseq [[k inputs] (partition 2 1 node) :when (and (= k :<-) (vector? inputs))
                                    input inputs]
                              (emit :use :sub (qualify (if (vector? input) (first input) input))))))

                      (get helpers call) (emit :helper call (value arg))
                      (= :subscribe (rf2/operations call)) (emit :use :sub (qualify (head-id arg)))
                      (= :dispatch (rf2/operations call))
                      (do (ref! (head-id arg))
                          (when (and delayed? (not-any? #(and (map? %) (contains? % :frame)) (drop 2 node)))
                            (emit :frame :event (qualify (head-id arg)))))
                      (= call 're-frame.core/dispatch-n) (run! ref! (events (rest node)))
                      (vector? node)
                      (case head
                        :dispatch (ref! (head-id arg))
                        :dispatch-n (run! ref! (events (rest node)))
                        :dispatch-later (when (vector? arg)
                                          (doseq [entry arg :when (vector? entry)] (ref! (first entry))))
                        (emit :head :any (qualify head))))
                    (doseq [child node :when (coll? child)]
                      (visit child (cond
                                     (= call 're-frame.core/with-frame) false
                                     (and (deferred head) (seq? child) (#{'fn 'fn*} (first child))) true
                                     :else delayed?)
                             (or mocked? (and call (= call mock-scope))) site))))))]
      (doseq [form forms] (visit form false false {:row 1 :col 1}))
      @rows)))

(defn- resolve-value [defs expr]
  (loop [x expr seen #{}]
    (if (symbol? x)
      (when-not (seen x) (recur (defs x) (conj seen x)))
      x)))

(defn- expand [defs helpers {:keys [role kind expr] :as row}]
  (let [v (resolve-value defs expr)]
    (case role
      :definition nil
      :helper (when (map? v)
                (for [[action type k] (helpers kind)
                      :let [id (resolve-value defs (get v k))] :when (keyword? id)]
                  (assoc row :role action :kind type :id id)))
      (when (or (= role :frame) (keyword? v)) [(assoc row :id v)]))))

(def ^:private builtins
  #{[:sub :rf/resource] [:event :rf/set-db] [:event :rf.route/navigate]
    [:event :rf.resource/ensure] [:event :rf.resource/refetch]
    [:event :rf.resource/release-owner] [:event :rf.resource/remove]})

(defn link
  "Join the full index before restricting diagnostic sites to the requested files."
  [rows selected {:keys [helpers frame-exceptions dynamic-uses]}]
  (let [defs (into {} (for [{:keys [role kind expr]} rows :when (= role :definition)] [kind expr]))
        groups (group-by :role (mapcat #(expand defs helpers %) rows))
        key-of (juxt :kind :id)
        registered (into builtins (map key-of) (:register groups))
        used (into (set dynamic-uses) (map key-of) (:use groups))
        heads (into #{} (map :id) (:head groups))]
    (distinct
     (for [{:keys [role kind id path] :as row} (concat (:frame groups) (:use groups) (:register groups))
           :when (selected path)
           :let [rule (case role
                        :frame (when-not (contains? frame-exceptions path) :rf2/dispatch-outside-frame)
                        :use (when-not (registered [kind id])
                               (if (= kind :sub) :rf2/unregistered-sub :rf2/unregistered-event))
                        :register (when-not (or (used [kind id]) (heads id))
                                    ({:event :rf2/event-never-dispatched :sub :rf2/sub-never-referenced
                                      :fx :rf2/fx-never-emitted} kind)))]
           :when rule]
       (assoc (select-keys row [:path :line :column]) :wiring/rule rule
              :level (if (= role :register) :warning :error)
              :owner (if id (str id) "dynamic dispatch")
              :evidence (case role :frame "Capture dispatch before entering the deferred callback."
                              :use (str "No reg-" (name kind) " found.")
                              :register "No static use found."))))))

(defn findings [db]
  (for [hit (d/q '[:find [(pull ?e [*]) ...] :where [?e :wiring/rule]] db)]
    (assoc (dissoc hit :db/id :wiring/rule) :rule (:wiring/rule hit))))
