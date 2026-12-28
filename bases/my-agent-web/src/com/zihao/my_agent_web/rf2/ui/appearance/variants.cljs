(ns com.zihao.my-agent-web.rf2.ui.appearance.variants
  (:require [cljs.reader :as reader]
            [re-frame.core :as rf]))

(def selections-id ::selections)
(def select-id ::select)
(def ^:private storage-key "my-agent.appearance.variants")
(def ^:private path [:ui :appearance :variants])

(defn restore-event []
  (let [saved (try (some-> (.getItem js/localStorage storage-key) reader/read-string)
                   (catch :default _ nil))]
    [::restore (if (and (map? saved) (every? map? (vals saved))) saved {})]))

(rf/reg-event ::restore
 (fn [{:keys [db]} [_ saved]] {:db (assoc-in db path saved)}))

(rf/reg-sub selections-id
 (fn [db [_ system]] (get-in db (conj path system))))

(rf/reg-fx ::save
 (fn [_ selections]
   (try (.setItem js/localStorage storage-key (pr-str selections))
        (catch :default _ nil))))

(rf/reg-event select-id
 (fn [{:keys [db]} [_ system dimension choice]]
   (let [updated (assoc-in db (conj path system dimension) choice)]
     {:db updated :fx [[::save (get-in updated path)]]})))
