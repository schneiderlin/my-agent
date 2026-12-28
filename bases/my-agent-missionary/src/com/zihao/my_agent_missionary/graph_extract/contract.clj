(ns com.zihao.my-agent-missionary.graph-extract.contract
  "The shapes and the model reading the extraction cells share.

   Two kinds of shape meet in this graph and they are owned differently:

   - the three wire entities (`source`, `coverage`, `extraction`) are the
     contract the browser also speaks, so they live in
     `com.zihao.agent-graph.interface` and are never redefined here;
   - everything below is *cell-local*: a coverage slot, an extraction finding, a
     verdict map, merge stats. No wire value carries them, so they belong to the
     graph and would be a second contract anywhere else.

   The model reads are here for the same reason. Two cells parse a model's
   structured submission, and a model that wraps its JSON in prose or in a
   fenced block must be read the same way in both. A submission is JSON or EDN,
   optionally inside one fenced block, and nothing more lenient: guessing which
   braces were meant would turn an unreadable answer into a plausible one."
  (:require [clojure.data.json :as json]
            [clojure.edn :as edn]
            [clojure.string :as str]
            [malli.core :as m]
            [malli.error :as me]))

;; ── cell-local shapes ───────────────────────────────────────────────────────

(def slot-schema
  "One extractable message: the contract has no name for this because no wire
   value carries a slot — a batch stays inside the graph."
  [:map
   [:message-id :string]
   [:lines [:vector :string]]
   [:fp :string]
   [:tokens :int]])

(def proposition-schema
  "One proposition the Extractor proposed. `:message-id` is the source message
   it was read from, which is provenance for the merge, not identity."
  [:map
   [:id :string]
   [:name :string]
   [:statement :string]
   [:aliases {:optional true} [:vector :string]]
   [:message-id {:optional true} [:maybe :string]]])

(def chain-schema
  "Endpoints name either new propositions or ideas in this source's digest."
  [:map
   [:premises [:vector {:min 1} :string]]
   [:conclusion :string]])

(def findings-schema
  "What one Extractor turn must answer, and what the merge consumes."
  [:map
   [:propositions [:vector proposition-schema]]
   [:chains [:vector chain-schema]]])

(def verdicts-schema
  "The Auditor's answer: proposed proposition id -> stored node id it matched."
  [:map-of :string :string])

(def merge-stats-schema
  "What one merge wrote. `:dropped-chains` counts the derivations the
   simplification removed, and is absent when nothing was dropped."
  [:map
   [:nodes :int]
   [:chains :int]
   [:dropped-chains {:optional true} [:maybe :int]]])

(defn refusal
  "The handler answer for a failure a cell decided on.

   A refusal is data, never an exception: the graph dispatches on `:refusal`
   being present, and the seam that ran the graph decides what a code becomes."
  [code message]
  {:refusal {:code code :message message}})

;; ── reading a model's submission ────────────────────────────────────────────

(def ^:private fence
  #"(?s)```(?:json|edn|clojure)?\s*(.*?)```")

(defn value
  "Reads one model submission's text as a value, or nil when it is not one.

   A fenced block wins when present — a model that explains itself before
   answering still answers — and the body is tried as JSON first, then as EDN.
   EDN is only tried for a body that starts with `{`, because a bare word is a
   symbol to the EDN reader and a sentence would otherwise read as one. Neither
   is guessed at: an unreadable answer is nil, and the cell that asked names what
   was wrong. JSON keys stay as the model wrote them; the reader for each shape
   decides which of them are field names and which are data."
  [text]
  (when (string? text)
    (let [text (str/trim text)
          body (or (second (re-find fence text)) text)]
      (or (try (json/read-str body) (catch Exception _ nil))
          (when (str/starts-with? body "{")
            (try (edn/read-string body) (catch Exception _ nil)))))))

(defn keywordize
  "One submission's map keys as kebab-cased keywords, recursively.

   The findings shapes are all field names, so `message_id`, `message-id` and
   `:message-id` must read alike whether the model answered JSON or EDN. A map
   keyed by ids is *not* passed through this: see `read-verdicts`."
  [submission]
  (cond
    (map? submission) (into {}
                            (map (fn [[k v]] [(keyword (str/replace (name k) "_" "-"))
                                              (keywordize v)]))
                            submission)
    (sequential? submission) (mapv keywordize submission)
    :else submission))

(defn- field
  "Read `k` from a submission whose map keys may be keywords or the strings JSON
   produces."
  [submission k]
  (or (get submission k) (get submission (name k))))

(defn- blank?
  [text]
  (or (not (string? text)) (str/blank? text)))

(defn- shape-error
  "The first thing wrong with `value` against `malli-schema`, in the schema's own
   words. Nil when it conforms."
  [malli-schema submission]
  (when-let [explanation (m/explain malli-schema submission)]
    (pr-str (first (me/humanize explanation)))))

(defn- findings-error
  "Only the current passages and same-source digest are valid references."
  [{:keys [propositions chains]} existing message-ids]
  (let [ids (mapv :id propositions)
        proposed (set ids)
        available (into existing ids)]
    (cond
      (some existing ids)
      "a new proposition reused an existing id"

      (not= (count ids) (count proposed))
      (str "duplicate proposition ids: "
           (pr-str (->> ids frequencies (keep #(when (< 1 (val %)) (key %))) vec)))

      :else
      (or (some (fn [{:keys [id name statement message-id]}]
                  (cond
                    (blank? id) "a proposition has no id"
                    (blank? name) (str "proposition " id " has no name")
                    (blank? statement) (str "proposition " id " has no statement")
                    (not (contains? message-ids message-id)) (str "proposition " id " needs a message_id from this batch")))
                propositions)
          (some (fn [{:keys [premises conclusion]}]
                  (when-let [unknown (seq (remove available (conj premises conclusion)))]
                    (str "chain into " (pr-str conclusion) " names "
                         (pr-str (vec unknown)) ", absent from both the submission and the source digest")))
                chains)))))

(defn read-findings
  "Reads one Extractor submission.

   Parameters:
   - `text` — the model's answer.

   Returns: `{:findings value}` when it conforms to `findings-schema` and passes
   the referential checks, otherwise `{:error message}` naming what was wrong."
  [text existing message-ids]
  (let [read (value text)]
    (cond
      (nil? read)
      {:error "the answer was not readable as JSON or EDN"}

      (not (map? read))
      {:error (str "the answer was " (pr-str (type read)) ", not a findings map")}

      :else
      (let [findings (keywordize read)]
        (if-let [wrong (or (shape-error findings-schema findings)
                           (findings-error findings existing message-ids))]
          {:error wrong}
          {:findings findings})))))

(defn read-verdicts
  "Reads one Auditor submission: `{\"verdicts\": {\"p1\": \"n_stored\", …}}`.

   Parameters:
   - `text` — the model's answer.
   - `proposed-ids` — ids the Auditor was asked about, as a set.

   Returns: `{:verdicts value}` when every key is a proposition that was asked
   about and every value a non-blank id, otherwise `{:error message}`. A partly
   answered audit is accepted: a proposition with no verdict is one the merge
   creates."
  [text proposed-ids]
  (let [read (value text)
        verdicts (when (map? read) (field read :verdicts))
        ;; The verdict map is keyed by proposed proposition ids — data, not field
        ;; names — so its keys are read as the strings they are, never keywordized.
        verdicts (when (map? verdicts)
                   (into {} (map (fn [[k v]] [(if (keyword? k) (name k) (str k)) v]))
                         verdicts))]
    (cond
      (nil? read)
      {:error "the answer was not readable as JSON or EDN"}

      (not (map? read))
      {:error (str "the answer was " (pr-str (type read)) ", not a verdicts map")}

      (not (map? verdicts))
      {:error "the answer carried no :verdicts map"}

      (seq (remove proposed-ids (keys verdicts)))
      {:error (str "the answer judged " (pr-str (vec (remove proposed-ids (keys verdicts))))
                   ", which it was not asked about")}

      (some (fn [[_ stored]] (blank? stored)) verdicts)
      {:error "a verdict named no stored node id"}

      :else
      (if-let [wrong (shape-error verdicts-schema verdicts)]
        {:error wrong}
        {:verdicts verdicts}))))
