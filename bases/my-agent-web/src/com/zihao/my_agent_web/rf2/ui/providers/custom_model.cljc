(ns com.zihao.my-agent-web.rf2.ui.providers.custom-model
  (:require [clojure.string :as str]
            [com.zihao.agent-model.interface.provider-presets :as provider-presets]
            [malli.core :as m]))

(def protocols
  [{:value "openai-chat-completions" :label "OpenAI Chat Completions"}
   {:value "openai-responses" :label "OpenAI Responses"}
   {:value "anthropic-messages" :label "Anthropic Messages"}])

(def effort-suggestions
  "Effort values offered while typing; the value is passed to the provider as is."
  ["minimal" "low" "medium" "high" "xhigh" "max"])

(defn- gpt-preset
  [model label]
  {:model model :label label
   :context-window 500000 :max-output-tokens 32768
   :effort-options ["low" "medium" "high" "xhigh"] :default-effort "xhigh"
   :supports-images true})

(defn- provider-suggestion [id]
  (let [model (:initial-model (provider-presets/by-id id))]
    (assoc (select-keys model [:context-window :max-output-tokens :effort-options
                               :default-effort :supports-images])
           :model (:remote-model model) :label (:name model))))

(def model-presets
  "Upstream model ids this product already knows the token budgets for, taken
   from the BAML backend that predated custom providers. The model editor
   offers them as suggestions and pre-fills a matching draft; every pre-filled
   value stays editable."
  [{:model "gpt-6.3-astra" :label "GPT-6.3 Astra"
    :context-window 500000 :max-output-tokens 128000
    :effort-options ["low" "medium" "high" "max"] :default-effort "medium"
    :supports-images true}
   (gpt-preset "gpt-6.1-sol" "GPT-6.1 Sol")
   (gpt-preset "gpt-6-astra" "GPT-6 Astra")
   (gpt-preset "gpt-6-sol" "GPT-6 Sol")
   (gpt-preset "gpt-6-luna" "GPT-6 Luna")
   (gpt-preset "gpt-5.6-sol" "GPT-5.6 Sol")
   (gpt-preset "gpt-5.6-terra" "GPT-5.6 Terra")
   (gpt-preset "gpt-5.6-luna" "GPT-5.6 Luna")
   (gpt-preset "gpt-5.5" "GPT-5.5")
   (provider-suggestion "kimi")
   (provider-suggestion "opencode-go")
   (provider-suggestion "minimax")
   {:model "MiniMax-M3" :label "MiniMax M3"
    :context-window 1000000 :max-output-tokens 16384
    :effort-options [] :default-effort nil
    :supports-images false}
   {:model "deepseek-flash" :label "DeepSeek Flash"
    :context-window 1000000 :max-output-tokens 20000
    :effort-options [] :default-effort nil
    :supports-images false}])

(def ^:private model-preset-labels (set (map :label model-presets)))

(defn model-preset
  "The preset for an upstream model id, if this product knows one."
  [model-id]
  (when-not (str/blank? (str model-id))
    (let [model-id (str/trim (str model-id))]
      (some #(when (= model-id (:model %)) %) model-presets))))

(def provider-draft-schema
  [:and
   [:map
    [:id {:optional true} [:maybe :string]]
    [:name [:string {:min 1}]]
    [:base-url [:string {:min 1}]]
    [:protocol (into [:enum] (map :value protocols))]
    [:api-key-present? :boolean]]
   [:or
    [:map [:id :string]]
    [:map [:api-key-present? [:= true]]]]])

(def model-draft-schema
  [:map
   [:provider-id [:string {:min 1}]]
   [:model [:string {:min 1}]]
   [:context-window pos-int?]
   [:max-output-tokens pos-int?]
   [:available-input-tokens [:int {:min 52769}]]])

(def empty-provider-draft
  {:id nil :name "" :base-url "" :protocol "openai-chat-completions"
   :api-key-present? false})

(defn provider-draft
  [provider]
  (if provider
    (merge empty-provider-draft
           (-> provider
               (select-keys [:id :name :base-url :protocol])
               (assoc :api-key-present? false)))
    empty-provider-draft))

(def empty-model-draft
  {:id nil :provider-id nil :label "" :model "" :reasoning-replay false
   :supports-images false :effort-options "" :default-effort ""
   :context-window "" :max-output-tokens ""})

(defn format-effort-options
  "Editor text for a stored effort option vector."
  [options]
  (str/join ", " (or options [])))

(defn parse-effort-options
  "Effort options as a blank-free, duplicate-free vector, from either the
   editor's comma/space separated text or a stored option vector."
  [value]
  (let [items (cond
                (nil? value) []
                (sequential? value) value
                :else (str/split (str value) #"[,\s]+"))]
    (->> items
         (map #(str/trim (str %)))
         (remove str/blank?)
         distinct
         vec)))

(defn effort-value
  "A concrete effort setting, or nil for the empty editor value."
  [value]
  (let [text (some-> value str str/trim)]
    (when-not (str/blank? text) text)))

(defn effort-valid?
  "The backend rejects a default effort that is not one of the model's options."
  [draft]
  (let [options (parse-effort-options (:effort-options draft))
        default (effort-value (:default-effort draft))]
    (or (nil? default) (some #{default} options))))

(defn model-draft
  [provider-id model]
  (if model
    (merge empty-model-draft
           (-> model
               (select-keys [:id :label :model :reasoning-replay :supports-images
                             :effort-options :default-effort :compaction-template-id
                             :context-window :max-output-tokens])
               (update :effort-options format-effort-options)
               (update :default-effort #(or (effort-value %) ""))
               (assoc :provider-id provider-id)))
    (assoc empty-model-draft :provider-id provider-id)))

(defn assoc-draft
  [draft field value]
  (assoc draft field value))

(defn- preset-label-replaceable?
  [draft]
  (or (str/blank? (:label draft))
      (contains? model-preset-labels (:label draft))))

(defn apply-model-preset
  "Fill a model draft from the preset matching its upstream model id. Budgets,
   effort options, and image support always follow the preset; the display name
   is only replaced when it is empty or still holds a preset label, so a
   hand-written name survives switching models."
  [draft]
  (if-let [{:keys [label context-window max-output-tokens effort-options
                   default-effort supports-images]} (model-preset (:model draft))]
    (cond-> (assoc draft
                   :context-window context-window
                   :max-output-tokens max-output-tokens
                   :effort-options (format-effort-options effort-options)
                   :default-effort (or default-effort "")
                   :supports-images (boolean supports-images))
      (preset-label-replaceable? draft) (assoc :label label))
    draft))

(defn- drop-stale-default-effort
  [draft]
  (let [options (parse-effort-options (:effort-options draft))
        default (effort-value (:default-effort draft))]
    (if (and default (not-any? #{default} options))
      (assoc draft :default-effort "")
      draft)))

(defn update-draft
  "Update one editable model draft field. Changing the upstream model id also
   applies its preset so the budgets arrive pre-filled but stay editable;
   editing the effort options drops a default that is no longer offered."
  [draft field value]
  (let [draft (cond-> (assoc-draft draft field value)
                (= :model field) apply-model-preset)]
    (cond-> draft
      (= :effort-options field) drop-stale-default-effort)))

(defn normalize-base-url
  [base-url]
  (some-> base-url str/trim (str/replace #"/+$" "")))

(defn provider-payload
  [{:keys [id name base-url protocol]}]
  (cond-> {:name (str/trim name)
           :base-url (normalize-base-url base-url)
           :protocol protocol}
    id (assoc :id id)))

(defn- positive-integer [value]
  (let [text (str value)]
    (when (re-matches #"[1-9][0-9]*" text)
      #?(:clj (try (Long/parseLong text) (catch Exception _ nil))
         :cljs (let [n (js/Number text)] (when (js/Number.isSafeInteger n) n))))))

(defn model-payload
  [{:keys [id provider-id label model reasoning-replay context-window max-output-tokens]}]
  (cond-> {:provider-id provider-id
           :label (str/trim label)
           :model (str/trim model)
           :reasoning-replay (boolean reasoning-replay)
           :context-window (positive-integer context-window)
           :max-output-tokens (positive-integer max-output-tokens)}
    id (assoc :id id)))

(defn- provider-validation-value
  [{:keys [id name base-url protocol api-key-present?]}]
  {:id id
   :name (some-> name str/trim)
   :base-url (normalize-base-url base-url)
   :protocol protocol
   :api-key-present? (boolean api-key-present?)})

(defn provider-valid?
  [draft]
  (m/validate provider-draft-schema (provider-validation-value draft)))

(defn- model-validation-value
  [{:keys [provider-id model context-window max-output-tokens]}]
  (let [window (positive-integer context-window)
        output (positive-integer max-output-tokens)]
    {:provider-id (some-> provider-id str/trim)
     :model (some-> model str/trim)
     :context-window window
     :max-output-tokens output
     :available-input-tokens (when (and window output)
                               (- window output 16384))}))

(defn model-valid?
  [draft]
  (and (effort-valid? draft)
       (m/validate model-draft-schema (model-validation-value draft))))

(defn missionary-model-valid?
  "Missionary reserves 5% of context, bounded to 64..4096 tokens."
  [draft]
  (let [{:keys [provider-id model context-window max-output-tokens]}
        (model-payload draft)]
    (and (effort-valid? draft)
         (not (str/blank? provider-id))
         (not (str/blank? model))
         context-window max-output-tokens
         (< (+ max-output-tokens (max 64 (min 4096 (quot context-window 20))))
            context-window))))

(defn missionary-model-payload
  "Translate the current model form into the Missionary model request body.
   Accepts the editor draft (comma separated effort text) and a stored model
   projection (already a vector)."
  [{:keys [id provider-id label model context-window max-output-tokens
           reasoning-replay supports-images effort-options default-effort compaction-template-id]}]
  (let [model (some-> model str str/trim)
        label (some-> label str/trim)]
    (cond-> {:name (if (str/blank? label) model label)
             :provider-id (some-> provider-id str/trim)
             :remote-model model
             :context-window (positive-integer context-window)
             :max-output-tokens (positive-integer max-output-tokens)
             :reasoning-replay (boolean reasoning-replay)
             :supports-images (boolean supports-images)
             :effort-options (parse-effort-options effort-options)
             :default-effort (effort-value default-effort)}
      compaction-template-id (assoc :compaction-template-id compaction-template-id)
      id (assoc :id id))))

(defn chat-completions?
  [provider]
  (= "openai-chat-completions" (:protocol provider)))

(defn provider-by-id
  [model-status provider-id]
  (some #(when (= provider-id (:id %)) %)
        (:custom-providers model-status)))

(defn update-provider
  [model-status provider]
  (let [providers (vec (:custom-providers model-status))
        index (first (keep-indexed #(when (= (:id provider) (:id %2)) %1) providers))]
    (assoc model-status :custom-providers
           (if index
             (assoc providers index provider)
             (conj providers provider)))))

(defn remove-provider
  [model-status provider-id]
  (update model-status :custom-providers
          (fn [providers] (vec (remove #(= provider-id (:id %)) providers)))))
