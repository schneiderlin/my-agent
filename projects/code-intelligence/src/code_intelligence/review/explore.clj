(ns code-intelligence.review.explore
  (:require [code-intelligence.kondo :as kondo]
            [datahike.api :as d]
            [datahike.db :as db]))

(defn database [facts]
  ;; A storeless value has no writer, connection or registry entry to release
  ;; when a REPL user replaces the last reference to a snapshot.
  (let [base (db/empty-db nil {:schema-flexibility :read :keep-history? false})]
    (if (seq facts) (d/db-with base (vec facts)) base)))

(defn var-facts [path analysis]
  ;; clj-kondo can report both a function argument and its inferred invocation.
  ;; Collapse those rows at the source site, not across platforms or columns.
  (distinct
   (for [{:keys [lang var-definitions var-usages]} (kondo/variants path analysis)
         [attr rows] [[:code/defines var-definitions] [:code/refers var-usages]]
         {:keys [target from from-var name-row name-col row col]} rows
         :when (and target (or name-row row) (or name-col col))]
     (cond-> {:path path :lang lang :line (or name-row row) :column (or name-col col)
              attr (str target)}
       (and from from-var) (assoc :code/from (str from "/" from-var))))))

(defn references [db]
  (sort-by (juxt :path :line :column :lang :code/from :code/refers)
           (d/q '[:find [(pull ?e [:path :line :column :lang :code/from :code/refers]) ...]
                  :where [?e :code/refers]] db)))

(defn references-to
  "Return up to 50 use sites in this snapshot, not proof of runtime calls."
  [db lang target]
  (->> (d/q '[:find [(pull ?e [:path :line :column :code/from]) ...]
              :in $ ?lang ?target :where [?e :code/refers ?target] [?e :lang ?lang]]
            db lang (str target))
       (sort-by (juxt :path :line :column))
       (take 50)))
