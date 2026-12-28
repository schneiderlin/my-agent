(ns com.zihao.my-agent-missionary.items-test
  (:require [clojure.test :refer [deftest is]]
            [com.zihao.agent-session.interface :as session]
            [com.zihao.agent-session-state.interface.chat :as chat]
            [com.zihao.my-agent-missionary.host-test :as fixture]
            [com.zihao.my-agent-missionary.items.tools :as tools]
            [com.zihao.my-agent-missionary.service-test :refer [await!]]
            [missionary.core :as m]))

(defn- snapshot [host uid resource params]
  (await! (m/reduce (fn [_ frame] (reduced frame)) nil
                    ((get-in host [:product :flow-for]) uid [:rf.scope/global resource params]))))

(def ticket {:op "create" :title "Latency" :description "p95" :labels ["server"]})

(deftest ordinary-thread-can-finish-without-items-and-keep-queued-input
  (let [first-result (m/dfv) requests (atom [])]
    (fixture/with-host
      {:model-options-for (fn [_ _]
                            {:round-task (fn [journal _]
                                           (m/sp
                                             (if (= 1 (count (swap! requests conj journal)))
                                               (m/? first-result)
                                               {:text "Reply" :content [] :stop-reason "Complete" :tool-calls []})))})}
      (fn [{:keys [host uid dir]}]
        (let [sessions (:sessions host) db (session/open! (str dir "/server.sqlite"))
              directory (:agent-directory host)
              agent (:id ((:create! directory) uid {:name "Quiet" :prompt "Work." :tool_ids ["silent_finish"]}))
              config {:user-id uid :agent-definition ((:resolve! directory) uid agent)
                      :context-window 100000 :max-output-tokens 10000}
              submit #(await! ((:submit-message! ((:session-for! sessions) "quiet")) {:text %}))
              turns #(get-in (session/load-session db "quiet") [:state :turns])]
          ((:create! sessions) "quiet" {:user-id uid :config config})
          (submit "first")
          (is (fixture/until 2000 #(seq @requests)))
          (submit "second")
          (first-result {:text "" :content [] :stop-reason "ToolUse"
                         :tool-calls [{:id "end" :name "silent_finish" :args {}}]})
          (is (fixture/until 3000 #(= :completed (get-in (turns) [1 :status]))))
          (is (= :completed (get-in (turns) [0 :status])))
          (is (= ["first" "second"] (mapv #(-> % peek :text) @requests)))
          (is (= [:user :tool] (->> (chat/turn-items "quiet" 0 (get (turns) 0))
                                    (filter chat/visible-row?) (mapv :type)))))))))

(deftest tool-authority-is-account-and-definition-specific
  (fixture/with-host
    (fn [{:keys [host uid admin]}]
      (let [id (:item ((get-in host [:items :command!]) uid (assoc ticket :request "one")))
            tasks #(tools/tasks (:items host) "foreign" "reader" {:user-id admin :agent-definition {:tools %}})
            reader (tasks [tools/read-tool])]
        ((:create! (:sessions host)) "foreign" {:user-id admin})
        (is (nil? (reader "item_write")))
        (is (empty? (tasks [(assoc tools/write-tool :runner-plugin-id "other")])))
        (is (:missing (await! ((reader "item_read") {} {:args {"item" id}}))))))))

(deftest answering-from-another-client-updates-the-live-inbox
  (fixture/with-host
    (fn [{:keys [host token uid]}]
      (let [post #(fixture/request! host token :post "/api/items/commands" (assoc % :request (str (random-uuid))))
            id (get-in (post ticket) [:body :item])
            flow ((get-in host [:product :flow-for]) uid [:rf.scope/global :items/needs {}])
            rows (java.util.concurrent.LinkedBlockingQueue.)
            next! #(.poll rows 3 java.util.concurrent.TimeUnit/SECONDS)
            stop ((m/reduce (fn [_ v] (.add rows (:rows v))) nil flow) identity #(.add rows %))]
        (try
          (is (= [] (next!)))
          (let [ref (get-in (post {:op "ask" :item id :body "when?"}) [:body :entry])
                answer #(post {:op "answer" :ref ref :item id :body %})]
            (is (= ref (get-in (next!) [0 :questions 0 :id])))
            (let [a (future (answer "now")) b (future (answer "later"))]
              (is (= [200 409] (sort (map :status [@a @b])))))
            (is (= [] (next!)))
            (let [{:keys [activity more]} (snapshot host uid :items/detail {:id id :limit 2})]
              (is more)
              (is (= ["ask" "answer"] (mapv :op activity)))))
          (finally (stop)))))))

(deftest personal-items
  (fixture/with-host
    (fn [{:keys [host token uid admin]}]
      (let [post #(fixture/request! host token :post "/api/items/commands" (merge {:request (str (random-uuid))} %))
            create (assoc ticket :request "create-1" :author admin)
            id (:item (:body (post create)))
            other (:item (:body (post ticket)))
            detail #(snapshot host uid :items/detail {:id id})
            send! #(let [r (post (assoc % :item id))] (is (= 200 (:status r)) r) (:entry (:body r)))
            count! #(:total (snapshot host uid :items/count {}))]
        (is (string? id))
        (is (= id (get-in (post create) [:body :item])))
        (is (= 2 (count (:rows (snapshot host uid :items/list {})))))
        (is (:missing (snapshot host admin :items/detail {:id id})))
        (is (= 404 (try ((get-in host [:items :command!]) admin {:op "close" :item id :request "bad"})
                        (catch Exception e (:status (ex-data e))))))
        (is (= uid (-> (detail) :activity first :author)))
        (send! (assoc ticket :op "edit" :title "Changed" :version 1))
        (is (= 409 (:status (post (assoc ticket :op "edit" :item id :version 1)))))
        (let [comment (send! {:op "comment" :body "first"})]
          (send! {:op "edit-comment" :ref comment :body "second" :version 1})
          (is (= ["create" "edit" "comment" "edit-comment"] (mapv :op (:activity (detail)))))
          (is (= "first" (-> (detail) :activity last :previous))))
        (send! {:op "link" :kind "item" :target other})
        (is (= "Latency" (get-in (detail) [:item :links 0 :title])))
        (is (= 422 (:status (post {:op "link" :item id :kind "url" :target "javascript:alert(1)"}))))
        (let [q1 (send! {:op "ask" :body "roll out?" :choices ["yes" "no"] :recommended "no"})
              q2 (send! {:op "ask" :body "when?"})]
          (post {:op "ask" :item other :body "where?"})
          (is (= 3 (count!)))
          (let [params {:id id :limit 1 :question q1}
                page (snapshot host uid :items/detail params)]
            (is (= [q2] (mapv :id (:activity page))))
            (is (= q1 (get-in page [:focused-question :id])))
            (is (nil? (:focused-question (snapshot host uid :items/detail (assoc params :id other))))))
          (send! {:op "answer" :ref q1 :body "only 10%"})
          (is (= 409 (:status (post {:item id :op "answer" :ref q1 :body "yes"}))))
          (is (= 2 (count!)))
          (send! {:op "close"})
          (is (= 409 (:status (post {:item id :op "answer" :ref q2 :body "late"}))))
          (send! {:op "reopen"})
          (is (= ["answered" "cancelled"] (keep :state (:activity (detail)))))
          (is (= [other] (mapv :id (:rows (snapshot host uid :items/needs {})))))
          (is (= 1 (count!)))
          (is (= 0 (:total (snapshot host admin :items/count {})))))))))
