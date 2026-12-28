(ns com.zihao.my-agent-missionary.normal-agent-migration
  (:require [clojure.edn :as edn]
            [com.zihao.agent-sqlite.interface :as sqlite]
            [next.jdbc :as jdbc]
            [next.jdbc.result-set :as rs]))

(defn- rename-id [row path]
  (if (= "coding" (get-in row path))
    (assoc-in row path "normal")
    row))

(defn migrate!
  "Run before recovery and index loading. Only rewrite identity fields, never
   rebuild frozen definitions from today's tools or change conversation text."
  [db]
  (sqlite/with-write-transaction [tx db]
    (doseq [[query update-sql paths]
            [["SELECT id, metadata_edn FROM sessions WHERE instr(metadata_edn, ?)"
              "UPDATE sessions SET metadata_edn = ? WHERE id = ?"
              [[:agent-id] [:config :agent-definition :id] [:config :agent-definition :spawn-agent-id]]]
             ["SELECT id, summary_edn FROM session_summaries WHERE instr(summary_edn, ?)"
              "UPDATE session_summaries SET summary_edn = ? WHERE id = ?"
              [[:agent-id]]]]
            [id text] (rest (jdbc/execute! tx [query (pr-str "coding")] {:builder-fn rs/as-arrays}))
            :let [row (edn/read-string text)
                  migrated (reduce rename-id row paths)]
            :when (not= row migrated)]
      (jdbc/execute! tx [update-sql (pr-str migrated) id]))))
