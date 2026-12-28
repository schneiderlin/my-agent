(ns com.zihao.my-agent-missionary.thread-runtime
  "Declarative registry of Thread execution runtimes and pure runtime helpers.

   Separates what a Thread does (Agent Definition: instructions, tools,
   workflow) from how it executes (Runtime: built-in Server loop vs an external
   engine such as DSH, and future engines such as agy)."
  (:require [clojure.string :as str]))

(def ^:private runtime-order
  [:builtin :dsh :agy])

(def capabilities
  {:builtin {:id "builtin"
             :owns-model? false
             :supports-bot? true
             :supports-sandbox? true
             :supports-triggers? true
             :supports-auto-title? true
             :supports-workflows? true
             :presets? false}
   :dsh {:id "dsh"
         :owns-model? true
         :supports-bot? false
         :supports-sandbox? false
         :supports-triggers? false
         :supports-auto-title? false
         :supports-workflows? false
         :allowed-agents #{"normal"}
         :presets? true
         :preset-selection? true}
   :agy {:id "agy"
         :owns-model? true
         :supports-bot? false
         :supports-sandbox? false
         :supports-triggers? false
         :supports-auto-title? false
         :supports-workflows? false
         :allowed-agents #{"normal"}
         :presets? true
         :preset-selection? false
         :supports-images? true
         :mcp-tools? true}})

(defn parse-kind
  "Normalize a wire or config runtime value into a known runtime keyword.
   Nil defaults to `:builtin`. Unknown or non-string/keyword values return nil."
  [value]
  (cond
    (nil? value) :builtin
    (keyword? value) (when (contains? capabilities value) value)
    (string? value) (let [k (keyword (str/trim value))]
                      (when (contains? capabilities k) k))
    :else nil))

(defn parse-enabled-property
  "Parse a comma-separated JVM property value (e.g. \"dsh\") into a set of
   known external runtime keywords."
  [value]
  (when (and (string? value) (not (str/blank? value)))
    (not-empty
     (into #{}
           (keep (fn [part]
                   (let [k (parse-kind part)]
                     (when (and k (not= :builtin k)) k))))
           (str/split value #",")))))

(defn enabled-kinds
  "Return the set of enabled runtime keywords for a host. `:builtin` is always
   enabled; external runtimes come from host config."
  [external-runtimes]
  (into #{:builtin}
        (keep (fn [entry]
                (let [k (parse-kind entry)]
                  (when (and k (not= :builtin k)) k))))
        external-runtimes))

(defn enabled-ids
  "Ordered wire IDs of enabled runtimes for `GET /api/runtime`."
  [external-runtimes]
  (let [enabled (enabled-kinds external-runtimes)]
    (into []
          (keep (fn [k]
                  (when (contains? enabled k)
                    (get-in capabilities [k :id]))))
          runtime-order)))

(defn runtime-of
  "Return the Thread's runtime descriptor from its frozen config.
   Historical Threads without `:runtime` default to `{:kind :builtin}`."
  [config]
  (or (:runtime config) {:kind :builtin}))

(defn- kind-of [x]
  (cond
    (keyword? x) (or (parse-kind x) :builtin)
    (and (map? x) (contains? x :kind)) (or (parse-kind (:kind x)) :builtin)
    (map? x) (or (parse-kind (:kind (runtime-of x))) :builtin)
    :else :builtin))

(defn runtime-kind
  "Return the keyword runtime kind for a Thread config or runtime map."
  [config-or-runtime]
  (kind-of config-or-runtime))

(defn capability
  "Return the capability map for a runtime keyword, runtime map, or Thread config."
  [config-or-kind]
  (get capabilities (kind-of config-or-kind)))

(defn external?
  "True when the runtime keyword, runtime map, or Thread config executes outside
   the built-in Server loop."
  [config-or-kind]
  (not= :builtin (kind-of config-or-kind)))

(defn owns-model?
  "True when the runtime owns its own model selection instead of using the
   account's model catalogue."
  [config-or-kind]
  (boolean (:owns-model? (capability config-or-kind))))

(defn supports?
  "True when the runtime keyword or Thread config declares `cap-key` truthy."
  [config-or-kind cap-key]
  (boolean (get (capability config-or-kind) cap-key)))

(defn dsh-preset-id
  "Return the frozen DSH preset id when the Thread runs on `:dsh`."
  [config]
  (let [rt (runtime-of config)]
    (when (= :dsh (parse-kind (:kind rt)))
      (not-empty (:preset-id rt)))))

(defn agy-model
  "Return the frozen Antigravity model id when the Thread runs on `:agy`."
  [config]
  (let [rt (runtime-of config)]
    (when (= :agy (parse-kind (:kind rt)))
      (not-empty (:model rt)))))

(defn agy-thought-level
  "Return the frozen Antigravity thought level when the Thread runs on `:agy`."
  [config]
  (let [rt (runtime-of config)]
    (when (= :agy (parse-kind (:kind rt)))
      (not-empty (:thought-level rt)))))

(defn freeze
  "Build the frozen `:runtime` map persisted under `config`."
  ([kind preset-id] (freeze kind preset-id nil nil))
  ([kind preset-id model thought-level]
   (cond-> {:kind kind}
     (and (= :dsh kind) (string? preset-id) (not (str/blank? preset-id)))
     (assoc :preset-id preset-id)
     (and (= :agy kind) (string? model) (not (str/blank? model)))
     (assoc :model (str/trim model))
     (and (= :agy kind) (string? thought-level) (not (str/blank? thought-level)))
     (assoc :thought-level (str/trim thought-level)))))

(defn validate-selection
  "Validate a Thread creation runtime/agent/environment/preset combination.
   Returns nil when valid, or a refusal map `{:code :status :message}`."
  [{:keys [enabled-runtimes runtime agent-id environment bot-id preset-id]}]
  (let [kind (parse-kind runtime)
        enabled (enabled-kinds enabled-runtimes)]
    (cond
      (or (nil? kind) (not (contains? enabled kind)))
      {:code :unsupported_execution
       :status 422
       :message "This runtime is not available on this server."}

      :else
      (let [cap (capability kind)]
        (cond
          (and bot-id (not (:supports-bot? cap)))
          {:code :unsupported_execution
           :status 422
           :message "This runtime does not support Bots."}

          (and environment (not= "native" environment) (external? kind))
          {:code :unsupported_execution
           :status 422
           :message "This runtime requires a Native Runner."}

          (and (:allowed-agents cap) (some? agent-id)
               (not (contains? (:allowed-agents cap) agent-id)))
          {:code :unsupported_execution
           :status 422
           :message "This runtime only supports the Normal agent."}

          (and preset-id (not (:preset-selection? cap)))
          {:code :invalid_session
           :status 400
           :message "Only a runtime that supports presets takes a preset."}

          :else nil)))))
