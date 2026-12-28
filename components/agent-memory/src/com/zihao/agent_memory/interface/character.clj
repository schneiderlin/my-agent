(ns com.zihao.agent-memory.interface.character
  (:require [clojure.edn :as edn]
            [clojure.set :as set]
            [com.zihao.agent-memory.query :as query]
            [com.zihao.agent-memory.store :as store]
            [datalevin.core :as d])
  (:import (java.io PushbackReader StringReader)))

(defn open! [root character-id]
  (store/open-character! root character-id))

(defn close! [conn]
  (store/close! conn))

(defn- invalid! [message]
  (throw (ex-info message {:error :invalid-memory})))

(defn- schema [conn]
  (into {} (for [[attr props] (d/schema conn) :when (query/attr? attr)]
             [attr {:type (name (:db/valueType props :db.type/data))
                    :many (= :db.cardinality/many (:db/cardinality props))}])))

;; Read raw datoms rather than pull: references stay numeric and never expand.
(defn- entity [attrs datoms]
  (when (and (seq datoms) (every? #(contains? attrs (:a %)) datoms))
    (reduce (fn [m {:keys [a v]}]
              (if (:many (attrs a)) (update m a (fnil conj #{}) v) (assoc m a v)))
            (sorted-map :db/id (:e (first datoms))) datoms)))

(defn- lookup [db attrs eid]
  (when (pos-int? eid) (entity attrs (d/datoms db :eav eid))))

(defn- required [db attrs eid]
  (or (lookup db attrs eid)
      (throw (ex-info "Memory not found" {:error :not-found}))))

(defn- values [attrs m attr]
  (cond (not (contains? m attr)) #{}
        (:many (attrs attr)) (get m attr)
        :else #{(get m attr)}))

(defn- summary [attrs m]
  (let [ks (keys (dissoc m :db/id))
        title (or (:memory/content m) (:memory/id m)
                  (some #(when (string? (m %)) (m %)) ks)
                  (str "#" (:db/id m)))]
    {:id (:db/id m) :title (subs title 0 (min 120 (count title)))
     :pinned (true? (:memory/pinned? m))
     :tags (mapv str (sort (:memory/tags m)))
     :attributes (mapv str ks)
     :refs (vec (into (sorted-set) (mapcat #(values attrs m %))
                      (filter #(= "ref" (:type (attrs %))) ks)))}))

(defn browse [conn]
  (let [attrs (schema conn)]
    {:schema (update-keys attrs str)
     :entities (into [] (comp (partition-by :e) (keep #(entity attrs %))
                              (map #(summary attrs %)))
                     (d/datoms @conn :eav))}))

(defn- render [m]
  {:id (:db/id m) :edn (binding [*print-length* nil *print-level* nil] (pr-str m))})

(defn detail [conn eid]
  (render (required @conn (schema conn) eid)))

(defn- parse [text]
  (when-not (string? text) (invalid! "Expected EDN text"))
  (try
    (let [reader (PushbackReader. (StringReader. text))
          m (edn/read reader)]
      (when-not (and (map? m) (identical? reader (edn/read {:eof reader} reader)))
        (invalid! "Expected one map"))
      m)
    (catch RuntimeException _ (invalid! "Expected a single EDN map"))))

(defn- valid-value? [db attrs type v]
  (case type
    "string" (string? v)
    "keyword" (keyword? v)
    "boolean" (boolean? v)
    "long" (int? v)
    "double" (and (double? v) (Double/isFinite v))
    "uuid" (uuid? v)
    "instant" (inst? v)
    "ref" (some? (lookup db attrs v))
    "data" (some? v)
    false))

(defn- changes [db attrs old draft]
  (when-not (= (select-keys old [:db/id :memory/id]) (select-keys draft [:db/id :memory/id]))
    (invalid! "Memory identity is read-only"))
  (doseq [[attr v] (dissoc draft :db/id)]
    (let [{:keys [type many]} (attrs attr)]
      (when-not (and type (or (not many) (set? v))
                     (every? #(valid-value? db attrs type %) (values attrs draft attr)))
        (invalid! (str "Invalid memory attribute or value: " attr)))))
  (when-not (some #(seq (values attrs draft %)) (keys (dissoc draft :db/id)))
    (invalid! "Cannot save an empty entity"))
  ;; Never submit a user-provided entity map: no upserts or nested writes.
  (vec (for [[op from to] [[:db/retract old draft] [:db/add draft old]]
             attr (keys (dissoc from :db/id))
             v (set/difference (values attrs from attr) (values attrs to attr))]
         [op (or (:db/id old) -1) attr v])))

(defn save!
  "Create without :db/id, or replace a complete detail map using its original EDN as baseline."
  [conn {:keys [id original edn]}]
  (let [draft (parse edn)]
    #_{:clj-kondo/ignore [:unresolved-symbol]}
    (d/with-transaction [tx conn]
      (let [attrs (schema tx)
            old (when (some? id) (required @tx attrs id))]
        (when-not (= original (some-> old render :edn))
          (throw (ex-info "Memory has changed" {:error :conflict})))
        (let [ops (changes @tx attrs old draft)
              report (when (seq ops) (d/transact! tx ops))]
          (detail tx (or id (get (:tempids report) -1))))))))
