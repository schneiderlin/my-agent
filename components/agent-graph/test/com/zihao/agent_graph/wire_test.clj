(ns com.zihao.agent-graph.wire-test
  "Check that graph documents keep field spelling, data keys and assertion order."
  (:require [clojure.data.json :as json]
            [clojure.java.io :as io]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [com.zihao.agent-graph.wire :as wire]))

(defn- fixture [name]
  (slurp (io/resource (str "synthetic-graph-v1/" name)) :encoding "UTF-8"))

(def ^:private jsonl-files
  ["nodes.jsonl" "chains.jsonl" "coverage.jsonl" "sessions.jsonl"])

(def ^:private document-files
  ["sources.json"])

(deftest decode-lines-preserves-assertion-order
  (testing "a blank line carries no assertion"
    (is (= [] (wire/decode-lines "")))
    (is (= [] (wire/decode-lines "\n  \n")))
    (is (= [{:id "b"} {:id "a"}] (wire/decode-lines "{\"id\":\"b\"}\n\n{\"id\":\"a\"}\n")))))

(deftest decoded-maps-are-kebab-case-edn
  (let [[node] (wire/decode-lines (fixture "nodes.jsonl"))]
    (is (= "2000-01-01T00:00:00Z" (:created-at node)))
    (is (= [{:chat-id "src_circuit" :message-id ""}] (:provenance node)))))

(deftest graph-files-round-trip-without-losing-fields
  (testing "clojure.data.json is the independent oracle: decode then encode must
            reproduce the original object, keys and values alike"
    (doseq [name jsonl-files
            line (remove str/blank? (str/split-lines (fixture name)))]
      (is (= (json/read-str line :key-fn identity)
             (json/read-str (wire/encode-line (wire/decode-line line)) :key-fn identity))
          (str name " line did not round-trip")))
    (doseq [name document-files]
      (let [text (fixture name)]
        (is (= (json/read-str text :key-fn identity)
               (json/read-str (wire/encode-document (wire/decode-document text))
                              :key-fn identity))
            (str name " did not round-trip"))))))

(deftest encoded-lines-use-camel-case-keys
  (testing "the wire spelling survives a round trip in both directions"
    (is (= {"chatId" "src_1" "messageId" "" "foldedAt" "now"}
           (json/read-str (wire/encode-line {:chat-id "src_1" :message-id "" :folded-at "now"})
                          :key-fn identity)))
    (is (= {"id" "n_1" "premises" ["a" "b"] "createdAt" "t"}
           (json/read-str (wire/encode-line {:id "n_1" :premises ["a" "b"] :created-at "t"})
                          :key-fn identity))))
  (testing "no kebab-case key reaches a file"
    (is (not (str/includes? (wire/encode-line {:chat-id "src_1"}) "-")))))

(deftest encoded-lines-end-with-a-newline-and-keep-input-order
  (is (= "{\"id\":\"a\"}\n{\"id\":\"b\"}\n"
         (wire/encode-lines [{:id "a"} {:id "b"}]))))

(deftest data-keys-are-never-mistaken-for-fields
  (is (= {"src_abc" {:file-path "notes.md"}}
         (wire/decode-document "{\"src_abc\":{\"filePath\":\"notes.md\"}}"))))

(deftest a-field-this-table-does-not-know-is-preserved-verbatim
  (let [decoded (wire/decode-document "{\"id\":\"n_1\",\"futureField\":{\"nested\":1}}")]
    (is (= {:id "n_1" "futureField" {"nested" 1}} decoded))
    (is (= {"id" "n_1" "futureField" {"nested" 1}}
           (json/read-str (wire/encode-document decoded) :key-fn identity)))))

(deftest an-unknown-field-cannot-be-written
  (is (= :unknown_graph_field
         (try (wire/encode-line {:id "n_1" :not-a-v1-field 1})
              (catch clojure.lang.ExceptionInfo error (:code (ex-data error)))))))

(deftest missing-or-unreadable-format-stamp-means-v1
  (is (= 1 (wire/format-version nil)))
  (is (= 1 (wire/format-version "")))
  (is (= 1 (wire/format-version "{\"version\":1}")))
  (testing "a corrupt stamp must not block a folder that is otherwise v1"
    (is (= 1 (wire/format-version "not json")))
    (is (= 1 (wire/format-version "{\"version\":\"one\"}")))))

(deftest newer-format-is-refused
  (is (= 1 (wire/assert-format! "{\"version\":1}")))
  (is (thrown-with-msg? clojure.lang.ExceptionInfo #"newer format"
                        (wire/assert-format! "{\"version\":2}")))
  (is (= :graph_format_newer
         (try (wire/assert-format! "{\"version\":2}")
              (catch clojure.lang.ExceptionInfo error (:code (ex-data error)))))))
