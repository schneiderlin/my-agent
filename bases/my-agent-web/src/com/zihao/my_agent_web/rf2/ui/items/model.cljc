(ns com.zihao.my-agent-web.rf2.ui.items.model
  (:require [clojure.string :as str]
            [com.zihao.my-agent-web.rf2.route :as route]
            [com.zihao.re-frame-runtime.interface :as paths]))

(def root (paths/module-root :items))
(def count-key [:rf.scope/global :items/count {}])

(defn route-page [db]
  (let [{:keys [page-id query]} (route/route db)]
    (when (= route/items-page-id page-id)
      (cond (not (str/blank? (:item query))) (:item query)
            (= "needs" (:view query)) :needs
            (= "triggers" (:view query)) :triggers
            :else :items))))

(defn location [page & [question]]
  (case page
    :items "/items"
    :needs "/items?view=needs"
    :triggers "/items?view=triggers"
    (route/with-query "/items" {:item page :question question})))

(defn page-key [db page]
  (case page
    :items [:rf.scope/global :items/list {}]
    :needs [:rf.scope/global :items/needs {}]
    :triggers [:rf.scope/global :triggers/list {}]
    (let [question (when (= page (route-page db)) (get-in (route/route db) [:query :question]))]
      [:rf.scope/global :items/detail
       (cond-> {:id page :limit (get-in db (conj root page :limit) 40)}
         (not (str/blank? question)) (assoc :question question))])))

(defn leases [db pages]
  (let [linking? (some #(= "link" (get-in db (conj root % :editor :op))) pages)]
    (into #{{:owner ::count :key count-key}}
          (map (fn [page] {:owner [::page page] :key (page-key db page)}))
          (cond-> (set pages) linking? (conj :items)))))

(defn filter-rows [rows {:keys [search status label] :or {status "open"}}]
  (let [q (str/lower-case (str/trim (or search "")))]
    (filterv (fn [row]
               (and (or (= status "all") (= status (:status row)))
                    (or (str/blank? label) (some #{label} (:labels row)))
                    (str/includes? (str/lower-case (str (:title row) " " (str/join " " (:labels row)))) q))) rows)))
