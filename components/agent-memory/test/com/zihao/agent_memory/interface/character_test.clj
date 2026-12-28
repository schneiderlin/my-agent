(ns com.zihao.agent-memory.interface.character-test
  (:require [clojure.edn :as edn]
            [clojure.java.io :as io]
            [clojure.test :refer [deftest is use-fixtures]]
            [com.zihao.agent-memory.interface.character :as memory]
            [com.zihao.agent-memory.store :as store]
            [datalevin.core :as d])
  (:import (java.nio.file Files)
           (java.nio.file.attribute FileAttribute)))

(def ^:dynamic *root* nil)

(use-fixtures :each
  (fn [f]
    (binding [*root* (.toFile (Files/createTempDirectory "character" (make-array FileAttribute 0)))]
      (try (f) (finally (run! io/delete-file (reverse (file-seq *root*))))))))

(defmacro ^{:clj-kondo/lint-as 'clojure.core/let} with-character [[conn id] & body]
  `(let [~conn (memory/open! *root* ~id)]
     (try ~@body (finally (memory/close! ~conn)))))

(defn- error [f]
  (try (f) nil (catch clojure.lang.ExceptionInfo e (:error (ex-data e)))))

(deftest isolated-character-stores
  (let [account (store/open! *root* "rain")]
    (try (is (seq (store/pinned account))) (finally (store/close! account))))
  (with-character [c "rain"]
    (is (empty? (:entities (memory/browse c))))
    (memory/save! c {:edn "{:memory/content \"rain\" :memory/pinned? true}"}))
  (with-character [c "ali"] (is (empty? (:entities (memory/browse c)))))
  (with-character [c "rain"] (is (= "rain" (store/pinned c)))))

(deftest full-entity-replacement
  (with-character [c "rain"]
    (store/extend! c {:person/name {:db/valueType :db.type/string}
                      :person/friends {:db/valueType :db.type/ref :db/cardinality :db.cardinality/many}})
    (let [friend (memory/save! c {:edn "{:person/name \"Ali\"}"})
          m {:memory/content (apply str (repeat 1300 "a")) :memory/pinned? true
             :memory/tags #{:a :b} :memory/sources #{{:turn 1}}
             :person/friends #{(:id friend)}}
          {:keys [id edn]} (memory/save! c {:edn (pr-str m)})
          {:keys [entities schema]} (memory/browse c)
          updated (-> m (assoc :db/id id :memory/tags #{:b :c} :memory/content "new")
                      (dissoc :memory/pinned?))
          edit {:id id :original edn :edn (pr-str updated)}]
      (is (= (assoc m :db/id id) (edn/read-string edn)))
      (is (= {:type "ref" :many true} (schema ":person/friends")))
      (is (= [(:id friend) id] (mapv :id entities)))
      (is (= [(:id friend)] (:refs (second entities))))
      (is (= updated (edn/read-string (:edn (memory/save! c edit)))))
      (is (= :conflict (error #(memory/save! c edit))))
      (is (= friend (memory/detail c (:id friend)))))))

(deftest protected-entities-and-values
  (with-character [c "rain"]
    (store/extend! c {:person/link {:db/valueType :db.type/ref}})
    (d/transact! c [{:memory/id "fixed" :memory/content "original"}])
    (let [marker (:e (first (d/datoms @c :ave :memory.store/initialized? true)))
          id (:id (first (:entities (memory/browse c))))
          before (memory/detail c id)]
      (is (= :not-found (error #(memory/detail c marker))))
      (doseq [draft [{:db/id id} {:memory/id "fixed"} {:memory.store/initialized? true}
                     {:person/link marker} {:person/link 9999} {:person/link {:db/id id}}
                     {:memory/tags #{"wrong"}} {:memory/pinned? 1} {:unknown/key "x"}]]
        (is (= :invalid-memory (error #(memory/save! c {:edn (pr-str (assoc draft :memory/content "changed"))}))) draft))
      (doseq [text ["#=(+ 1 2)" "{} {}" (pr-str {:db/id id :memory/content "changed"})]]
        (is (= :invalid-memory (error #(memory/save! c {:id id :original (:edn before) :edn text})))))
      (is (= before (memory/detail c id))))))
