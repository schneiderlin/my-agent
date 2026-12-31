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
            [com.zihao.my-agent-missionary.spaces.datalevin-sandbox :as boxes]
            [com.zihao.my-agent-missionary.thread-tools :as tools]
            [missionary.core :as m]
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

(deftest space-spawn-fences-the-subscription-and-link
  (with-store
    (fn [run]
      (run (fn [conn]
             (d/transact! conn [{:space/id "s"} {:bot/id "bot" :bot/owner [:user/id "u"]}])
             (d/transact! conn [{:membership/space [:space/id "s"] :membership/user [:user/id "u"] :membership/generation "member"}
                                {:subscription/bot [:bot/id "bot"] :subscription/space [:space/id "s"]
                                 :subscription/session-id "room" :subscription/generation "one"}])
             (sessions/create-conversation! conn "room" {:user-id "space:u" :config {:collaboration {:kind :conversation :owner "u" :bot "bot" :space "s"}}} 1)
             (let [svc (service/service (sessions/session-db conn (sessions/storage conn nil)) (fn [_ _] {}))
                   actor {:session "room" :bot "bot" :space "s" :generation "one"}
                   request #(-> (native/input "u" "room" {:turn 1 :round 0 :writer-generation "one"} {:id %} %)
                                (assoc-in [:scope :actor] actor))
                   sandbox (boxes/service conn (constantly 2) {:available? (constantly true) :create! identity :destroy! identity})
                   host {:conn conn :sessions svc :sandbox sandbox :wake! identity}
                   worker (assoc (native/worker host println) :deliver! (partial native/deliver! host))]
               (try
                 ((:grant! sandbox) "u" "s" "machine" 1)
                 (let [{:keys [thread-id handle]} (native/spawn! conn (request "first")
                                                    {:user-id "u" :machine "machine" :title "Box"
                                                     :config {:user-id "u" :collaboration {:kind :sandbox :bot "bot" :owner "u"}}})]
                   (native/send! conn (request "next") handle)
                   (is (= [:accepted :accepted] (repeatedly 2 #(outbox/deliver-next! worker))))
                   (is (= ["first" "next"] (mapv #(get-in % [:message :text]) (inbox/pending @conn thread-id))))
                   (let [link (d/entity @conn [:link/thread (d/entid @conn [:thread/id thread-id])])]
                     (native/send! conn (assoc-in (request "old") [:scope :link-generation] (:link/generation link)) handle)
                     (d/transact! conn [[:db/add (:db/id link) :link/generation "new"]])
                     (is (= :rejected (outbox/deliver-next! worker)))
                     (d/transact! conn [[:db/add [:subscription/session-id "room"] :subscription/generation "two"]])
                     (outbox/notify! (assoc worker :notify-sender! (partial native/notify! conn identity)))
                     (is (empty? (inbox/pending @conn "room")))
                     (is (= 2 (count (inbox/pending @conn thread-id))))))
                 (finally ((:shutdown! svc))))))))))

(deftest tools-queue-before-start-and-recheck-authority
  (with-store
    (fn [run]
      (run (fn [conn]
             (initialize conn "p" {:user-id "u" :title "Parent"})
             (let [tasks (tools/tool-tasks {:conn conn :sessions-ref (atom {})
                                            :parent {:session-id "p" :config {:user-id "u"}}
                                            :spawn! (fn [svc] (fn [_ args] (m/sp ((:reserve! svc)
                                                       {:user-id "u" :title (:title args) :parent-session-id "p"}))))})
                   invoke (fn [name id args] (m/? ((tasks name) {:round 0 :turn 0} {:id id :args args})))
                   spawn #(invoke "spawn_thread" "create" {:name "Child" :task "start"})
                   send #(invoke "send_message" % {:to "child" :text %})
                   created (spawn)
                   id (:thread/id (directory/by-handle @conn "u" "child"))]
               (is (= "creating" (:status created)))
               (is (= created (spawn)))
               (is (= "queued" (:status (send "more"))))
               (is (empty? (inbox/pending @conn id)))
               (is (= 2 (count (outbox/pending @conn))))
               (d/transact! conn [[:db/add [:thread/id "p"] :thread/control {:writer-generation "changed"}]])
               (is (thrown? Exception (send "revoked")))
               (let [worker (native/worker {:conn conn} println)]
                 (is (= :rejected (outbox/deliver-next! worker)))
                 (is (= :failed (:thread/creation (d/entity @conn [:thread/id id]))))
                 (is (empty? (outbox/pending @conn)))
                 (is (= 1 (count (d/datoms @conn :ave :notice/id)))))))))))
