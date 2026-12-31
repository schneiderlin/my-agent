(ns com.zihao.agent-outbox.interface
  "One scheduler per local store. Claims and settlement are short transactions;
   provider calls and Inbox notifications run outside them."
  (:require [datalevin.core :as d])
  (:import [java.util.concurrent Executors TimeUnit]))

(def schema
  {:outbox/id {:db/valueType :db.type/string :db/unique :db.unique/identity}
   :outbox/call {:db/valueType :db.type/string :db/unique :db.unique/value}
   :outbox/position {:db/valueType :db.type/long}
   :outbox/state {:db/valueType :db.type/keyword}
   :outbox/request {:db/noindex true}
   :outbox/progress {:db/noindex true}
   :notice/id {:db/valueType :db.type/string :db/unique :db.unique/identity}
   :notice/pending? {:db/valueType :db.type/boolean}
   :notice/body {:db/noindex true}})

(defn submitted [db call]
  (:outbox/request (d/entity db [:outbox/call (pr-str call)])))

(defn enqueue! [tx call request]
  (let [position (inc (or (:counter/last (d/entity @tx [:counter/key "outbox"])) 0))
        id (str (random-uuid))
        request (assoc request :request-id id :time (System/currentTimeMillis))]
    (d/transact! tx [{:counter/key "outbox" :counter/last position}
                     {:outbox/id id :outbox/call (pr-str call) :outbox/position position
                      :outbox/state :queued :outbox/request request :outbox/progress {}}])
    request))

(defn- rows [db state]
  (map #(d/entity db (:e %)) (d/datoms db :ave :outbox/state state)))

(defn pending [db]
  (->> [:queued :claimed :unknown] (mapcat #(rows db %)) (sort-by :outbox/position)))

(defn claim! [conn]
  (d/with-transaction [tx conn]
    (let [now (System/currentTimeMillis)
          heads (vals (group-by (comp :to :outbox/request) (pending @tx)))]
      (some (fn [[row]]
              (let [progress (:outbox/progress row)]
                (when (and (= :queued (:outbox/state row)) (<= (:due progress 0) now))
                  (let [attempt (str (random-uuid))]
                    (d/transact! tx [{:db/id (:db/id row) :outbox/state :claimed
                                      :outbox/progress (assoc progress :attempt attempt)}])
                    {:request (:outbox/request row) :attempt attempt})))) heads))))

(defn- notice [request sender status result stopped]
  (let [id (str "outbox:" (:request-id request) ":" (name status) ":" sender)]
    {:notice/id id :notice/pending? true
     :notice/body {:receipt-id id :time (System/currentTimeMillis) :recipient sender
                   :request-id (:request-id request) :to (:to request) :status status
                   :reason (:reason result) :at (:at result) :terminated stopped}}))

(defn settle!
  "A trusted late receipt must identify both the request and the attempt.
   A final outcome cannot rescan a later queue or overwrite a newer attempt."
  [{:keys [conn on-settle!]} {:keys [request attempt]} result]
  (d/with-transaction [tx conn]
    (let [row (d/entity @tx [:outbox/id (:request-id request)])
          progress (:outbox/progress row) prior (:outbox/state row)
          {:keys [from to op] :as saved} (:outbox/request row)
          {:keys [status retryable? at]} result]
      (when (and attempt (= attempt (:attempt progress)) (#{:claimed :unknown} prior)
                 (or (= prior :claimed) (#{:accepted :rejected} status)))
        (let [now (System/currentTimeMillis)
              failures (:failures progress 0)
              retry? (and (= :rejected status) retryable? (< failures 2))
              waiting? (= status :deferred)
              state (cond (or waiting? retry?) :queued
                          (#{:accepted :rejected} status) status
                          :else :unknown)
              failed? (= state :rejected)
              creation? (and (= :spawn op) (not= :message at))
              tail (when failed?
                     (filterv (fn [t]
                                (let [r (:outbox/request t)]
                                  (and (> (:outbox/position t) (:outbox/position row))
                                       (= to (:to r)) (or creation? (= from (:from r)))
                                       (not (:attempt (:outbox/progress t)))))) (pending @tx)))
              overdue? (and waiting? (not (:warned? progress)) (> (- now (:time saved)) 300000))
              next-progress (cond-> (assoc progress :result (select-keys result [:status :reason :at]))
                              retry? (assoc :failures (inc failures))
                              (= state :queued) (assoc :due (+ now (if waiting? 1000 (* 1000 (inc failures)))))
                              overdue? (assoc :warned? true))
              groups (when failed? (merge {from []} (group-by (comp :from :outbox/request) tail)))
              notices (cond
                        failed? (for [[sender stopped] groups]
                                  (notice saved sender :rejected result (mapv :outbox/id stopped)))
                        (or overdue? (= state :unknown)) [(notice saved from (if overdue? :deferred :unknown) result [])])]
          (d/transact! tx (into [{:db/id (:db/id row) :outbox/state state :outbox/progress next-progress}]
                                (concat (for [t tail] {:db/id (:db/id t) :outbox/state :terminated
                                                       :outbox/progress {:because (:request-id saved)}}) notices)))
          (when on-settle! (on-settle! tx saved state result))
          state)))))

(defn recover! [{:keys [conn replayable?] :as host}]
  ;; Only at exclusive startup, before any new worker can claim a row.
  (doseq [row (vec (rows @conn :claimed))]
    (let [request (:outbox/request row)]
      (if (and replayable? (replayable? request))
        (d/transact! conn [{:db/id (:db/id row) :outbox/state :queued}])
        (settle! host {:request request :attempt (:attempt (:outbox/progress row))}
                 {:status :unknown :reason :interrupted})))))

(defn deliver-next! [{:keys [conn deliver!] :as host}]
  (when-let [{:keys [request] :as claim} (claim! conn)]
    (settle! host claim (try (deliver! request)
                             (catch Exception _ {:status :unknown :reason :interrupted})))))

(defn notify! [{:keys [conn notify-sender! report!]}]
  (doseq [dt (d/datoms @conn :ave :notice/pending? true)]
    (try
      (let [notice (:notice/body (d/entity @conn (:e dt)))]
        (notify-sender! notice)
        (d/transact! conn [[:db/add (:e dt) :notice/pending? false]]))
      (catch Exception e (report! e)))))

(defn start! [{:keys [report!] :as host}]
  (recover! host)
  (let [pool (Executors/newScheduledThreadPool 5)
        schedule (fn [step ms]
                   (.scheduleWithFixedDelay pool ^Runnable #(try (step host) (catch Exception e (report! e)))
                                            0 ms TimeUnit/MILLISECONDS))]
    (dotimes [_ 4] (schedule deliver-next! 250))
    (schedule notify! 1000)
    (reify java.io.Closeable
      (close [_] (.shutdownNow pool) (.close pool)))))
