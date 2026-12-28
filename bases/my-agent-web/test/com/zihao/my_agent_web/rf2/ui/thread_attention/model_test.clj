(ns com.zihao.my-agent-web.rf2.ui.thread-attention.model-test
  (:require
   [clojure.test :refer [deftest is testing]]
   [com.zihao.agent-rf2-chat-surface.session.model :as session]
   [com.zihao.agent-rf2-chat-surface.ui.thread-selector.model :as selector]
   [com.zihao.my-agent-web.rf2.ui.thread-attention.model :as model]
   [com.zihao.my-agent-web.rf2.ui.thread-attention.paths :as paths]))

(defn- db*
  "One Missionary app-db with a loaded session index, so the fold runs."
  [{:keys [activity active-id hidden?]}]
  {:rf2/host {:kind :missionary}
   :active-thread-id active-id
   :ui (cond-> {} (some? hidden?) (assoc :page-hidden? hidden?))
   :resources {session/index-key
               {:status :success
                :data {:sessions
                       (into {}
                             (map (fn [[id activity-at]]
                                    [id {:id id :status :waiting :activity-at activity-at}]))
                             activity)}}}})

(defn- with-marks
  [db seen-at]
  (model/restore db seen-at))

(defn- attention
  [db]
  (get-in db paths/attention-path))

(deftest a-thread-seen-for-the-first-time-counts-as-read
  (is (= {"t-1" 2000 "t-2" 3000}
         (:seen-at (attention (model/sync-state (db* {:activity {"t-1" 2000 "t-2" 3000}}))))))
  (testing "a marker already past the row activity never moves backwards"
    (is (= {"t-1" 2000}
           (:seen-at (attention (model/sync-state
                                 (with-marks (db* {:activity {"t-1" 1000}})
                                             {"t-1" 2000}))))))))

(deftest only-the-thread-being-read-advances-its-marker
  (let [db (-> (db* {:activity {"t-1" 5000 "t-2" 5000} :active-id "t-1"})
               (with-marks {"t-1" 1000 "t-2" 1000})
               model/sync-state)]
    (is (= {"t-1" 5000 "t-2" 1000} (:seen-at (attention db))))))

(deftest a-hidden-page-reads-nothing
  (let [db (-> (db* {:activity {"t-1" 5000} :active-id "t-1" :hidden? true})
               (with-marks {"t-1" 1000})
               model/sync-state)]
    (is (= {"t-1" 1000} (:seen-at (attention db))))))

(deftest a-thread-that-appears-mid-session-settles-unread
  ;; The fold stamps a row when it first appears, with the activity it already
  ;; has. Work that lands there afterwards must never be stamped again, or a
  ;; Thread spawned while reading another one could never arrive unread.
  (let [appeared (-> (db* {:activity {"t-1" 1000 "t-child" 1200} :active-id "t-1"})
                     (with-marks {"t-1" 1000})
                     model/sync-state)
        settled (-> (db* {:activity {"t-1" 1000 "t-child" 9000} :active-id "t-1"})
                    (with-marks (:seen-at (attention appeared)))
                    model/sync-state)
        seen-at (:seen-at (attention settled))]
    (is (= 1200 (get seen-at "t-child")))
    (is (= :unread-completed
           (selector/thread-attention {:id "t-child" :status "waiting" :updated-at 9000}
                                      false (attention settled) "t-1")))))

(deftest only-the-rows-the-list-shows-keep-a-marker
  (let [db (-> (db* {:activity {"t-1" 100 "t-archived" 200}})
               (update-in [:resources session/index-key :data :sessions "t-1"]
                          assoc :forked? true)
               (update-in [:resources session/index-key :data :sessions "t-archived"]
                          assoc :archived? true)
               (with-marks {"t-1" 50 "t-archived" 100})
               model/sync-state)]
    (is (= {"t-1" 50} (:seen-at (attention db))))))

(deftest markers-follow-the-index-membership
  (let [db (-> (db* {:activity {"t-2" 100}})
               (with-marks {"t-1" 100 "t-2" 100 "deleted" 100})
               model/sync-state)]
    (is (= {"t-2" 100} (:seen-at (attention db))))))

(deftest reading-thread-id-requires-a-visible-open-thread
  (is (= "t-1" (model/reading-thread-id "t-1" false)))
  (is (nil? (model/reading-thread-id "t-1" true)))
  (is (nil? (model/reading-thread-id nil false)))
  (is (nil? (model/reading-thread-id "  " false))))

(deftest restoring-replaces-the-read-position-of-another-account
  (let [db (-> (db* {:activity {}})
               (assoc-in (conj paths/attention-path :seen-at)
                         {"stale" 1 "t-1" "not-a-number"})
               (model/restore {"t-1" 500 "t-2" 600}))]
    (is (= {"t-1" 500 "t-2" 600} (model/seen-at db)))
    (is (= {"t-1" 500 "t-2" 600} (:seen-at (attention db))))))

(deftest a-missing-index-snapshot-keeps-the-restored-position
  (let [db (-> (db* {:activity {}})
               (assoc :resources {session/index-key {:status :loading}})
               (model/restore {"t-1" 500}))]
    (is (= {"t-1" 500} (model/seen-at (model/sync-state db))))))

(deftest an-empty-but-loaded-index-is-not-a-missing-one
  (let [db (-> (db* {:activity {}})
               (model/restore {"t-1" 500})
               model/sync-state)]
    (is (= {} (model/seen-at db)))))
