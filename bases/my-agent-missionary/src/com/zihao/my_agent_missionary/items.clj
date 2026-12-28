(ns com.zihao.my-agent-missionary.items
  (:require [clojure.string :as str]
            [com.zihao.agent-sqlite.interface :as sqlite]
            [com.zihao.my-agent-missionary.items.model :as model]
            [com.zihao.my-agent-missionary.items.store :as store]
            [com.zihao.my-agent-missionary.spaces.observation :as observation]
            [com.zihao.my-agent-missionary.spaces.store :as spaces]
            [missionary.core :as m]))

(defn source! [db uid thread {:keys [bot kind space]}]
  (model/check (and (not space) (not= kind :conversation)
                    (spaces/one db "SELECT 1 FROM session_summaries WHERE id=? AND user_id=?" thread uid)
                    (not (spaces/link db thread))
                    (not (spaces/one db "SELECT 1 FROM space_subscriptions WHERE session=?" thread)))
               403 :private_items_only)
  (when (= :sandbox kind)
    (model/check (spaces/personal-sandbox? db uid thread) 403 :private_items_only))
  (cond-> {:thread thread}
    bot (assoc :bot bot :bot-name (:name (spaces/owned! db uid bot)))))

(defn open! [db active? triggers]
  (sqlite/ensure-schema! db "items.sql")
  (let [revision (atom nil)
        write! (fn [uid source data]
                 (let [result (store/write! db uid source (select-keys data [:op :request :item :ref :version :title :description
                                                                            :labels :body :kind :target :choices :recommended])
                                            (:activity! triggers))]
                   ((:committed! triggers) uid (:wake result))
                   (reset! revision uid)
                   (dissoc result :wake)))]
    {:command! (fn [uid data]
                 (model/check (active? uid) 403 :account_disabled)
                 (model/valid! (not (str/starts-with? (model/text (:request data) 128) "agent:")))
                 (write! uid nil data))
     :agent! (fn [uid thread scope handle request {:keys [op item] :as data}]
               (sqlite/with-write-lock db
                 (model/check (active? uid) 403 :account_disabled)
                 (let [source (assoc (source! db uid thread scope) :handle handle)]
                   (case op
                     "list" (store/snapshot db uid :items/list {:limit 40})
                     "read" (store/snapshot db uid :items/detail {:id (model/text item 128) :limit 20})
                     (do (model/check (not= op "answer") 403 :human_answer_required)
                         (write! uid source (assoc data :request (str "agent:" (pr-str [thread request])))))))))
     :flow (fn [uid resource {:keys [id limit question] :as params}]
             (when (= resource :items/detail)
               (model/text id 128)
               (when (some? question) (model/text question 128))
               (model/valid! (or (nil? limit) (and (pos-int? limit) (< limit Integer/MAX_VALUE)))))
             (m/eduction (dedupe)
               (m/ap
                 (m/?> (observation/changes revision #{uid}))
                 (m/? (m/via m/blk
                        (model/check (active? uid) 403 :account_disabled)
                        (assoc (store/snapshot db uid resource params) :kind :snapshot))))))}))
