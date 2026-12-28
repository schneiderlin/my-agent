(ns com.zihao.agent-graph.store-test
  "Account isolation and durability of SQLite-backed graph files."
  (:require [clojure.java.io :as io]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing use-fixtures]]
            [com.zihao.agent-graph.store :as store]
            [com.zihao.agent-graph.wire :as wire])
  (:import [java.nio.file Files]
           [java.nio.file.attribute FileAttribute]))

(def ^:dynamic *store* nil)
(def ^:dynamic *root* nil)

(use-fixtures :each
  (fn [run]
    (let [dir (.toFile (Files/createTempDirectory "agent-graph-store-"
                                                 (make-array FileAttribute 0)))]
      (try
        (binding [*store* (store/service dir) *root* dir]
          (run))
        (finally (doseq [file (reverse (file-seq dir))] (io/delete-file file true)))))))

(def ^:private user-id "user-1")

(defn- account-dir []
  (store/graph-directory *store* user-id))

(defn- file-text [file]
  (when (.isFile (io/file file)) (slurp (io/file file) :encoding "UTF-8")))

(defn- temporary-files []
  (if-let [files (.listFiles (io/file (account-dir)))]
    (->> files
         (map #(.getName ^java.io.File %))
         (filter #(str/starts-with? % ".agent-graph-"))
         vec)
    []))

(defn- point [chat-id]
  {:chat-id chat-id :message-id ""})

(defn- node [id statement chat-id]
  {:id id :name id :statement statement :aliases [] :created-at "1"
   :provenance [(point chat-id)]})

(defn- chain [id premises conclusion]
  {:id id :premises premises :conclusion conclusion :created-at "1"
   :provenance [(point "source")]})

(defn- failure-code [f]
  (try (f) nil (catch clojure.lang.ExceptionInfo error (:code (ex-data error)))))

(deftest reads-never-create-the-account-folder
  (is (= [] (store/nodes *store* user-id)))
  (is (= [] (store/coverage *store* user-id)))
  (is (= {} (store/sources *store* user-id)))
  (is (= {:nodes [] :chains []} (store/data *store* user-id)))
  (is (= 1 (store/format-version *store* user-id)))
  (is (not (.exists (account-dir))) "a read has no side effect")
  (is (= (io/file *root* user-id "graph") (account-dir))))

(deftest appends-are-durable-ordered-and-fold-in-order
  (store/append-node! *store* user-id (node "n_1" "First phrasing" "src_a"))
  (store/append-node! *store* user-id (node "n_2" "Second phrasing" "src_a"))
  (store/append-node! *store* user-id (node "n_1" "Another phrasing" "src_b"))
  (is (= ["n_1" "n_2" "n_1"] (mapv :id (store/nodes *store* user-id)))
      "raw assertions keep append order, repeats included")
  (store/append-chain! *store* user-id (chain "arg_1" ["n_1"] "n_2"))
  (store/append-chain! *store* user-id (assoc (chain "arg_2" ["n_1"] "n_2")
                                              :provenance [(point "src_b")]))
  (testing "current graph data resolves repeats instead of the file"
    (let [{:keys [nodes chains]} (store/data *store* user-id)]
      (is (= 2 (count nodes)))
      (is (= ["Another phrasing"] (:aliases (first nodes))))
      (is (= [(point "src_a") (point "src_b")] (:provenance (first nodes))))
      (is (= 1 (count chains)))
      (is (= 2 (count (:provenance (first chains))))))))

(deftest sources-upsert-keeps-other-records-and-the-wire-spelling
  (store/upsert-source! *store* user-id {:id "src_a" :file-path "notes.md" :imported-at "t1"})
  (store/upsert-source! *store* user-id {:id "src_b" :chat-id "chat_1" :imported-at "t2"})
  (store/upsert-source! *store* user-id {:id "src_a" :file-path "notes.md" :imported-at "t3"})
  (is (= #{"src_a" "src_b"} (set (keys (store/sources *store* user-id)))))
  (is (= "t3" (:imported-at (get (store/sources *store* user-id) "src_a"))))
  (let [text (file-text (io/file (account-dir) "sources.json"))]
    (is (str/includes? text "\"filePath\""))
    (is (not (str/includes? text "file-path"))))
  (is (= [] (temporary-files))))

(deftest format-is-stamped-once-and-a-newer-folder-is-refused
  (is (= 1 (store/ensure-format! *store* user-id)))
  (is (= {:version 1} (wire/decode-document
                         (file-text (io/file (account-dir) "format.json")))))
  (spit (io/file (account-dir) "format.json") "{\"version\":2}" :encoding "UTF-8")
  (is (= :graph_format_newer (failure-code #(store/ensure-format! *store* user-id))))
  (is (= 2 (store/format-version *store* user-id))))

(deftest account-ids-that-could-leave-the-store-root-are-rejected
  (doseq [candidate ["../etc" "a/b" "a\\b" "" "user 1" ".." nil]]
    (is (= :invalid_user_id (failure-code #(store/graph-directory *store* candidate)))
        (pr-str candidate))
    (is (= :invalid_user_id (failure-code #(store/nodes *store* candidate)))
        (pr-str candidate))))
(deftest a-folder-stamped-newer-is-refused-by-the-fold
  (store/append-node! *store* user-id (node "n_1" "One" "src_a"))
  (spit (io/file (account-dir) "format.json") "{\"version\":2}" :encoding "UTF-8")
  (is (= :graph_format_newer (failure-code #(store/data *store* user-id))))
  (is (= 1 (count (store/nodes *store* user-id)))
      "raw reads stay available so an operator can diagnose the folder"))
