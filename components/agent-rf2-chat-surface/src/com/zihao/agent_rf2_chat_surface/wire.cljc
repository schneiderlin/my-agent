(ns com.zihao.agent-rf2-chat-surface.wire
  "JSON wire contract for the Agent HTTP API.

  One convention in both directions: parsed data is kebab-case keywords, the
  wire is snake_case strings. Decoding converts mechanically because that is
  the whole rule for ordinary keys - a new wire key automatically lands on the
  exact keyword handlers read, so an unmapped key cannot silently parse to a
  snake_case keyword nobody looks up. Only semantic predicate renames (`?`
  suffixes) keep an explicit entry. `encode-key` is the inverse, so a request
  call site always speaks the same kebab-case keywords its handlers read.

  Two shapes are opaque and must never be key-converted: values under
  `dynamic-key-maps`, whose keys are user data (thread IDs, source IDs), and
  string keys, which are already wire keys. Markdown never crosses this
  boundary: the browser owns that projection."
  (:require
   [clojure.string :as str]))

(def ^:private key-decode-overrides
  "Wire keys whose parsed keyword is NOT the mechanical kebab-case form -
  semantic renames only (predicate `?` suffixes). Ordinary snake_case keys must
  never be added here; the mechanical conversion owns them."
  {"is_default" :default?
   "execution_available" :execution-available?
   "streaming" :streaming?})

(def ^:private key-encode-overrides
  "Inverse of `key-decode-overrides`: the predicates a mechanical kebab-case
  conversion cannot rebuild, because the `?` form drops information."
  (into {} (map (fn [[wire-key parsed-key]] [parsed-key wire-key])) key-decode-overrides))

(def ^:private dynamic-key-maps
  "Maps whose keys are user data rather than wire keys. Decoding and encoding
  both leave their children untouched."
  #{"conversation_items_by_thread_id"
    "sessions"
    "file_sources"
    "node_sessions"})

(defn- wire-key->keyword
  "One wire key to its parsed keyword."
  [k]
  (if (string? k)
    (or (get key-decode-overrides k)
        (keyword (str/replace k "_" "-")))
    (keyword k)))

(defn- wire-key
  "The wire (snake_case, string) form of one parsed key. Keywords that already
  carry underscores pass through unchanged, so a mixed call site keeps working
  while it is migrated."
  [k]
  (cond
    (string? k) k
    (keyword? k) (or (get key-encode-overrides k)
                     (-> (name k)
                         (str/replace #"\?$" "")
                         (str/replace "-" "_")))
    :else k))

(declare decode-value)

(defn- conversation-item?
  "Whether a wire map is a conversation item, which carries enum fields the
  surface reads as keywords."
  [value]
  (and (or (contains? value "step_id")
           (contains? value "step-id"))
       (contains? value "type")))

(defn- decode-conversation-item
  "Conversation items carry enum fields the surface reads as keywords, plus a
  `:ui-diff :available?` predicate."
  [item]
  (cond-> item
    (string? (:type item))
    (update :type keyword)

    (string? (:phase item))
    (update :phase keyword)

    (map? (:ui-diff item))
    (update :ui-diff
            (fn [diff]
              (cond-> diff
                (contains? diff :available)
                (-> (assoc :available? (:available diff))
                    (dissoc :available)))))))

(defn- decode-map
  [value preserve-map-keys?]
  (let [normalized
        (into {}
              (map (fn [[k v]]
                     [(if preserve-map-keys?
                        k
                        (wire-key->keyword k))
                      (decode-value v (contains? dynamic-key-maps k))]))
              value)]
    (cond-> normalized
      (conversation-item? value)
      decode-conversation-item)))

(defn decode-value
  "Normalize a JSON-like value into the keyword data this surface reads.

  `preserve-map-keys?` keeps a map's own keys verbatim; it is set for maps whose
  keys are user data. Callers outside this namespace only need `read-json`."
  ([value]
   (decode-value value false))
  ([value preserve-map-keys?]
   (cond
     (map? value) (decode-map value preserve-map-keys?)
     (vector? value) (mapv decode-value value)
     :else value)))

(defn encode-key
  "The wire key for one parsed map key."
  [k]
  (wire-key k))

(declare encode-value)

(defn- encode-map
  [value preserve-map-keys?]
  (into {}
        (map (fn [[k v]]
               (let [key (if preserve-map-keys? k (wire-key k))]
                 [key (encode-value v (contains? dynamic-key-maps key))])))
        value))

(defn encode-value
  "Encode parsed kebab-case data into its wire shape for one request body.

  Keys become snake_case strings; values are untouched. Keys under
  `dynamic-key-maps` and string keys are preserved, so id-keyed maps survive
  the round trip."
  ([value]
   (encode-value value false))
  ([value preserve-map-keys?]
   (cond
     (map? value) (encode-map value preserve-map-keys?)
     (vector? value) (mapv encode-value value)
     :else value)))

#?(:cljs
   (defn read-json
     "Parse one JSON string into the keyword data this surface reads."
     [body]
     (decode-value (js->clj (.parse js/JSON body)))))
