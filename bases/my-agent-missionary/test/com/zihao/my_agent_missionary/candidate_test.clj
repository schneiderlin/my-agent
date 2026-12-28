(ns com.zihao.my-agent-missionary.candidate-test
  (:require [clojure.data.json :as json]
            [clojure.java.io :as io]
            [clojure.test :refer [deftest is]]
            [com.zihao.agent-account.interface :as old]
            [com.zihao.agent-account.interface.datalevin :as auth]
            [com.zihao.agent-inbox.interface.datalevin :as inbox]
            [com.zihao.agent-model.interface :as model]
            [com.zihao.agent-runner-server.interface :as deliveries]
            [com.zihao.agent-runner-server.interface.datalevin :as runner]
            [com.zihao.agent-session.interface :as sessions]
            [com.zihao.agent-session.interface.datalevin :as session]
            [com.zihao.agent-sqlite.interface :as sqlite]
            [com.zihao.my-agent-missionary.candidate :as candidate]
            [com.zihao.my-agent-missionary.candidate-http :as candidate-http]
            [com.zihao.my-agent-missionary.graph-settings :as graph-settings]
            [com.zihao.my-agent-missionary.items.datalevin :as items]
            [com.zihao.my-agent-missionary.media :as media]
            [com.zihao.my-agent-missionary.preferences :as preferences]
            [com.zihao.my-agent-missionary.trigger-tools :as trigger-tools]
            [com.zihao.my-agent-missionary.upgrade :as upgrade]
            [datalevin.core :as d]
            [missionary.core :as m]
            [next.jdbc :as jdbc])
  (:import [java.nio.file Files]
           [java.util.concurrent LinkedBlockingQueue TimeUnit]))

(defn- await! [task]
  (let [p (promise) cancel (task #(deliver p %) #(deliver p %))]
    (try (let [v (deref p 3000 ::timeout)]
           (cond (= ::timeout v) (throw (ex-info "Task timeout" {}))
                 (instance? Throwable v) (throw v)
                 :else v))
         (finally (cancel)))))

(deftest live-thread-recovers-result-before-ack
  (let [root (.toFile (Files/createTempDirectory "agent-live" (make-array java.nio.file.attribute.FileAttribute 0)))
        calls (LinkedBlockingQueue.) models (LinkedBlockingQueue.) idle (LinkedBlockingQueue.)
        request (fn [q msg] (m/sp (let [reply (m/dfv)] (.add q (assoc msg :reply reply)) (m/? reply))))
        next! (fn [q] (let [x (.poll q 3 TimeUnit/SECONDS)]
                        (cond (instance? Throwable x) (throw x) x x :else (throw (ex-info "Timed out" {})))))
        run (fn [f]
              (let [{:keys [db shutdown!] :as host} (candidate/open! {:target root})]
                (try
                  (let [svc (sessions/service db (fn [_ _] {:round-task (fn [journal _] (request models {:journal journal}))})
                              {:runners (atom {"r" {:credential-id "device" :request-task #(request calls %)}})
                               :delivery-options {:pause-task #(m/sleep 1)}
                               :on-commit-error! (fn [_ e] (doseq [q [calls models idle]] (.offer q e)))
                               :on-committed! (fn [_ e] (when (= :loop/waiting (:kind e)) (.offer idle true)))})]
                    (try (is (empty? @(:recovery-errors svc))) (f host svc) (finally ((:shutdown! svc)))))
                  (finally (shutdown!)))))
        key ["s" 0 0 "call"]
        issue! (fn [svc]
                 (((:send-message! svc) {:kind :human :session-id "s" :message {:text "first"}})
                  identity #(.offer models %))
                 ((:reply (next! models)) {:text "" :stop-reason "ToolUse" :model "fixture"
                                           :tool-calls [{:id "call" :name "read_file" :args {"path" "a"}}]})
                 (next! calls))]
    (try
      (run (fn [{:keys [conn]} svc]
             (d/transact! conn [{:db/id "u" :user/id "u" :user/active? true}
                                {:db/id "r" :runner/id "r" :runner/paired-user "u"}
                                {:credential/id "device" :credential/user "u" :credential/runner "r" :credential/revoked? false}])
             ((:create! svc) "s" {:user-id "u" :runner-id "r" :workdir "/tmp"})
             (let [call (issue! svc)]
               (is (= :execute (:op call)))
               ((:reply call) {:state :completed :result {:kind "succeeded" :output "A"}}))
             (is (= :ack (:op (next! calls))))
             (next! models)
             (is (= :ack (:phase (runner/delivery @conn key))))))
      (run (fn [{:keys [conn db search]} svc]
             (let [ack (next! calls) model (next! models)]
               (is (= :ack (:op ack)))
               ((:reply ack) {:state :delivered})
               (is (some #{"A"} (tree-seq coll? seq (:journal model))))
               ((:reply model) {:text "finished" :model "fixture" :stop-reason "Complete" :tool-calls []}))
             (next! idle)
             (is (= :done (:phase (runner/delivery @conn key))))
             (is (= 1 (:turn (sessions/load-session db "s"))))
             (is (= 1 (count (:rows (search "u" {:query "finished"})))))
             (let [old-id (:message/id (first (session/messages @conn "u" "s")))]
               (d/transact! conn [{:evidence/id "e" :evidence/message-id old-id :evidence/message [:message/id old-id]}])
               (is (thrown? Exception ((:truncate! svc) "other" "s" 0)))
               ((:truncate! svc) "u" "s" 0)
               (is (empty? (:rows (search "u" {:query "finished"}))))
               (let [call (issue! svc) proof (d/entity @conn [:evidence/id "e"])]
                 (is (= :execute (:op call)))
                 (is (= ["s" 0 "call"] (let [[sid _ round tool] (:key call)] [sid round tool])))
                 (is (= 4 (count (:key call))))
                 (is (not= (second key) (second (:key call))))
                 (is (thrown? Exception (deliveries/accept-delivery! db key (:request call))))
                 (is (not= old-id (:message/id (first (session/messages @conn "u" "s")))))
                 (is (= [old-id nil] ((juxt :evidence/message-id :evidence/message) proof)))
                 (is (thrown-with-msg? Exception #"stale_writer" (sessions/commit! db "s" {:kind :tool/completed :turn 0 :round 0 :id "call" :output "A"})))
                 ((:reply call) {:state :completed :result {:kind "succeeded" :output "B"}})
                 ((:reply (next! calls)) {:state :delivered})
                 (let [model (next! models)]
                   (is (some #{"B"} (tree-seq coll? seq (:journal model))))
                   ((:reply model) {:text "replacement" :model "fixture" :stop-reason "Complete" :tool-calls []})))
               (next! idle))))
      (run (fn [{:keys [conn db]} svc]
             (is (and (.isEmpty calls) (.isEmpty models)))
             (is (= "replacement" (get-in (sessions/load-session db "s") [:state :turns 0 :answer])))
             (doseq [mode [:branch :regenerate]]
               (await! ((:fork! svc) "u" "s" {:turn-id 0 :round-id 1 :mode mode :session-id (name mode)})))
             (let [retry (next! models)]
               (is (some #{"B"} (tree-seq coll? seq (:journal retry))))
               (is (not-any? #{"replacement"} (tree-seq coll? seq (:journal retry))))
               ((:reply retry) {:text "alternate" :model "fixture" :stop-reason "Complete" :tool-calls []}))
             (next! idle)
             (is (= (mapv :message/id (session/messages @conn "u" "s"))
                    (mapv :message/copied-from (session/messages @conn "u" "branch"))))
             ((:delete! svc) "u" "s")
             (is (nil? (sessions/load-session db "s")))
             (is (= ["replacement" "alternate"]
                    (mapv #(get-in (sessions/load-session db %) [:state :turns 0 :answer]) ["branch" "regenerate"])))
             (is (= "A" (get-in (runner/delivery @conn key) [:result :output])))
             (is (thrown? Exception ((:create! svc) "s" {:user-id "u"})))
             (is (thrown? Exception (sessions/commit! db "s" {:kind :loop/waiting})))))
      (finally (doseq [f (reverse (file-seq root))] (io/delete-file f))))))

(deftest frozen-model-selection-and-repaired-credential
  (let [root (.toFile (Files/createTempDirectory "agent-models" (make-array java.nio.file.attribute.FileAttribute 0)))
        provider {:name "test" :protocol :openai-responses :base-url "https://example.invalid"}
        spec {:name "first" :remote-model "m" :context-window 8192 :max-output-tokens 1024 :supports-images true}]
    (try
      (let [{:keys [models conn shutdown!]} (candidate/open! {:target root})
            frozen (try
                     (d/transact! conn [{:user/id "u" :user/active? true} {:user/id "other" :user/active? true}])
                     (is (thrown? Exception (model/create-provider! models "u" provider "secret" {})))
                     (is (empty? (model/list-providers models "u")))
                     (let [p (model/create-provider! models "u" provider "secret" spec)
                           mid (:id (first (:models p))) config (model/resolve-config models "u" mid nil)]
                       (is (not-any? #{"secret"} (tree-seq coll? seq [p config])))
                       (is (thrown? Exception (model/current-credential models "other" (:id p))))
                       (model/delete-provider! models "u" (:id p)) config)
                     (finally (shutdown!)))
            {reopened :models close! :shutdown!} (candidate/open! {:target root})]
        (try
          (is (thrown? Exception (model/current-credential reopened "u" (:provider-id frozen))))
          (model/set-credential! reopened "u" (:provider-id frozen) "rotated")
          (is (= "rotated" (model/current-credential reopened "u" (:provider-id frozen))))
          (is (empty? (model/list-models reopened "u")))
          (is (thrown? Exception (model/resolve-config reopened "u" (:model-id frozen) nil)))
          (finally (close!))))
      (finally (doseq [f (reverse (file-seq root))] (io/delete-file f))))))

(deftest recovery-never-uses-a-directory-as-pairing
  (let [root (.toFile (Files/createTempDirectory "agent-revoke" (make-array java.nio.file.attribute.FileAttribute 0)))
        {:keys [conn db shutdown!]} (candidate/open! {:target root}) key ["s" 0 0 "a"]
        request {:session-id "s" :runner-id "r" :workdir "/tmp" :call {:id "a"}}]
    (try
      (d/transact! conn [{:db/id "u" :user/id "u" :user/active? true}
                         {:db/id "r" :runner/id "r" :runner/paired-user "u" :runner/owner "u" :runner/directories ["/tmp"]}
                         {:thread/id "s" :thread/runner "r" :thread/owner "u"}
                         {:credential/id "device" :credential/user "u" :credential/runner "r" :credential/revoked? false}])
      (let [catalogue (deliveries/catalogue-service db (atom {})) host ((:for-user catalogue) "u")]
        (try (is (= ["/isolated"] (:directories ((:report! host) "r" {:directories ["/isolated"]}))))
             (finally ((:shutdown! catalogue)))))
      (deliveries/accept-delivery! db key request)
      (doseq [changes [[[:db/add [:credential/id "device"] :credential/revoked? true]]
                       [[:db/add [:credential/id "device"] :credential/revoked? false]
                        [:db/retract [:runner/id "r"] :runner/paired-user]]]]
        (d/transact! conn changes)
        (let [sent (atom []) service (deliveries/delivery-service db (atom {"r" {:credential-id "device" :request-task #(m/sp (swap! sent conj %))}}))]
        (try
          (is (= :delivery_not_authorized (:code (ex-data (get @(:failures service) key)))))
          (is (empty? @sent))
          (is (= :pending (:phase (runner/delivery @conn key))))
          (finally ((:shutdown! service))))))
      (finally (shutdown!) (doseq [f (reverse (file-seq root))] (io/delete-file f))))))

(deftest cancelled-call-keeps-unknown-delivery-separate-from-the-journal
  (let [root (.toFile (Files/createTempDirectory "agent-cancel" (make-array java.nio.file.attribute.FileAttribute 0)))
        {:keys [db conn shutdown!]} (candidate/open! {:target root})
        issued (promise) reply (m/dfv)
        svc (sessions/service db (fn [_ _] {:round-task (fn [_ _] (m/sp {:text "" :stop-reason "ToolUse"
                                      :tool-calls [{:id "x" :name "read_file" :args {}}]}))})
              {:runners (atom {"r" {:credential-id "cred" :request-task (fn [msg] (m/sp (deliver issued msg) (m/? reply)))}})})]
    (try
      (d/transact! conn [{:db/id "u" :user/id "u" :user/active? true}
                         {:db/id "r" :runner/id "r" :runner/paired-user "u"}
                         {:credential/id "cred" :credential/user "u" :credential/runner "r" :credential/revoked? false}])
      ((:create! svc) "s" {:user-id "u" :runner-id "r" :workdir "/tmp"})
      ((:create! svc) "from" {:user-id "u"})
      (await! ((:send-message! svc) {:kind :agent :user-id "u" :from-thread "from" :session-id "s" :text "start"}))
      (is (= :execute (:op (deref issued 3000 nil))))
      (is (= :cancelled (:status (await! ((:cancel-turn! svc) "s" 0)))))
      (reply {:state :delivered})
      (let [saved (sessions/load-session db "s") delivery (runner/delivery @conn (:key (deref issued 3000 nil)))]
        (is (= :dispatched (get-in saved [:state :turns 0 :cancellation :unresolved-tools "x"])))
        (is (= :done (:phase delivery)))
        (is (= "execution_interrupted" (get-in delivery [:result :code])))
        (is (empty? (d/datoms @conn :ave :result/call))))
      (finally ((:shutdown! svc)) (shutdown!) (doseq [f (reverse (file-seq root))] (io/delete-file f))))))

(deftest external-recovery-resumes-cursor-and-keeps-thinking-private
  (let [root (.toFile (Files/createTempDirectory "agent-external" (make-array java.nio.file.attribute.FileAttribute 0)))
        requests (LinkedBlockingQueue.)
        dispatch (fn [op params]
                   (m/sp (let [reply (m/dfv)] (.add requests [op params reply]) (m/? reply))))
        next! #(or (.poll requests 3 TimeUnit/SECONDS) (throw (ex-info "Expected external request" {})))
        run (fn [f]
              (let [{:keys [db conn search shutdown!]} (candidate/open! {:target root})]
                (try
                  (let [svc (sessions/service db (fn [_ _] {:external-dispatch! dispatch :recover-external? true}))]
                    (try (f svc conn db search) (finally ((:shutdown! svc)))))
                  (finally (shutdown!)))))]
    (try
      (run (fn [svc conn _ _]
             (d/transact! conn [{:user/id "u" :user/active? true}])
             ((:create! svc) "e" {:user-id "u"})
             (((:send-message! svc) {:kind :human :session-id "e" :message {:text "question"}}) identity identity)
             (let [[op _ reply] (next!)] (is (= :agent-start-recoverable op)) (reply {:state :ok}))
             ((last (next!)) {:events [{:sequence 1 :item {:kind "session.bound" :conversation_id "remote"}}
                                       {:sequence 2 :item {:kind "item.final" :item_id "thought" :role "thinking" :text "private"}}]})
             (is (= 2 (:after (second (next!)))))))
      (run (fn [_ _ db search]
             (let [[op params reply] (next!)]
               (is (= [:agent-execution-poll 2] [op (:after params)]))
               (reply {:events [{:sequence 3 :item {:kind "item.final" :item_id "answer" :text "visible"}}
                                {:sequence 4 :item {:kind "execution.ended" :status "completed"}}]}))
             (let [saved (sessions/load-session db "e")]
               (is (= "remote" (:external-conversation-id saved)))
               (is (= :completed (get-in saved [:state :turns 0 :status])))
               (is (= "private" (get-in saved [:state :turns 0 :external-items "thought" :text])))
               (is (empty? (:rows (search "u" {:query "private"}))))
               (is (= 1 (count (:rows (search "u" {:query "visible"}))))))))
      (finally (doseq [f (reverse (file-seq root))] (io/delete-file f))))))

(deftest agent-trigger-rechecks-the-live-directory
  (let [root (.toFile (Files/createTempDirectory "agent-tools" (make-array java.nio.file.attribute.FileAttribute 0)))
        {:keys [db conn agent-directory agent-trigger! advance-triggers! shutdown!]} (candidate/open! {:target root})
        svc (sessions/service db (fn [_ _] {:round-task (fn [_ _] m/never)}))
        input {:name "watch" :prompt "check" :tool_ids ["create_trigger" "list_triggers"]}]
    (try
      (d/transact! conn [{:user/id "u" :user/active? true} {:user/id "v" :user/active? true}])
      (let [id (:id ((:create! agent-directory) "u" input))
            config {:user-id "u" :agent-definition ((:resolve! agent-directory) "u" id)}
            tools (trigger-tools/tasks {:agent! (partial agent-trigger! 1000)} "s" config)
            create #(await! ((tools "create_trigger") {:turn 0 :round 0}
                             {:id "a" :args {"kind" "interval" "seconds" 1 "instruction" "check"}}))]
        (is (thrown? Exception ((:resolve! agent-directory) "v" id)))
        ((:create! svc) "s" {:user-id "u" :agent-id id :config config})
        (is (thrown-with-msg? Exception #"Agent in use" ((:delete! agent-directory) "u" id)))
        (let [receipt (create)]
          (is (= receipt (create)))
          (advance-triggers! 2000 :tick)
          (is (= [(:id receipt)] (mapv #(get-in % [:message :source :id]) (inbox/pending @conn "s"))))
          ((:update! agent-directory) "u" id (assoc input :tool_ids ["list_triggers"]))
          (is (thrown-with-msg? Exception #"trigger_revoked" (create)))
          (advance-triggers! 3000 :tick)
          (is (= 1 (count (inbox/pending @conn "s"))))
          (is (= [:failed "trigger_revoked"]
                 ((juxt :status :error) (first (:rows (await! ((tools "list_triggers") {} {})))))))))
      (finally ((:shutdown! svc)) (shutdown!) (doseq [f (reverse (file-seq root))] (io/delete-file f))))))

(deftest truncated-trigger-call-has-a-new-receipt
  (let [root (.toFile (Files/createTempDirectory "trigger-reuse" (make-array java.nio.file.attribute.FileAttribute 0)))
        {:keys [conn start-synthetic! agent-directory agent-trigger! shutdown!]} (candidate/open! {:target root})
        idle (LinkedBlockingQueue.) rounds (atom 0) receipts (atom [])]
    (try
      (d/transact! conn [{:user/id "u" :user/active? true}])
      (let [id (:id ((:create! agent-directory) "u" {:name "watch" :prompt "check" :tool_ids ["create_trigger"]}))
            config {:user-id "u" :context-window 8192 :max-output-tokens 1024
                    :agent-definition ((:resolve! agent-directory) "u" id)}
            tool (get (trigger-tools/tasks {:agent! (partial agent-trigger! 1000)} "s" config) "create_trigger")
            call {:id "a" :name "create_trigger" :args {"kind" "interval" "seconds" 60 "instruction" "check"}}
            svc (start-synthetic!
                  (fn [_ _]
                    {:report-loop-failure! (fn [_ e] (.offer idle e))
                     :report-round-failure! (fn [report] (.offer idle (ex-info "Round failed" report)))
                     :round-task (fn [_ _] (m/sp (if (odd? (swap! rounds inc))
                                                   {:text "" :model "fixture" :stop-reason "ToolUse" :tool-calls [call]}
                                                   {:text "ok" :model "fixture" :stop-reason "Complete" :tool-calls []})))
                     :tool-task (fn [ctx c] (m/sp (let [receipt (m/? (tool ctx c))]
                                                   (swap! receipts conj (:id receipt))
                                                   (pr-str receipt))))})
                  {:on-commit-error! (fn [_ e] (.offer idle e))
                   :on-committed! (fn [_ event] (.offer idle (:kind event)))})
            issue #(do (await! ((:send-message! svc) {:kind :human :session-id "s" :message {:text "go"}}))
                       (loop [seen []] (let [event (.poll idle 3 TimeUnit/SECONDS)]
                                         (cond (instance? Throwable event) (throw event)
                                               (nil? event) (throw (ex-info "No completion" {:events seen :rounds @rounds :receipts @receipts}))
                                               (not= :turn/completed event) (recur (conj seen event)))))
                       (is (= :loop/waiting (.poll idle 3 TimeUnit/SECONDS))))]
        ((:create! svc) "s" {:user-id "u" :agent-id id :config config})
        (issue)
        ((:truncate! svc) "u" "s" 0)
        (is (thrown-with-msg? Exception #"stale_writer" (await! (tool {:turn 0 :round 0} call))))
        (issue)
        (is (= 2 (count (set @receipts))))
        (is (= (set @receipts) (set (map :v (d/datoms @conn :ave :trigger/id))))))
      (finally (shutdown!) (doseq [f (reverse (file-seq root))] (io/delete-file f))))))

(deftest synthetic-host-wakes-after-committed-trigger
  (let [root (.toFile (Files/createTempDirectory "trigger-wake" (make-array java.nio.file.attribute.FileAttribute 0)))
        {:keys [conn start-synthetic! item-command! trigger-command! advance-triggers! shutdown! search]}
        (candidate/open! {:target root})
        idle (LinkedBlockingQueue.)
        start #(start-synthetic!
                 (fn [_ _] {:round-task (fn [_ _] (m/sp {:text "observed" :model "fixture" :stop-reason "Complete" :tool-calls []}))})
                 {:on-commit-error! (fn [_ e] (.offer idle e))
                  :on-committed! (fn [_ event] (when (= :loop/waiting (:kind event)) (.offer idle :idle)))})]
    (try
      (d/transact! conn [{:user/id "u" :user/active? true}])
      (let [svc (start)
            item (:item (item-command! "u" 0 {:op "create" :request "1" :title "test" :description "" :labels []}))
            create #(trigger-command! "u" 0 (merge {:op "create" :thread "s" :instruction "check"} %))]
        (is (thrown? Exception (start)))
        ((:create! svc) "s" {:user-id "u"})
        (create {:kind "item_closed" :target item :request "close"})
        (create {:kind "interval" :seconds 2 :request "clock"})
        (item-command! "u" 1 {:op "close" :request "2" :item item})
        (is (= :idle (.poll idle 3 TimeUnit/SECONDS)))
        (advance-triggers! 2000 :tick)
        (is (= :idle (.poll idle 3 TimeUnit/SECONDS)))
        (is (empty? (inbox/pending @conn "s")))
        (is (= 2 (count (set (get-in (search "u" {:query "observed"}) [:rows 0 :messages]))))))
      (finally (shutdown!) (doseq [f (reverse (file-seq root))] (io/delete-file f))))))

(deftest trigger-delivery-respects-receipts-archive-and-manual-pause
  (let [root (.toFile (Files/createTempDirectory "agent-trigger" (make-array java.nio.file.attribute.FileAttribute 0)))
        {:keys [db conn trigger-command! item-command! advance-triggers! shutdown!]} (candidate/open! {:target root})
        svc (sessions/service db (fn [_ _] {:round-task (fn [_ _] m/never)}) {:clock (constantly 1000)})
        pending #(mapv (fn [m] (get-in m [:message :source :id])) (inbox/pending @conn "s"))
        command #(trigger-command! "u" 1000 %)
        create #(command (merge {:op "create" :thread "s" :instruction "check"} %))]
    (try
      (d/transact! conn [{:user/id "u" :user/active? true}])
      ((:create! svc) "s" {:user-id "u"})
      (let [item (:item (item-command! "u" 0 {:op "create" :request "1" :title "test" :description "" :labels []}))
            close {:op "close" :request "2" :item item}
            request {:request "watch" :kind "item_closed" :target item}
            watched (:id (create request))
            timer (:id (create {:request "clock" :kind "interval" :seconds 2}))]
        (is (= watched (:id (create request))))
        (command {:op "pause" :id timer})
        ((:archive! svc) "u" "s" true)
        (item-command! "u" 1 close)
        (is (empty? (pending)))
        ((:archive! svc) "u" "s" false)
        (item-command! "u" 2 close)
        (advance-triggers! 5000 :tick)
        (is (= [watched] (pending)))
        (command {:op "resume" :id timer})
        (advance-triggers! 8000 :recover)
        (advance-triggers! 9999 :tick)
        (is (= [watched] (pending)))
        (advance-triggers! 10000 :tick)
        (advance-triggers! 10000 :tick)
        (is (= [watched timer] (pending)))
        (d/transact! conn [{:bot/id "bot" :bot/owner [:user/id "u"]}])
        (doseq [kind [:private :sandbox]]
          ((:create! svc) (name kind) {:user-id "u" :hidden? (= kind :private) :config {:collaboration {:kind kind :bot "bot"}}}))
        (let [watch (assoc request :thread "private" :kind "item_commented")
              trigger (:id (create watch))]
          ((:delete! svc) "u" "private")
          (is (nil? (d/entid @conn [:trigger/id trigger])))
          (is (= :closed (:item/status (d/entity @conn [:item/id item])))))
        (d/transact! conn [{:sandbox/thread [:thread/id "sandbox"] :sandbox/machine "m"
                            :sandbox/owner [:user/id "u"] :sandbox/grant-id "before" :sandbox/provider "u" :sandbox/state :ready}
                           {:compute/scope-id "private:u" :compute/machine "m" :compute/generation "before" :compute/provider [:user/id "u"]}])
        (create {:thread "sandbox" :request "timer" :kind "interval" :seconds 12})
        (d/transact! conn [[:db/add [:compute/key ["private:u" "m"]] :compute/generation "after"]])
        (advance-triggers! 13000 :tick)
        (is (empty? (inbox/pending @conn "sandbox")))
        (d/transact! conn [[:db/add [:sandbox/thread (d/entid @conn [:thread/id "sandbox"])] :sandbox/grant-id "after"]
                           [:db/add [:thread/id "sandbox"] :thread/ever-shared? true]])
        (is (thrown-with-msg? Exception #"private_items_only" (create (assoc request :thread "sandbox"))))
        ((:create! svc) "dm" {:user-id "u" :hidden? true :config {:collaboration {:kind :private :bot "bot"}}})
        (let [id (:item (item-command! "u" 4 {:op "create" :request "dm" :title "task" :description "" :labels []}))
              tid (:id (create (assoc request :target id :thread "dm" :request "dm-watch")))]
          (dotimes [_ 2] (item-command! "u" 5 (assoc close :item id :request "dm-close")))
          (is (= :closed (:item/status (d/entity @conn [:item/id id]))))
          (is (= [tid] (mapv #(get-in % [:message :source :id]) (inbox/pending @conn "dm"))))))
      (finally ((:shutdown! svc)) (shutdown!) (doseq [f (reverse (file-seq root))] (io/delete-file f))))))

(deftest only-live-paired-credentials-survive-conversion
  (let [dir (.toFile (Files/createTempDirectory "agent-auth" (make-array java.nio.file.attribute.FileAttribute 0)))
        root (doto (io/file dir "source") .mkdir)
        work (doto (io/file dir "work") .mkdir)
        target (io/file work "candidate")]
    (try
      (let [s (old/open! {:db-path (str (io/file root "accounts.sqlite"))
                          :origin "http://127.0.0.1:8080" :clock (constantly 100)})
            admin (:user_id (old/bootstrap-admin! s "admin"))
            uid (:user_id (old/create-user! s admin {}))
            pair! (fn [rid]
                    (let [code (old/device-start! s rid)]
                      (old/device-approve! s uid (:user_code code))
                      (old/device-poll! s (:device_code code))))
            live (pair! "paired")
            revoked (pair! "paired")
            unpaired (pair! "catalogue-only")
            other (pair! "paired")
            stranger (:user_id (old/create-user! s admin {}))
            disabled (pair! "disabled")
            server (jdbc/get-datasource {:dbtype "sqlite" :dbname (str (io/file root "server.sqlite"))})]
        (.mkdir (io/file root "server-users"))
        (doseq [file ["runner_catalogue.sql" "sessions.sql" "items.sql" "agent_inbox.sql" "runner_deliveries.sql"
                      "session_tags.sql" "spaces.sql" "agent_definitions.sql" "inbox_triggers.sql"]]
          (sqlite/ensure-schema! server file))
        (media/service server)
        (preferences/service server)
        (graph-settings/service server nil)
        (let [models (jdbc/get-datasource {:dbtype "sqlite" :dbname (str (io/file root "models.sqlite"))})]
          (doseq [sql ["CREATE TABLE model_providers(id TEXT)" "CREATE TABLE user_models(id TEXT)"]]
            (jdbc/execute! models [sql])))
        (doseq [rid ["paired" "catalogue-only"]]
          (jdbc/execute! server ["INSERT INTO runner_catalogue VALUES (?,?,'Runner','[]')" rid uid]))
        (old/revoke! s admin :runner uid (:id revoked))
        (jdbc/execute! (:db s) ["DELETE FROM account_runners WHERE runner_id='catalogue-only'"])
        (jdbc/execute! (:db s) ["UPDATE account_credentials SET user_id=? WHERE id=?" stranger (:id other)])
        (jdbc/execute! (:db s) ["UPDATE account_runners SET user_id=? WHERE runner_id='disabled'" admin])
        (jdbc/execute! (:db s) ["UPDATE account_credentials SET user_id=? WHERE id=?" admin (:id disabled)])
        (jdbc/execute! (:db s) ["UPDATE account_users SET active=0 WHERE user_id=?" admin])
        (jdbc/execute! server ["CREATE TABLE unknown_future_data AS SELECT 1 AS value"])
        (let [failed (io/file dir "incomplete")]
          (is (thrown-with-msg? Exception #"Unmapped nonempty" (candidate/open! {:target failed :source-copy root})))
          (is (thrown-with-msg? Exception #"store version" (candidate/open! {:target failed}))))
        (jdbc/execute! server ["DELETE FROM unknown_future_data"])
        (doseq [[table values] [["turns" "'missing',0,'{}'"] ["rounds" "'missing',42,1,'{}'"]
                                ["session_executions" "1,'missing',0,0,0,'{}'"] ["tool_results" "'missing',0,0,'x','{}'"]]]
          (jdbc/execute! server [(str "INSERT INTO " table " VALUES(" values ")")])
          (let [failed (io/file dir table)]
            (is (thrown-with-msg? Exception #"Orphaned session history" (candidate/open! {:target failed :source-copy root})))
            (is (thrown-with-msg? Exception #"store version" (candidate/open! {:target failed}))))
          (jdbc/execute! server [(str "DELETE FROM " table)]))
        (jdbc/execute! server ["INSERT INTO sessions VALUES ('valid',?,'{}','{}')" uid])
        (jdbc/execute! server ["INSERT INTO session_summaries VALUES ('valid',?,?)" uid (pr-str {:id "valid"})])
        (jdbc/execute! server ["INSERT INTO turns VALUES ('valid',0,'{:status :running}')"])
        (jdbc/execute! server ["INSERT INTO session_executions VALUES (1,'valid',0,0,0,'{}')"])
        (upgrade/rehearse! root work
          (fn [copy dest] ((:shutdown! (candidate/open! {:target dest :source-copy copy})))))
        (let [{:keys [conn shutdown!]} (candidate/open! {:target target})]
          (try
            (is (= "valid" (-> (d/entity @conn [:execution/id 1]) :execution/turn :turn/thread :thread/id)))
            (is (= uid (:user_id (auth/runner-identity @conn (:token live)))))
            (doseq [credential [revoked unpaired other disabled]]
              (is (nil? (auth/runner-identity @conn (:token credential)))))
            (let [ticket (:handoff_ticket live)
                  login (auth/complete-handoff! conn ticket 200 10)]
              (is (= uid (:user_id (auth/browser-identity @conn (:token login) 209))))
              (is (nil? (auth/browser-identity @conn (:token login) 210)))
              (is (thrown? Exception (auth/complete-handoff! conn ticket 201 10))))
            (finally (shutdown!)))))
      (finally (doseq [f (reverse (file-seq dir))] (io/delete-file f))))))

(deftest search-through-browser-session-rechecks-space-membership
  (let [root (.toFile (Files/createTempDirectory "search-http" (make-array java.nio.file.attribute.FileAttribute 0)))
        origin "http://localhost:3465" now (atom 1)
        {:keys [conn handler shutdown! spaces] :as host}
        (candidate/open! {:target root :origin origin :clock #(deref now)
                          :encoder {:generation "v1" :token-count count :encode (constantly (repeat 384 1))}})
        login (fn [uid]
                (let [ticket (str (random-uuid))]
                  (d/transact! conn [{:db/id uid :user/id uid :user/active? true :user/role :user}
                                     {:grant/user uid :grant/kind :handoff :grant/expires-at 20
                                      :grant/token-hash (.encodeToString (java.util.Base64/getUrlEncoder)
                                                        (.digest (java.security.MessageDigest/getInstance "SHA-256")
                                                                 (.getBytes ticket "UTF-8")))}])
                  (:token (auth/complete-handoff! conn ticket 1 100))))
        post (fn [token uri data]
               (let [r (handler {:request-method :post :uri uri :body (json/write-str data)
                                 :headers {"origin" origin "cookie" (str "server-session=" token)
                                           "content-type" "application/json"}})]
                 (assoc (json/read-str (:body r) :key-fn keyword) :http (:status r))))
        search #(post %1 "/api/search" %2) command #(post %1 "/api/spaces/commands" %2)]
    (try
      (let [owner (login "owner") reader (login "reader")
            provider (model/create-provider! (:models host) "owner"
                       {:name "test" :protocol :openai-responses :base-url "https://example.invalid"} "secret"
                       {:name "first" :remote-model "m" :context-window 8192 :max-output-tokens 1024 :supports-images true})
            save {:op "save-bot" :settings {:name "helper" :model_id (get-in provider [:models 0 :id])
                                            :trigger "mentions" :prompt "local" :tool_ids []}}
            bot (:bot (command owner save))
            space (:space (command owner {:op "create-space" :title "Team"}))
            change #(command %1 (assoc %2 :space space))
            add {:op "add-member" :member "reader"}
            attach {:op "attach" :thread "t" :share_history true}
            query {:query "needle" :space space}]
        (is (string? bot))
        (is (= 404 (:http (command reader (assoc save :bot bot)))))
        (d/transact! conn [{:thread/id "dm" :thread/kind :private :thread/bot [:bot/id bot]
                            :thread/owner [:user/id "owner"] :thread/title "helper"}])
        (doseq [name ["renamed" "helper"]]
          (is (= bot (:bot (command owner (-> save (assoc :bot bot) (assoc-in [:settings :name] name))))))
          (is (= name (:thread/title (d/entity @conn [:thread/id "dm"])))))
        (d/transact! conn [{:db/id "t" :thread/id "t" :thread/owner [:user/id "owner"] :thread/kind :sandbox :thread/bot [:bot/id bot]}
                           {:sandbox/thread "t" :sandbox/owner [:user/id "owner"] :sandbox/state :ready}
                           {:db/id "turn" :turn/thread "t" :turn/number 3}
                           {:db/id "round" :round/turn "turn" :round/number 2}
                           {:message/id "answer" :message/thread "t" :message/turn "turn" :message/round "round"
                            :message/role :assistant :message/content "needle in text"}])
        (is (= 401 (:http (search "bad" query))))
        (is (= {:ready 0 :total 1} (:coverage (search owner {:query "needle"}))))
        (is (= 422 (:http (search reader (assoc query :user_id "owner")))))
        (is (:ok (change owner add)))
        (is (= 403 (:http (change reader add))))
        (is (:ok (change owner {:op "invite-bot" :bot bot})))
        (let [current-id #(:v (first (d/datoms @conn :ave :subscription/session-id)))
              sid (current-id)
              storage (get-in host [:db :sessions])
              previous (:metadata ((:metadata-for storage) "space:owner" sid))
              actor {:bot bot :space space :session sid :generation (:subscription/generation (d/entity @conn [:subscription/session-id sid]))}
              commit-old! #((:commit! storage) sid % 1 {:writer-generation (:generation actor)})
              png (java.io.ByteArrayOutputStream.)
              _ (javax.imageio.ImageIO/write (java.awt.image.BufferedImage. 3 3 java.awt.image.BufferedImage/TYPE_INT_RGB) "png" png)
              picture {:kind "bot" :target bot :op "set-avatar" :avatar (.encodeToString (java.util.Base64/getEncoder) (.toByteArray png))}
              read-avatar (fn [token] (handler {:request-method :get :headers {"cookie" (str "server-session=" token)}
                                                :uri (str "/api/spaces/avatars/" (:v (first (d/datoms @conn :ave :avatar/version))))}))
              sent {:query "message" :sent true}]
          (is (:ok (post owner "/api/spaces/avatars" picture)))
          (is (= 404 (:http (post reader "/api/spaces/avatars" picture))))
          (let [image (read-avatar reader)]
            (is (= "image/webp" (get-in image [:headers "Content-Type"])))
            (is (= 3 (.getWidth (javax.imageio.ImageIO/read ^java.io.InputStream (:body image))))))
          (is (= 1 (:seq (change reader {:op "post" :body "message"}))))
          (is (empty? (inbox/pending @conn sid)))
          (is (= 2 (:seq (change reader {:op "post" :body "@helper message" :author "owner"}))))
          (is (= ["[human reader, #2] @helper message"] (mapv #(get-in % [:message :text]) (inbox/pending @conn sid))))
          (is (= [sid] (sessions/recoverable-ids (:db host))))
          (commit-old! {:kind :turn/started :turn 0 :messages (mapv :message (inbox/pending @conn sid))})
          (commit-old! {:kind :round/started :turn 0 :round 0})
          (commit-old! {:kind :round/completed :turn 0 :round 0
                        :result {:text "" :model "fixture" :stop-reason "ToolUse"
                                 :tool-calls [{:id "pending" :name "space_post" :args {"text" "old"}}]}})
          (is (:ok (change owner {:op "remove-bot" :bot bot})))
          (is (empty? (sessions/recoverable-ids (:db host))))
          (is (= 200 (:status (read-avatar owner))))
          (is (= 404 (:status (read-avatar reader))))
          (is (:ok (change owner {:op "invite-bot" :bot bot})))
          (is (not= sid (current-id)))
          (is (thrown? Exception ((:resolve-conversation! host) previous)))
          (is (thrown? Exception (commit-old! {:kind :tool/completed :turn 0 :round 0 :id "pending" :output "late"})))
          (is (thrown? Exception ((:publish! spaces) actor "old")))
          (is (empty? (inbox/pending @conn sid)))
          (is (= 3 (:seq (change reader {:op "post" :body "@helper current"}))))
          (is (:ok (change owner {:op "invite-bot" :bot bot})))
          (is (= [(current-id)] (sessions/recoverable-ids (:db host))))
          (let [idle (LinkedBlockingQueue.) journals (atom [])
                svc ((:start-synthetic! host)
                      (fn [_ _] {:report-loop-failure! (fn [_ e] (.offer idle e))
                                 :round-task (fn [journal _]
                                               (m/sp (swap! journals conj journal)
                                                     {:text "not a public reply" :model "fixture" :stop-reason "Complete" :tool-calls []}))})
                      {:on-commit-error! (fn [_ e] (.offer idle e))
                       :on-committed! (fn [_ event] (when (= :loop/waiting (:kind event)) (.offer idle :idle)))})]
            (is (empty? @(:recovery-errors svc)))
            (is (= :idle (.poll idle 3 TimeUnit/SECONDS)))
            (is (= 1 (count @journals)))
            (is (some #{"[human reader, #3] @helper current"} (tree-seq coll? seq @journals)))
            (is (= 4 (:seq (change reader {:op "post" :body "@helper online"}))))
            (is (= :idle (.poll idle 3 TimeUnit/SECONDS)))
            (is (= 2 (count @journals)))
            (is (not (some #{"[human reader, #2] @helper message"} (tree-seq coll? seq @journals))))
            (is (= ["pending"] (mapv :v (d/datoms @conn :ave :call/id))))
            (is (empty? (d/datoms @conn :ave :result/call)))
            (let [current (assoc actor :session (current-id) :generation (:subscription/generation (d/entity @conn [:subscription/session-id (current-id)])))]
              (is (= {:seq 5} ((:publish! spaces) current "@helper published")))
              (is (= [5] (mapv :id (:rows (search reader {:query "published"}))))))
            (is (empty? (sessions/recoverable-ids (:db host))))
            (is (empty? (:rows (search owner {:query "not a public reply"})))))
          (is (nil? (get (session/summaries @conn "owner") sid)))
          (is (= #{1 2} (set (map :id (:rows (search reader sent))))))
          (is (empty? (:rows (search owner sent)))))
        (is (= 422 (:http (change owner (dissoc attach :share_history)))))
        (is (:ok (change owner attach)))
        (let [page (search reader query) locate (assoc query :revision (:revision page) :locate {:id "t" :message "answer"})]
          (is (= "stale" (:status (search (login "reader") locate))))
          (is (= ["answer"] (mapv :message (:rows page))))
          (is (= "t/3/2/assistant" (get-in (search reader locate) [:preview :row])))
          (let [full (update locate :locate assoc :type "thread" :full true)
                detail (:preview (search reader full))]
            (is (= ["needle in text"] (mapv :text (:conversation detail))))
            (is (nil? (:title detail)))
            (is (= "unavailable" (:status (search reader (assoc-in full [:locate :message] "missing"))))))
          (let [delayed (candidate-http/handler conn
                          (fn [uid opts]
                            (let [result ((:search host) uid opts)]
                              (when-not (:revision opts)
                                (is (= ["answer"] (mapv :message (:rows result))))
                                (is (:ok (change reader {:op "remove-member" :member "reader"}))))
                              result)) spaces origin #(deref now))]
            (is (= "stale" (:status (search owner locate))))
            (let [reply (json/read-str (:body (delayed {:request-method :post :uri "/api/search" :body (json/write-str query)
                                                       :headers {"origin" origin "cookie" (str "server-session=" reader)
                                                                 "content-type" "application/json"}})))]
              (is (empty? (get reply "rows")))
              (is (nil? (get reply "coverage")))))
          (is (= {:http 200 :status "unavailable"} (search reader locate)))
          (is (:ok (change owner add)))
          (is (= {:http 200 :status "unavailable"} (search reader locate)))
          (is (:ok (change owner {:op "detach" :thread "t"})))
          (is (empty? (:rows (search reader query))))
          (is (:ok (change owner attach)))
          (is (:ok (change owner {:op "remove-bot" :bot bot})))
          (is (empty? (:rows (search reader query))))
          (is (= ["answer"] (mapv :message (:rows (search owner {:query "needle"})))))
          (reset! now 101)
          (is (= 401 (:http (search reader query))))))
      (finally (shutdown!) (doseq [f (reverse (file-seq root))] (io/delete-file f))))))

(deftest stable-search-slots-and-current-access
  (let [root (.toFile (Files/createTempDirectory "search-window" (make-array java.nio.file.attribute.FileAttribute 0)))
        {:keys [conn db search shutdown!]} (candidate/open! {:target root})
        query {:query "needle" :mode :tab :limit 1}
        run #(search "u" %)]
    (try
      (d/transact! conn (into [{:db/id "u" :user/id "u" :user/active? true}]
                              (for [id ["a" "b"]]
                                {:thread/id id :thread/owner "u" :thread/title "needle" :thread/kind :personal
                                 :thread/control {:state {:status :waiting}}})))
      (let [{:keys [revision next rows]} (run query) ticket (assoc query :revision revision)]
        (is (= ["a"] (mapv :id rows)))
        ((get-in db [:sessions :delete!]) "u" "a" {})
        (is (= ["b"] (mapv :id (:rows (run (assoc ticket :offset next))))))
        (is (empty? (:rows (run ticket))))
        (is (= :unavailable (:status (run (assoc ticket :locate {:id "a" :type "thread" :full true})))))
        (dotimes [_ 40] (run query))
        (is (= :stale (:status (run ticket)))))
      (d/transact! conn [{:db/id "original" :thread/id "original" :thread/owner [:user/id "u"] :thread/kind :personal
                          :thread/control {:state {:status :waiting}}}
                         {:message/id "m" :message/thread "original" :message/role :user :message/content "needle inherited"}
                         {:message/id "copy" :message/thread [:thread/id "b"] :message/role :user
                          :message/content "needle inherited" :message/origin "m"}])
      (let [{:keys [revision next rows]} (run query) more #(run (assoc query :revision revision :offset next))]
        (is (= ["b"] (mapv :id rows)))
        (is (= ["original"] (mapv :id (:rows (more)))))
        ((get-in db [:sessions :delete!]) "u" "original" {})
        (is (= ["b"] (mapv :id (into rows (:rows (more))))))
        (is (= ["copy"] (get-in (run query) [:rows 0 :messages]))))
      (d/transact! conn [{:concept/id "term" :concept/owner [:user/id "u"] :concept/name "needle"}
                         {:db/id "s" :space/id "s"} {:db/id "r" :space/id "r"}
                         {:membership/user [:user/id "u"] :membership/space "s" :membership/generation "g1"}
                         {:membership/user [:user/id "u"] :membership/space "r" :membership/generation "g2"}
                         {:post/space "s" :post/seq 1 :post/body "needle"}
                         {:post/space "r" :post/seq 2 :post/body "needle"}])
      (d/transact! conn [{:user/id "v" :user/active? true}])
      (doseq [room ["s" "r"]]
        (d/transact! conn [{:db/id "t" :thread/id room :thread/kind :sandbox :thread/owner [:user/id "v"]}
                           {:link/space [:space/id room] :link/thread "t" :link/generation room}
                           {:message/id room :message/thread "t" :message/role :user :message/content "needle copy"
                            :message/origin "r"}]))
      (let [page (run (dissoc query :limit)) ticket (assoc query :revision (:revision page) :limit 30)
            preview #(run (assoc ticket :locate %))]
        (is (= #{"b" "term" 1 2 "r"} (set (map :id (:rows page)))))
        (is (= ["s"] (mapv :id (mapcat :locations (:rows page)))))
        (d/transact! conn [[:db/retractEntity [:membership/key [(d/entid @conn [:space/id "s"]) (d/entid @conn [:user/id "u"])]]]])
        (is (= #{"b" "term" 2 "r"} (set (map :id (:rows (run ticket))))))
        (is (empty? (mapcat :locations (:rows (run ticket)))))
        (is (= :unavailable (:status (preview {:id "s" :message "s"}))))
        (is (= "needle copy" (get-in (preview {:id "r" :message "r"}) [:preview :text])))
        (is (= :ready (:status (preview {:type "concept" :id "term"}))))
        (is (= :ready (:status (preview {:type "post" :space "r" :id 2}))))
        (is (= :unavailable (:status (preview {:type "post" :space "s" :id 1})))))
      (finally (shutdown!) (doseq [f (reverse (file-seq root))] (io/delete-file f))))))

(deftest personal-knowledge-batches
  (let [root (.toFile (Files/createTempDirectory "knowledge" (make-array java.nio.file.attribute.FileAttribute 0)))
        {:keys [conn edit-graph! search shutdown!]} (candidate/open! {:target root})
        save (fn [kind id] {:op :save :kind kind :id id :title id :statement (str "claim " id) :revision 0})
        edit #(edit-graph! "u" 1 %) hits #(mapv :type (:rows (search %1 {:query %2})))
        link {:op :link :relation :is-a :id "both" :target "parent"}]
    (try
      (d/transact! conn [{:user/id "u" :user/active? true} {:user/id "v" :user/active? true}])
      (edit-graph! "v" 1 [(save :concept "both") (save :concept "foreign")])
      (edit [(save :concept "both") (save :concept "parent") (save :proposition "both")
             (save :proposition "second") (save :proposition "result") link
             {:op :link :relation :about :id "both" :target "both"}
             {:op :wording :kind :concept :id "both" :relation :alias :text "alternate"}
             {:op :derive :premises ["second" "both"] :conclusion "result"}])
      (is (= #{:concept :proposition} (set (hits "u" "both"))))
      (is (= [:concept] (hits "v" "both")))
      (is (= [:concept] (hits "u" "alternate")))
      (let [opts {:query "both"} token (:revision (search "u" opts))
            fields #(get-in (search "u" (assoc opts :revision token :locate {:type % :id "both"})) [:preview :fields])]
        (is (= #{"alternate" "parent" "both"} (set (map :text (fields "concept")))))
        (edit [{:op :wording :kind :concept :id "both" :relation :alias :text "newalias"}])
        (is (= [:concept] (hits "u" "newalias")))
        (is (= #{"alternate" "newalias" "parent" "both"} (set (map :text (fields "concept")))))
        (let [props (fields "proposition")
              chain (some #(when (= :derivation (:field %)) %) props)
              follow #(search "u" (assoc opts :revision token :locate {:type "proposition" :id % :full true}))]
          (is (= #{"claim both" "both" "both + second → result"} (set (map :text props))))
          (is (= ["both" "second"] (mapv :id (:premises chain))))
          (is (= "result" (get-in (follow (get-in chain [:conclusion :id])) [:preview :title])))
          (edit-graph! "v" 1 [(save :proposition "private")])
          (is (= :unavailable (:status (follow "private"))))))
      (is (thrown? Exception (edit [(assoc link :target "foreign")])))
      (is (thrown? Exception (edit [{:op :derive :premises ["result"] :conclusion "second"}])))
      (is (thrown? Exception (edit [(save :concept "rollback") (assoc link :id "parent" :target "both")])))
      (is (empty? (hits "u" "rollback")))
      (let [revision (:revision (search "u" {:query "both"}))]
        (edit [(assoc link :id "parent" :target "both") (assoc link :op :unlink)])
        (is (= #{"alternate" "newalias" "both"}
               (set (map :text (get-in (search "u" {:query "both" :revision revision :locate {:type "concept" :id "both"}})
                                      [:preview :fields]))))))
      (edit [{:op :delete-concept :id "both" :revision 1}])
      (is (= [:proposition] (hits "u" "both")))
      (is (empty? (hits "u" "alternate")))
      (is (= [:concept] (hits "v" "both")))
      (finally (shutdown!) (doseq [f (reverse (file-seq root))] (io/delete-file f))))))

(deftest extraction-commits-coverage-with-evidence
  (let [root (.toFile (Files/createTempDirectory "extraction" (make-array java.nio.file.attribute.FileAttribute 0)))
        {:keys [conn extract! search shutdown!]} (candidate/open! {:target root})
        start #(extract! "u" 1 {:op :start :thread "t"})
        point {:id "one" :name "proof" :statement "statement" :aliases ["alternate"] :message-id "m"}
        finish #(extract! "u" 2 {:op :complete :run %1 :findings {:propositions %2 :chains []}})]
    (try
      (d/transact! conn [{:db/id "u" :user/id "u" :user/active? true}
                         {:db/id "t" :thread/id "t" :thread/owner "u" :thread/kind :personal}
                         {:message/id "m" :message/thread "t" :message/role :assistant :message/content "answer"}])
      (let [cancelled (:run (start))]
        (extract! "u" 2 {:op :cancel :run cancelled})
        (is (thrown? Exception (finish cancelled [point]))))
      (let [bad (:run (start))]
        (is (thrown? Exception (finish bad [point (assoc point :id "other" :message-id "foreign")])))
        (is (empty? (:rows (search "u" {:query "proof"}))))
        (extract! "u" 2 {:op :fail :run bad}))
      (let [retry (:run (start))]
        (is (= :completed (:status (finish retry [point]))))
        (is (= :already-covered (:status (start))))
        (let [owner (d/entid @conn [:user/id "u"]) id (get-in (search "u" {:query "alternate"}) [:rows 0 :id])
              sources #(mapv :message (get-in (search "u" {:query %}) [:rows 0 :sources]))]
          (d/transact! conn [{:db/id "n" :message/id "n" :message/thread [:thread/id "t"] :message/role :assistant :message/content "other"}
                             {:evidence/id "second" :evidence/proposition [:proposition/key [owner id]]
                              :evidence/source [:source/key [owner :chat "t"]] :evidence/message "n" :evidence/message-id "n"}])
          (is (= ["m"] (sources "alternate")))
          (is (= #{"m" "n"} (set (sources "proof"))))
          (let [ticket (fn [q] {:query q :revision (:revision (search "u" {:query q}))})
                canonical (ticket "proof") alias (ticket "alternate")]
            (d/transact! conn [[:db/retractEntity [:evidence/id "second"]]])
            (is (= ["m"] (mapv :message (get-in (search "u" canonical) [:rows 0 :sources]))))
            (is (= :ready (:status (search "u" alias)))))))
      (finally (shutdown!) (doseq [f (reverse (file-seq root))] (io/delete-file f))))))

(defn- check-shared-lease [removed-by]
  (let [root (.toFile (Files/createTempDirectory "lease" (make-array java.nio.file.attribute.FileAttribute 0)))
        live (atom #{}) offline (atom false) during-create (atom nil) now (atom 0)
        provider {:idle-ms 500 :available? (fn [uid machine] (and (= uid "provider") (= machine "m")))
                  :create! (fn [{:keys [thread]}] (swap! live conj thread) (when-let [f @during-create] (f)))
                  :sleep! #(swap! live disj (:thread %)) :resume! #(swap! live conj (:thread %))
                  :execute! (fn [row _ _] (get @live (:thread row)))
                  :destroy! (fn [row] (when @offline (throw (ex-info "offline" {}))) (swap! live disj (:thread row)))}
        open #(candidate/open! {:target root :sandbox provider :clock (fn [] @now)})
        actor {:session "s" :space "room" :bot "bot" :generation "g"}
        request {:owner "owner" :thread "a" :machine "m" :actor actor :task "first assignment"}
        other (assoc request :thread "b")]
    (try
      (let [{:keys [conn sandbox shutdown!]} (open)
            {:keys [grant! allocate! operate!]} sandbox
            grant #(grant! "provider" "room" "m" %)]
        (try
          (d/transact! conn [{:db/id "p" :user/id "provider" :user/active? true}
                             {:db/id "o" :user/id "owner" :user/active? true}
                             {:db/id "r" :space/id "room" :space/creator "p"}
                             {:membership/space "r" :membership/user "p" :membership/generation "p1"}
                             {:membership/space "r" :membership/user "o" :membership/generation "o1"}
                             {:db/id "bot" :bot/id "bot" :bot/owner "o"}
                             {:thread/id "s" :thread/kind :conversation :thread/bot "bot" :thread/hidden? true
                              :thread/metadata {:config {:collaboration (assoc actor :owner "owner")}}}
                             {:subscription/session-id "s" :subscription/space "r" :subscription/bot "bot" :subscription/generation "g"}
                             {:thread/id "a" :thread/kind :sandbox :thread/owner "o" :thread/bot "bot"}
                             {:thread/id "b" :thread/kind :sandbox :thread/owner "o" :thread/bot "bot"}])
          (is (thrown? Exception (allocate! request)))
          (grant 1)
          (is (thrown? Exception (allocate! (assoc-in request [:actor :generation] "old"))))
          (reset! during-create #(grant 0))
          (is (thrown? Exception (allocate! request)))
          (is (empty? @live))
          (is (empty? (inbox/pending @conn "a")))
          (reset! during-create nil)
          (grant 1)
          (is (= {:thread "a"} (allocate! request)))
          (is (= [["s" "first assignment"]]
                 (mapv (juxt #(get-in % [:message :source :thread-id]) #(get-in % [:message :text]))
                       (inbox/pending @conn "a"))))
          (is (thrown? Exception (allocate! other)))
          (is (thrown? Exception (operate! "provider" "a" :run {})))
          (reset! now 499)
          ((:sleep-idle! sandbox))
          (is (= #{"a"} @live))
          (reset! now 500)
          ((:sleep-idle! sandbox))
          (is (empty? @live))
          (is (= "a" (operate! "owner" "a" :run {})))
          (grant 0) (grant 1)
          (is (thrown? Exception (operate! "owner" "a" :run {})))
          (reset! offline true)
          (is (thrown? Exception (operate! "owner" "a" :release nil)))
          (finally (shutdown!))))
      (let [{:keys [sandbox spaces shutdown! db conn]} (open)]
        (try
          (reset! offline false)
          (is (thrown? Exception ((:allocate! sandbox) other)))
          ((:recover! sandbox))
          (is (empty? @live))
          (is (= {:thread "b"} ((:allocate! sandbox) other)))
          (d/transact! conn [[:db/add [:thread/id "b"] :thread/control {:state {:status :running}}]])
          (is (= ["b"] (sessions/recoverable-ids db)))
          (is (some? ((get-in db [:sessions :load]) "b" true nil)))
          ((:command! spaces) removed-by {:op :remove-member :space "room" :member "owner"})
          (is (thrown? Exception ((:operate! sandbox) "owner" "b" :run {})))
          ((:command! spaces) "provider" {:op :add-member :space "room" :member "owner"})
          (is (empty? (sessions/recoverable-ids db)))
          (is (nil? ((get-in db [:sessions :load]) "b" true nil)))
          (is (some? ((get-in db [:sessions :load]) "b" false nil)))
          (is (thrown? Exception ((:operate! sandbox) "owner" "b" :run {})))
          (is (= #{"b"} @live))
          ((:operate! sandbox) "owner" "b" :release nil)
          (is (empty? @live))
          (finally (shutdown!))))
      (finally (doseq [f (reverse (file-seq root))] (io/delete-file f))))))

(deftest shared-lease-survives-revoke-until-destruction-confirmed
  (check-shared-lease "provider")
  (check-shared-lease "owner"))

(deftest interrupted-extraction-retries-only-uncovered-messages
  (let [root (.toFile (Files/createTempDirectory "graph-retry" (make-array java.nio.file.attribute.FileAttribute 0)))
        open #(candidate/open! {:target root})
        {:keys [conn extract! shutdown!]} (open)]
    (try
      (let [old (try
                  (d/transact! conn [{:db/id "u" :user/id "u" :user/active? true}
                                     {:db/id "t" :thread/id "t" :thread/owner "u" :thread/kind :personal}
                                     {:message/id "m" :message/thread "t" :message/role :assistant :message/content "lesson"}])
                  (:run (extract! "u" 1 {:op :start :thread "t"}))
                  (finally (shutdown!)))
            {:keys [extract! extract-chat! shutdown! search]} (open)
            proposal {:text (json/write-str {:propositions [{:id "p1" :message_id "m" :name "proof" :statement "verified" :aliases []}]
                                             :chains []})}
            process #(extract-chat! "u" "t" {:extractor (constantly proposal) :auditor %})]
        (try
          (is (thrown? Exception (extract! "u" 2 {:op :complete :run old})))
          (is (= :audit_failed (:code (process (constantly {:text "invalid"})))))
          (is (empty? (:rows (search "u" {:query "verified"}))))
          (is (= {:status :completed :batches 1} (process (constantly {:text "{\"verdicts\":{}}"}))))
          (is (= "m" (get-in (search "u" {:query "verified"}) [:rows 0 :sources 0 :message])))
          (is (= :already-covered (:status (extract-chat! "u" "t" {}))))
          (finally (shutdown!))))
      (finally (doseq [f (reverse (file-seq root))] (io/delete-file f))))))

(deftest restart-between-receipt-turn-and-ack
  (let [root (.toFile (Files/createTempDirectory "agent-replay" (make-array java.nio.file.attribute.FileAttribute 0)))
        run (fn [f] (let [{:keys [shutdown!] :as host} (candidate/open! {:target root})]
                      (try (f host) (finally (shutdown!)))))
        key ["t" 0 1 "call"]
        request {:tool "local"}]
    (try
      (run (fn [{:keys [conn]}]
             (d/transact! conn [{:db/id "owner" :user/id "u" :user/active? true}
                                {:thread/id "t" :thread/owner "owner" :thread/kind :personal
                                 :thread/status :waiting :thread/activity-at 1
                                 :thread/control {:turn 0 :active? false :state {:status :waiting}}}])
             (inbox/admit-human! conn "u" "t" "a" {:text "first"})))
      (run (fn [{:keys [conn db]}]
             (let [batch (inbox/pending @conn "t")
                   summary #(get (sessions/summaries db "u") "t")
                   live (atom (summary))
                   start! (fn [items]
                            (sessions/commit! db "t" {:kind :turn/started :turn 0 :inbox-batch items
                                                      :messages (mapv :message items)}
                              {:clock (constantly 2)
                               :changed! (fn [uid patch] (when (= uid "u") (swap! live merge (get patch "t"))))}))]
               (is (= ["a"] (mapv :id batch)))
               (inbox/admit-human! conn "u" "t" "b" {:text "late"})
               (is (thrown? Exception (start! (rest (inbox/pending @conn "t")))))
               (is (= :waiting (:status @live)))
               (start! batch)
               (is (= :running (:status @live)))
               (is (= (summary) @live))
               (inbox/admit-human! conn "u" "t" "a" {:text "first"})
               (is (= :pending (:phase (runner/accept! conn key request)))))))
      (run (fn [{:keys [conn]}]
             (is (= ["b"] (mapv :id (inbox/pending @conn "t"))))
             (is (= #{["first"]} (d/q '[:find ?v :where [_ :message/content ?v]] @conn)))
             (is (thrown? Exception (runner/accept! conn key {:tool "other"})))
             (runner/settle! conn key {:ok true} true)))
      (run (fn [{:keys [conn]}]
             (is (= [:ack {:ok true}] ((juxt :phase :result) (runner/accept! conn key request))))
             (runner/acknowledged! conn key)))
      (run (fn [{:keys [conn]}]
             (is (= :done (:phase (runner/accept! conn key request))))
             (is (thrown? Exception (runner/settle! conn key {:ok false} false)))))
      (finally (doseq [f (reverse (file-seq root))] (io/delete-file f))))))

(deftest item-receipts-and-visible-comments
  (let [root (.toFile (Files/createTempDirectory "agent-items" (make-array java.nio.file.attribute.FileAttribute 0)))
        {:keys [conn item-command! search shutdown!]} (candidate/open! {:target root})
        create {:op "create" :title "title" :description "" :labels ["z" "a"] :request "1"}]
    (try
      (d/transact! conn [{:user/id "u" :user/active? true} {:user/id "v" :user/active? true}])
      (let [{:keys [item] :as receipt} (item-command! "u" 1 create)
            write #(item-command! "u" 2 (assoc % :item item))
            comment (:entry (write {:op "comment" :body "obsolete" :request "2"}))
            ask (:entry (write {:op "ask" :body "question" :request "3"}))]
        (is (= receipt (item-command! "u" 3 create)))
        (is (= ["z" "a"] (:item/labels (d/entity @conn [:item/id item]))))
        (is (thrown? Exception (item-command! "v" 3 {:op "close" :item item :request "4"})))
        (is (thrown? Exception (write {:op "close" :request "2"})))
        (is (= comment (:comment (first (:rows (search "u" {:query "obsolete"}))))))
        (let [edit {:op "edit-comment" :request "4" :version 1 :ref comment :body "current"}]
          (write edit)
          (is (thrown? Exception (write (assoc edit :request "5")))))
        (is (empty? (:rows (search "u" {:query "obsolete"}))))
        (is (= comment (:comment (first (:rows (search "u" {:query "current"}))))))
        (write {:op "close" :request "5"})
        (is (= :cancelled (:activity/question-state (d/entity @conn [:activity/id ask]))))
        (is (thrown? Exception (write {:op "answer" :body "late" :request "6" :ref ask}))))
      (finally (shutdown!) (doseq [f (reverse (file-seq root))] (io/delete-file f))))))

(deftest item-source-requires-the-original-call-result
  (let [root (.toFile (Files/createTempDirectory "agent-source" (make-array java.nio.file.attribute.FileAttribute 0)))
        {:keys [conn shutdown!]} (candidate/open! {:target root})]
    (try
      (d/transact! conn [{:db/id "u" :user/id "u" :user/active? true}
                         {:db/id "t" :thread/id "t" :thread/owner "u" :thread/kind :personal :thread/title "Research"}
                         {:db/id "turn" :turn/thread "t" :turn/number 3}
                         {:db/id "round" :round/turn "turn" :round/number 0}
                         {:call/round "round" :call/id "write" :call/name "item_write"}])
      (let [{:keys [item entry]} (items/agent! conn 1 "u" "t" {} "thread-7" [3 0 "write"]
                                               {:op "create" :title "title" :description "" :labels []})
            source #(-> (items/snapshot @conn "u" :items/detail {:id item}) :activity first :thread-ref)
            call (:e (first (d/datoms @conn :ave :call/id "write")))]
        (is (= "t" (:thread-id (source))))
        (is (nil? (:row-id (source))))
        (d/transact! conn [{:result/call call :result/output {:value {:entry entry}}}])
        (is (= {:thread-id "t" :title "Research" :handle "thread-7" :row-id "t/3/0/assistant/tool/write"} (source)))
        (d/transact! conn [{:db/id [:result/call call] :result/output {:value {:entry "other"}}}])
        (is (nil? (:row-id (source)))))
      (finally (shutdown!) (doseq [f (reverse (file-seq root))] (io/delete-file f))))))

(deftest literal-evidence-and-current-access
  (let [root (.toFile (Files/createTempDirectory "agent-search" (make-array java.nio.file.attribute.FileAttribute 0)))
        {:keys [conn search shutdown!]} (candidate/open! {:target root})
        lookup (fn [q & [opts]] (:rows (search "u" (assoc opts :query q))))]
    (try
      (d/transact! conn [{:db/id "u" :user/id "u" :user/active? true}
                         {:db/id "v" :user/id "v" :user/active? true}
                         {:db/id "t" :thread/id "t" :thread/owner "u" :thread/kind :personal :thread/title "open vs recursion"}
                         {:db/id "p" :proposition/owner "u" :proposition/id "1" :proposition/name "Recursion"
                          :proposition/statement "recursion again"}
                         {:concept/owner "u" :concept/id "1" :concept/name "无关"}
                         {:proposition/owner "v" :proposition/id "1" :proposition/name "Recursion"}
                         {:proposition/owner "u" :proposition/id "2" :proposition/statement "open recursion"}
                         {:proposition/owner "u" :proposition/id "3" :proposition/statement "解释 recursion"}
                         {:db/id "a" :proposition/owner "u" :proposition/id "4" :proposition/name "开放递归"}
                         {:db/id "b" :proposition/owner "u" :proposition/id "5" :proposition/name "递归模式"}
                         {:wording/id "a1" :wording/proposition "a" :wording/kind :alias :wording/text "Open Recursion"}
                         {:wording/id "b1" :wording/proposition "b" :wording/kind :alias :wording/text "recursion schemes"}
                         {:db/id "s" :source/id "s" :source/kind :chat :source/owner "u" :source/thread "t"}
                         {:db/id "m" :message/thread "t" :message/id "m" :message/role :assistant
                          :message/content "<think>secret</think>Open Recursion"}
                         {:db/id "n" :message/thread "t" :message/id "n" :message/role :user :message/content "递归 C++"}
                         {:evidence/id "1" :evidence/source "s" :evidence/message "m" :evidence/message-id "m" :evidence/proposition "p"}
                         {:evidence/id "2" :evidence/source "s" :evidence/message "n" :evidence/message-id "n" :evidence/proposition "p"}])
      (let [rows (lookup "recursion" {:types #{:proposition}})]
        (is (= ["1" "2" "3" "4" "5"] (sort (map :id rows))))
        (is (= #{"Open Recursion" "recursion schemes"} (set (map :text (filter #(= :alias (:field %)) rows)))))
        (is (= {"m" [[5 14]] "n" nil} (into {} (map (juxt :message :ranges)) (:sources (first rows))))))
      (is (= :title (:field (first (lookup "open recursion" {:mode :quick :types #{:thread}})))))
      (is (= :body (:field (first (lookup "open recursion" {:types #{:thread}})))))
      (is (= :body (:field (first (lookup "\"open recursion\"" {:mode :quick :types #{:thread}})))))
      (is (= ["n"] (:messages (first (lookup "递归 C++")))))
      (is (empty? (lookup "secret")))
      (is (empty? (lookup "open C++")))
      (is (empty? (lookup "C++" {:sent? true})))
      (d/transact! conn [{:db/id "room" :space/id "room"}
                         {:membership/user [:user/id "u"] :membership/space "room" :membership/generation "member1"}
                         {:post/space "room" :post/seq 7 :post/body "group-only"}])
      (doseq [id ["original" "copy1" "copy2" "independent"]]
        (d/transact! conn [{:db/id "work" :thread/id id :thread/kind :sandbox :thread/owner [:user/id "v"]}
                           {:link/space [:space/id "room"] :link/thread "work" :link/generation id}
                           {:message/id id :message/thread "work" :message/role :user :message/content "shared"
                            :message/origin (if (= id "independent") id "original")}]))
      (is (= #{"original" "independent"} (set (map :id (lookup "shared")))))
      (is (empty? (lookup "shared" {:mine? true})))
      (is (= 7 (:id (first (lookup "group-only")))))
      (let [page (search "u" {:query "shared" :limit 1})
            opts {:query "shared" :revision (:revision page)}
            preview (assoc opts :locate {:id "original" :message "original"})
            link [:link/thread (d/entid @conn [:thread/id "original"])]]
        (is (= 1 (:next page)))
        (d/transact! conn [[:db/add [:user/id "v"] :user/preferences {:lang "en"}]
                           {:thread/id "added" :thread/kind :personal :thread/title "shared" :thread/owner [:user/id "u"]}])
        (is (= 3 (count (lookup "shared"))))
        (is (= (:rows page) (:rows (search "u" (assoc opts :limit 1)))))
        (d/transact! conn [[:db/retractEntity [:thread/id "added"]]])
        (is (= 1 (count (:rows (search "u" (assoc opts :offset 1))))))
        (is (= "shared" (get-in (search "u" preview) [:preview :text])))
        (is (= {:status :stale} (search "v" preview)))
        (d/transact! conn [[:db/add link :link/generation "relinked"]])
        (is (= {:status :unavailable} (search "u" preview)))
        (is (= [] (:rows (search "u" (assoc opts :offset 1)))))
        (d/transact! conn [[:db/retractEntity link]]))
      (let [rows (lookup "shared")]
        (is (= #{"copy1" "independent"} (set (map :id rows))))
        (is (= ["copy2"] (map :id (mapcat :locations rows))))
        (is (not (.contains (pr-str rows) "original"))))
      (let [opts {:query "shared" :space "room"}
            old (assoc opts :revision (:revision (search "u" opts)) :locate {:id "copy1" :message "copy1"})]
        (d/transact! conn [[:db/retractEntity [:membership/key [(d/entid @conn [:space/id "room"])
                                                                (d/entid @conn [:user/id "u"])]]]])
        (is (= {:status :unavailable} (search "u" old)))
        (is (= [] (lookup "shared")))
        (is (= [] (lookup "group-only")))
        (d/transact! conn [{:membership/user [:user/id "u"] :membership/space [:space/id "room"]
                            :membership/generation "member2"}])
        (is (= {:status :unavailable} (search "u" old)))
        (is (= 2 (count (:rows (search "u" opts))))))
      (d/with-transaction [tx conn] (d/transact! tx [[:db/retractEntity [:message/id "n"]]]))
      (is (= [] (:rows (search "u" {:query "C++"}))))
      (finally (shutdown!) (doseq [f (reverse (file-seq root))] (io/delete-file f))))))
