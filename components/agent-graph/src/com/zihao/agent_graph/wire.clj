(ns com.zihao.agent-graph.wire
  "Codec for existing My Agent account files. Convert known field names only;
   source ids are opaque strings."
  (:require [clojure.data.json :as json]
            [clojure.string :as str]))

(def ^:private field-wire
  "Every account v1 field name. Anything absent is data, not a field."
  {:id "id"
   :name "name"
   :statement "statement"
   :aliases "aliases"
   :created-at "createdAt"
   :provenance "provenance"
   :chat-id "chatId"
   :message-id "messageId"
   :premises "premises"
   :conclusion "conclusion"
   :fp "fp"
   :tokens "tokens"
   :folded-at "foldedAt"
   :version "version"
   :file-path "filePath"
   :imported-at "importedAt"
   :content-fp "contentFp"
   :extractions "extractions"
   :started-at "startedAt"
   :at "at"
   :duration-ms "durationMs"
   :stats "stats"
   :dropped-chains "droppedChains"
   :stages "stages"
   :extractor "extractor"
   :auditor "auditor"
   :steps "steps"
   :model "model"
   :input-tokens "inputTokens"
   :output-tokens "outputTokens"
   :cache-read-tokens "cacheReadTokens"
   :cache-write-tokens "cacheWriteTokens"
   :reasoning-tokens "reasoningTokens"
   :nodes "nodes"
   :chains "chains"
   :updated-at "updatedAt"})

(def ^:private wire-field
  (into {} (map (fn [[field name]] [name field])) field-wire))

(defn- decode-key [key]
  (get wire-field key key))

(defn- encode-key [key]
  (cond
    (keyword? key)
    (or (get field-wire key)
        (throw (ex-info "Not an account v1 field" {:code :unknown_graph_field
                                                       :field key})))
    (string? key) key
    :else (throw (ex-info "Not an account v1 field" {:code :unknown_graph_field
                                                         :field key}))))

(defn- rekey
  "Rewrite every map key with `f`, walking nested maps and vectors. Values are
   untouched: a key name is decoded, a string value never is."
  [f value]
  (cond
    (map? value) (into {} (map (fn [[key nested]] [(f key) (rekey f nested)])) value)
    (vector? value) (mapv #(rekey f %) value)
    :else value))

(defn decode-value
  "One JSON value (object, array, or scalar) as EDN with v1 fields as keywords."
  [text]
  (rekey decode-key (json/read-str text :key-fn identity)))

(defn encode-value
  "One EDN value as JSON with v1 field names. Unknown string keys are written
   verbatim; an unknown keyword key is refused."
  [value]
  (json/write-str (rekey encode-key value)))

(defn decode-document
  "A source index or version stamp."
  [text]
  (decode-value text))

(defn encode-document
  [value]
  (encode-value value))

(defn decode-line
  "One JSONL line."
  [line]
  (decode-value line))

(defn encode-line
  "One JSONL line, without the newline."
  [line]
  (encode-value line))

(defn decode-lines
  "A whole JSONL file as a vector, in assertion order. Blank lines carry no
   assertion and are skipped."
  [text]
  (if (str/blank? text)
    []
    (into [] (comp (remove str/blank?) (map decode-line)) (str/split-lines text))))

(defn encode-lines
  "A whole JSONL file's text, one object per line and a trailing newline."
  [lines]
  (str (str/join "\n" (map encode-line lines)) "\n"))

(defn format-version
  "The declared graph-family version of `format.json`'s text.

   A missing (`nil`/blank) or unreadable stamp means v1:
   a corrupt stamp must never block a folder that is otherwise v1. Only a stamp
   that parses to a version above 1 is a newer format."
  [text]
  (if (str/blank? text)
    1
    (try
      (let [version (:version (decode-document text))]
        (if (integer? version) version 1))
      (catch Exception _ 1))))

(defn assert-format!
  "Return the format version, refusing a folder written by a newer format."
  [text]
  (let [version (format-version text)]
    (when (< 1 version)
      (throw (ex-info "Graph data was written by a newer format"
                      {:code :graph_format_newer :version version})))
    version))
