(ns com.zihao.my-agent-missionary.graph-extract.support
  "What the extraction cell tests share: a real store over a temporary folder, the
   graph resource the cells are handed, and builders for the values they answer.

   The store is the brick's own, not a fake: `merge` is the only writer of graph
   data and the coverage checkpoint it advances is what `select-batch` reads back,
   so a test that faked the folder would prove nothing about the boundary between
   the two cells."
  (:require [clojure.java.io :as io]
            [com.zihao.agent-graph.interface :as graph])
  (:import [java.nio.file Files]
           [java.nio.file.attribute FileAttribute]))

(defn temp-dir
  []
  (.toFile (Files/createTempDirectory "graph-extract" (make-array FileAttribute 0))))

(defn delete-tree!
  [directory]
  (doseq [file (reverse (file-seq directory))] (io/delete-file file true)))

(defn with-store
  "Runs `f` with the `:graph` resource of `select-batch` and `merge` over a fresh
   account folder, and removes the folder afterwards."
  [f]
  (let [root (temp-dir)]
    (try
      (let [store (graph/open-store root)]
        (f {:store store
            :coverage graph/coverage
            :coverage-of graph/coverage-of
            :coverage-batch graph/coverage-batch
            :coverage-entries graph/coverage-entries
            :merge-findings! graph/merge-findings!}))
      (finally (delete-tree! root)))))

(defn slot
  "One coverage slot for `message-id`, built by the brick's own projection so a
   test never invents a fingerprint. A transcript row's answer is one text block,
   which is the content the brick reads."
  [message-id text]
  (graph/message-slot message-id [text]))

(defn text
  "A paragraph of about `chars` characters: how a test asks for a message whose
   token size it knows (four characters per token)."
  [chars]
  (apply str (repeat (quot chars 8) "abcdefgh")))

(defn assistant-item
  "One assistant transcript row, shaped as `chat/turn-items` answers it."
  [message-id text]
  {:id message-id :type :assistant :content text})

(defn slot-message-id
  [slot]
  (:message-id slot))

(defn source
  [id label]
  {:kind :chat :id id :label label})

(defn coverage
  "A shared coverage value: `index` of `of`, with `covered` and `uncovered`
   messages."
  [{:keys [index of covered uncovered tokens state]}]
  {:slots (+ covered uncovered)
   :covered covered
   :uncovered uncovered
   :tokens (or tokens {:covered (* 10 covered) :uncovered (* 10 uncovered)})
   :next-batch {:index index :of of}
   :state (or state (cond (zero? covered) :pending
                          (zero? uncovered) :complete
                          :else :partial))})

(defn reporter
  "An `:extractions` reporter that records every report, and the atom holding
   them."
  []
  (let [reports (atom [])]
    [reports (fn [run-id report] (swap! reports conj [run-id report]))]))
