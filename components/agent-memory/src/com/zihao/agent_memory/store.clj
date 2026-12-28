(ns com.zihao.agent-memory.store
  (:require [clojure.edn :as edn]
            [clojure.java.io :as io]
            [clojure.string :as str]
            [com.zihao.agent-memory.jieba :as jieba]
            [datalevin.core :as d])
  (:import (java.nio.file Files)
           (java.security MessageDigest)))

(defn- account-dir [root account-id]
  (when-not (and (string? account-id) (not (str/blank? account-id)))
    (throw (ex-info "Missing memory account" {})))
  (let [digest (.digest (MessageDigest/getInstance "SHA-256") (.getBytes ^String account-id "UTF-8"))
        dir (io/file (str root) (format "%064x" (java.math.BigInteger. 1 digest)))]
    (when (Files/isSymbolicLink (.toPath dir))
      (throw (ex-info "Refusing symbolic link for memory directory" {})))
    (.getAbsolutePath dir)))

(defn close! [conn]
  (d/close conn))

(def ^:private options (assoc jieba/options :closed-schema? true :validate-data? true))
(def ^:private index-schema {:memory.store/search-version {:db/valueType :db.type/long}})

(defn- ensure-index! [conn marker]
  (when-not (contains? (d/schema conn) :memory.store/search-version)
    (d/update-schema conn index-schema))
  (when-not (= jieba/version (:memory.store/search-version
                              (d/pull @conn [:memory.store/search-version] marker)))
    ;; Replay each value atomically so interrupted migrations can safely retry.
    (doseq [batch (partition-all 100 (d/datoms @conn :ave :memory/content))]
      #_{:clj-kondo/ignore [:unresolved-symbol]}
      (d/with-transaction [tx conn]
        (doseq [op [:db/retract :db/add]]
          (d/transact! tx (mapv #(vector op (:e %) :memory/content (:v %)) batch)))))
    (d/transact! conn [[:db/add marker :memory.store/search-version jieba/version]])))

(defn- bootstrap! [dir seed-account?]
  (let [{:keys [schema seed]} (-> (io/resource "agent-memory/initial-memory.edn")
                                  (slurp :encoding "UTF-8") edn/read-string)]
    (when-not (and (map? schema) (vector? seed))
      (throw (ex-info "Invalid initial memory resource" {})))
    (let [conn (d/get-conn dir (merge schema index-schema) options)]
      (try
        (d/transact! conn (conj (if seed-account? seed [])
                                {:memory.store/initialized? true
                                 :memory.store/search-version jieba/version}))
        conn
        (catch Throwable e
          (close! conn)
          (throw e))))))

(defn- open-dir! [dir seed-account?]
  (let [conn (d/get-conn dir nil options)]
    (try
      ;; A directory may already exist after an interrupted first open.
      (if-let [marker (and (contains? (d/schema conn) :memory.store/initialized?)
                           (:e (first (d/datoms @conn :ave :memory.store/initialized? true))))]
        (do (ensure-index! conn marker) conn)
        (do (close! conn) (bootstrap! dir seed-account?)))
      (catch Throwable e
        (when-not (d/closed? conn) (close! conn))
        (throw e)))))

(defn bot? [uid] (str/starts-with? uid "bot:"))

(defn open! [root uid]
  (open-dir! (account-dir root uid) (not (bot? uid))))

(defn open-character! [root character-id]
  (open-dir! (account-dir (io/file root "characters") character-id) false))

(defn- clip [text n]
  (subs text 0 (min n (count text))))

(defn pinned [conn]
  (let [db @conn]
    (->> (d/datoms db :ave :memory/pinned? true nil 32)
         (keep #(-> (d/pull db [:memory/content] (:e %)) :memory/content))
         (map #(clip % 4096))
         (str/join "\n")
         (#(clip % 4096)))))

(defn search [conn text]
  (when-not (and (string? text) (<= (count text) 512))
    (throw (ex-info "Expected a search string of at most 512 characters" {})))
  (if (str/blank? text)
    []
    (mapv (fn [[eid _ content]] {:db/id eid :memory/content (clip content 1024)})
          (d/fulltext-datoms @conn text {:top 10}))))

(defn extend! [conn attrs]
  (when-not (and (map? attrs) (<= 1 (count attrs) 16))
    (throw (ex-info "Expected 1 to 16 new attributes" {})))
  (locking conn
    (let [existing (d/schema conn)]
      (doseq [[attr props] attrs]
        (when-not (and (qualified-keyword? attr)
                       (not (contains? existing attr))
                       (not (#{"db" "memory.store"} (namespace attr)))
                       (re-matches #":[a-zA-Z][\w.-]{0,63}/[a-zA-Z][\w.?!-]{0,63}" (str attr))
                       (map? props)
                       (every? #{:db/valueType :db/cardinality} (keys props))
                       (#{:db.type/string :db.type/long :db.type/double :db.type/keyword
                          :db.type/boolean :db.type/instant :db.type/uuid :db.type/ref}
                        (:db/valueType props))
                       (#{:db.cardinality/one :db.cardinality/many}
                        (:db/cardinality props :db.cardinality/one)))
          (throw (ex-info "Invalid or existing memory attribute" {:attribute attr})))))
    (d/update-schema conn attrs)
    (vec (keys attrs))))
