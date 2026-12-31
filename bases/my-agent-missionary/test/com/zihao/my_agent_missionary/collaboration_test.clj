(ns com.zihao.my-agent-missionary.collaboration-test
  (:require [clojure.test :refer [deftest is]]
            [com.zihao.agent-collaboration.interface :as collaboration]
            [com.zihao.agent-db.interface :as db]
            [com.zihao.agent-inbox.interface.datalevin :as inbox]
            [com.zihao.agent-outbox.interface :as outbox]
            [com.zihao.agent-session.interface :as service]
            [com.zihao.agent-session.interface.datalevin :as sessions]
            [com.zihao.agent-thread-directory.interface :as directory]
            [com.zihao.my-agent-missionary.candidate :as candidate]
            [com.zihao.my-agent-missionary.native-delivery :as native]
            [datalevin.core :as d])
  (:import [java.nio.file Files]))

(defn- with-store [f]
  (let [root (.toFile (Files/createTempDirectory "collaboration" (make-array java.nio.file.attribute.FileAttribute 0)))
        run (fn [g]
              (let [conn (db/open! root candidate/declarations candidate/migrations nil)]
                (try (g conn) (finally (db/close! conn)))))]
    (try
      (run #(d/transact! % [{:user/id "u" :user/active? true} {:user/id "v" :user/active? true}]))
      (f run)
      (finally (doseq [file (reverse (file-seq root))] (.delete file))))))

(deftest visible-without-execution
  (with-store
    (fn [run]
      (run (fn [conn]
             (d/with-transaction [tx conn]
               (directory/register! tx {:owner "u" :id "external" :title "Video" :provider :viewer :creation :ready}))))
      (run (fn [conn]
             (let [storage (sessions/storage conn nil)
                   readers {:viewer (fn [id _] (get {"external" "改成竖版，先别发布"} id))}]
               (is (= ["external"] (keys (collaboration/list @conn "u" (constantly true)))))
               (is (= "改成竖版，先别发布" (collaboration/read @conn "u" "video" (constantly true) readers {})))
               (is (thrown? Exception (collaboration/read @conn "v" "video" (constantly true) readers {})))
               (is (nil? ((:load storage) "external" true {})))
               (is (empty? ((:recoverable-ids storage))))
               (is (thrown? Exception (inbox/enqueue! conn "u" "external" "x" :agent :enqueue {:text "hello"})))
               (is (empty? (d/datoms @conn :ave :inbox/id)))))))))

(defn- input [from id]
  (native/input "u" from {:turn 1 :round 2} {:id id} id))

(defn- initialize [conn id row]
  ((:create! (sessions/storage conn nil)) id row {:state {:status :waiting}} 10 {}))

(deftest durable-first-message-and-followup
  (with-store
    (fn [run]
      (let [row {:user-id "u" :title "Test" :parent-session-id "main" :config {:user-id "u"}}
            submit #(native/spawn! % (input "main" "first") row)
            child (run (fn [conn]
                         (initialize conn "main" {:user-id "u" :title "Test"})
                         (let [result (submit conn)]
                           (is (= "test-2" (:handle result)))
                           (native/send! conn (input "main" "next") "test-2")
                           (is (nil? ((:load (sessions/storage conn nil)) (:thread-id result) true nil)))
                           result)))
            id (:thread-id child)
            claim (run (fn [conn] (is (= child (submit conn))) (outbox/claim! conn)))]
        (run (fn [conn]
               (let [svc (service/service (sessions/session-db conn (sessions/storage conn nil)) (fn [_ _] {}))
                     host {:conn conn :sessions svc :wake! identity}]
                 (try
                   (outbox/recover! (native/worker host println))
                   (let [retry (outbox/claim! conn)]
                     (is (= (:request claim) (:request retry)))
                     (is (nil? (outbox/settle! host claim {:status :accepted})))
                     (is (= {:status :accepted} (native/deliver! host (:request retry))))
                     (is (= ["first"] (mapv #(get-in % [:message :text]) (inbox/pending @conn id)))))
                   (finally ((:shutdown! svc)))))))
        (run (fn [conn]
               (let [host (assoc (native/worker {:conn conn} println)
                                 :deliver! (partial native/deliver! {:conn conn :wake! identity}))]
                 (outbox/recover! host)
                 (is (= [:accepted :accepted nil] (repeatedly 3 #(outbox/deliver-next! host))))
                 (is (= ["first" "next"] (mapv #(get-in % [:message :text]) (inbox/pending @conn id))))
                 (is (= #{"main" id} (set (keys (sessions/summaries @conn "u")))))
                 (is (= "main" (:parent-session-id (get (sessions/summaries @conn "u") id)))))))))))

(deftest unknown-blocks-one-target-and-rejection-only-stops-related-mail
  (with-store
    (fn [run]
      (run (fn [conn]
             (doseq [id ["p" "q" "a" "b"]] (initialize conn id {:user-id "u" :title id}))
             (let [send #(native/send! conn (input %1 %2) %3)
                   host {:conn conn :report! #(throw %) :notify-sender! (partial native/notify! conn identity)}
                   first-id (:request-id (send "p" "1" "a"))
                   claim (outbox/claim! conn)
                   stopped (send "p" "2" "a")]
               (send "q" "3" "a")
               (is (= :unknown (outbox/settle! host claim {:status :unknown})))
               (send "p" "4" "b")
               (is (= "b" (get-in (outbox/claim! conn) [:request :to])))
               (is (nil? (outbox/claim! conn)))
               (is (= :rejected (outbox/settle! host claim {:status :rejected :at :message :reason :revoked})))
               (send "p" "5" "a")
               (is (nil? (outbox/settle! host claim {:status :rejected})))
               (is (= :terminated (:outbox/state (d/entity @conn [:outbox/id (:request-id stopped)]))))
               (is (= ["3" "5"] (for [r (outbox/pending @conn) :when (= "a" (:to (:outbox/request r)))]
                                    (get-in r [:outbox/request :message :text]))))
               (outbox/notify! host)
               (outbox/notify! host)
               (is (= #{(str "outbox:" first-id ":unknown:p") (str "outbox:" first-id ":rejected:p")}
                      (set (map :id (inbox/pending @conn "p")))))
               (is (empty? (inbox/pending @conn "q")))))))))
