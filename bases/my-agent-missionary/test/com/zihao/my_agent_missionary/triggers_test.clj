(ns com.zihao.my-agent-missionary.triggers-test
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is]]
            [com.zihao.agent-inbox.interface :as inbox]
            [com.zihao.agent-session.interface :as session]
            [com.zihao.my-agent-missionary.host-test :as fixture]
            [com.zihao.my-agent-missionary.service-test :refer [await!]]
            [com.zihao.my-agent-missionary.trigger-tools :as tools]
            [com.zihao.my-agent-missionary.triggers :as triggers]
            [missionary.core :as m]))

(defn- snapshot [host uid]
  (await! (m/reduce (fn [_ frame] (reduced frame)) nil
                    ((get-in host [:product :flow-for]) uid [:rf.scope/global :triggers/list {}]))))

(deftest durable-time-and-recovery
  (fixture/with-host
    (fn [{:keys [host uid dir]}]
      (let [db (session/open! (str dir "/server.sqlite"))
            now (atom 4000000000000) active (atom true)
            registry #(triggers/open! {:db db :clock (fn [] @now) :session-ref (atom nil)
                                       :active? (fn [_] @active)})
            service (registry) tick (:tick! service) command (:command! service)
            create #(-> (command uid (merge {:thread "timer" :op "create" :instruction "check" :request (str (random-uuid))} %)) :id)
            pending #(inbox/pending-for db "timer")
            row #(first (inbox/trigger-records db :id %))]
        ((get-in host [:sessions :create!]) "timer" {:user-id uid})
        (is (thrown? Exception (create {:kind "at" :at "2099-01-01T00:00"})))
        (is (thrown? Exception (create {:kind "interval" :seconds 0})))
        (let [once (create {:kind "at" :at (str (java.time.Instant/ofEpochMilli (+ 1000 @now)))})
              repeat-id (create {:kind "interval" :seconds 2})]
          (tick)
          (is (empty? (pending)))
          (swap! now + 1000) (tick) (tick)
          (is (= [:enqueue] (mapv :delivery (pending))))
          (is (= :completed (:status (row once))))
          (swap! now + 10000) ((:recover! (registry)))
          (is (= (+ 2000 @now) (:next-at (row repeat-id))))
          (is (= 1 (count (pending))))
          (swap! now + 2000) (tick)
          (is (= 2 (count (pending))))
          (reset! active false) (swap! now + 2000) (tick)
          (is (= :failed (:status (row repeat-id))))
          (reset! active true)
          (command uid {:op "resume" :id repeat-id})
          (command uid {:op "delete" :id repeat-id})
          (swap! now + 2000) (tick)
          (is (= 2 (count (pending)))))))))

(deftest subscriptions-and-ownership
  (let [journal (promise)]
    (fixture/with-host
      {:model-options-for (fn [_ _] {:round-task (fn [messages _] (deliver journal messages) m/never)})}
      (fn [{:keys [host uid token admin]}]
        (let [sessions (:sessions host)
              post #(fixture/request! host token :post "/api/triggers/commands" %)
              item! #((get-in host [:items :command!]) uid (assoc % :request (str (random-uuid))))
              ticket (:item (item! {:op "create" :title "Cost" :description "" :labels []}))
              ask #(-> (item! {:op "ask" :item ticket :body "Deploy?"}) :entry)
              answer #(item! {:op "answer" :item ticket :ref % :body "Yes"})
              first-q (ask) later (ask)
              create #(get-in (post {:op "create" :thread "router" :instruction "check" :request (str (random-uuid))
                                     :kind %1 :target %2}) [:body :id])
              row #(some (fn [r] (when (= % (:id r)) r)) (:rows (snapshot host uid)))
              archive #((:archive! sessions) uid "router" %)
              tasks (tools/tasks (:triggers host) "router" {:user-id uid :agent-definition {:id "router" :tools tools/definitions}})
              call #(await! ((tasks %1) {:turn 1 :round 1} {:id "x" :args %2}))]
          ((:create! sessions) "router" {:user-id uid :config {:user-id uid :context-window 100000 :max-output-tokens 10000}})
          (answer first-q)
          (let [args {"kind" "question_answered" "target" first-q "thread" "spoof" "instruction" "read"}
                id (:id (call "create_trigger" args))]
            (is (= id (:id (call "create_trigger" args))))
            (let [input (:text (last (deref journal 3000 [])))]
              (is (every? #(str/includes? (or input "") %) [id first-q ticket "read"])))
            (is (= ["router" :completed 1] ((juxt :thread :status :deliveries) (row id))))
            (is (empty? (:rows (snapshot host admin))))
            (is (= id (-> (call "list_triggers" {}) :rows first :id))))
          (let [q (create "question_answered" later) c (create "item_commented" ticket) close (create "item_closed" ticket)]
            (is (thrown? Exception (call "delete_trigger" {"id" c})))
            (post {:op "pause" :id close})
            (archive true) (answer later)
            (item! {:op "comment" :item ticket :body "old"})
            ((get-in host [:triggers :recover!]))
            (is (= 0 (:deliveries (row q))))
            (archive false)
            (is (= 1 (:deliveries (row q))))
            (is (= :paused (:status (row close))))
            ((get-in host [:items :agent!]) uid "router" nil "router" [1 2 "self"] {:op "comment" :item ticket :body "self"})
            (let [comment (:entry (item! {:op "comment" :item ticket :body "new"}))]
              (item! {:op "edit-comment" :item ticket :ref comment :body "edited" :version 1}))
            (is (= 1 (:deliveries (row c))))
            (item! {:op "close" :item ticket})
            (item! {:op "reopen" :item ticket})
            (post {:op "resume" :id close})
            (is (= 0 (:deliveries (row close))))
            (item! {:op "close" :item ticket})
            (is (= 1 (:deliveries (row close))))))))))

(deftest revoked-agent-does-not-block-another-subscription
  (fixture/with-host
    (fn [{:keys [host uid]}]
      (let [sessions (:sessions host) directory (:agent-directory host)
            declaration {:name "Watcher" :prompt "Watch" :tool_ids ["create_trigger"]}
            agent (:id ((:create! directory) uid declaration))
            item! #((get-in host [:items :command!]) uid (assoc % :request (str (random-uuid))))
            item (:item (item! {:op "create" :title "Cost" :description "" :labels []}))
            data {:thread "watch" :op "create" :kind "item_closed" :target item :instruction "check" :request "1"}
            row #(some (fn [r] (when (= % (:id r)) r)) (:rows (snapshot host uid)))]
        ((:create! sessions) "watch" {:user-id uid :agent-id agent})
        ((:create! sessions) "other" {:user-id uid})
        (let [a (:id ((get-in host [:triggers :agent!]) uid {:type :agent :agent agent} data))
              b (:id ((get-in host [:triggers :command!]) uid (assoc data :thread "other")))]
          ((:update! directory) uid agent (assoc declaration :tool_ids []))
          (item! {:op "close" :item item})
          (is (= [:failed 0] ((juxt :status :deliveries) (row a))))
          (is (= [:completed 1] ((juxt :status :deliveries) (row b))))
          ((:delete! sessions) uid "watch")
          (is (nil? (row a))))))))
