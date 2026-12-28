(ns com.zihao.agent-graph.coverage
  "Track the visible content revision of each assistant message."
  (:require [clojure.data.json :as json]
            [clojure.string :as str])
  (:import [java.security MessageDigest]))

(def default-budget
  "Premise tokens one extraction batch may carry."
  4096)

(defn- sha256-hex
  [^String text]
  (let [digest (.digest (MessageDigest/getInstance "SHA-256") (.getBytes text "UTF-8"))]
    (apply str (map #(format "%02x" %) digest))))

(defn- block-text
  "The prose a content block carries. A reasoning summary is not prose."
  [block]
  (cond
    (string? block) block
    (map? block) (let [text (if (contains? block :text) (:text block) (get block "text"))]
                   (when (string? text) text))
    :else nil))

(defn prose
  "Visible prose of one assistant message, in block order. A `<think>` preamble
   is dropped: it is not something the learner was taught."
  [content]
  (into []
        (keep (fn [block]
                (when-let [text (block-text block)]
                  (let [closing (str/index-of text "</think>")
                        text (if (and (str/starts-with? text "<think>") closing)
                               (str/triml (subs text (+ closing (count "</think>"))))
                               text)]
                    (when-not (str/blank? text) text)))))
        content))

(defn legacy-fingerprint [{:keys [lines]}]
  ;; Read-only fallback for account files and previously migrated Datalevin rows.
  (sha256-hex (json/write-str ["assistant" lines])))

(defn slot [message-id prose-blocks]
  (let [blocks (into [] (comp (map str/trim) (remove str/blank?)) prose-blocks)]
    (when (seq blocks)
      (let [lines (mapv #(str "TEACHER [" message-id "] " %) blocks)]
        {:message-id message-id :lines lines
         :fp (str "msg:" (sha256-hex (json/write-str [message-id blocks])))
         :tokens (quot (+ 3 (count (str/join "\n" lines))) 4)}))))

(defn message-slot
  "One message's slot from its content blocks."
  [message-id content]
  (slot message-id (prose content)))

(defn tokens
  [slots]
  (reduce + 0 (map :tokens slots)))

(defn batch
  "Pack whole messages into runs, allowing one oversized message to run alone."
  ([slots] (batch slots default-budget))
  ([slots budget]
   (first
    (reduce (fn [[runs free] {:keys [tokens] :as item}]
              (if (or (empty? runs) (> tokens free))
                [(conj runs [item]) (- budget tokens)]
                [(update runs (dec (count runs)) conj item) (- free tokens)]))
            [[] 0] slots))))

(defn coverage
  "Coverage of `slots` against the entries already stored for one source:
   `{:slots :uncovered :covered-count :covered-tokens :uncovered-count
   :uncovered-tokens}`."
  [slots entries]
  (let [fps (into #{} (keep :fp) entries)
        legacy? (some #(not (str/starts-with? % "msg:")) fps)
        processed? (fn [slot] (boolean (or (fps (:fp slot)) (and legacy? (fps (legacy-fingerprint slot))))))
        {covered true uncovered false} (group-by processed? slots)]
    {:slots (vec slots)
     :uncovered (vec uncovered)
     :covered-count (count covered)
     :covered-tokens (tokens covered)
     :uncovered-count (count uncovered)
     :uncovered-tokens (tokens uncovered)}))

(defn entries
  "The coverage lines that record `slots` as folded for `source-id`."
  [source-id slots folded-at]
  (mapv (fn [slot]
          {:chat-id source-id :fp (:fp slot) :tokens (:tokens slot)
           :folded-at folded-at})
        slots))
