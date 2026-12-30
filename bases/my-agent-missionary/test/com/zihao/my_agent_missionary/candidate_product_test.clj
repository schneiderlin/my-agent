(ns com.zihao.my-agent-missionary.candidate-product-test
  (:require [clojure.data.json :as json]
            [clojure.java.io :as io]
            [clojure.test :refer [deftest is]]
            [com.zihao.agent-account.interface.datalevin :as auth]
            [com.zihao.agent-runner-server.interface :as runner]
            [com.zihao.agent-session.interface :as session]
            [com.zihao.my-agent-missionary.server :as server]
            [datalevin.core :as d]
            [missionary.core :as m])
  (:import [java.nio.file Files]))

(defn- login! [conn uid]
  (let [ticket (str (random-uuid))]
    (d/transact! conn [{:db/id uid :user/id uid :user/active? true :user/role :user}
                       {:grant/user uid :grant/kind :handoff :grant/expires-at 20
                        :grant/token-hash (.encodeToString (java.util.Base64/getUrlEncoder)
                                          (.digest (java.security.MessageDigest/getInstance "SHA-256")
                                                   (.getBytes ticket "UTF-8")))}])
    (:token (auth/complete-handoff! conn ticket 1 100))))

(deftest desktop-rotation
  (let [root (.toFile (Files/createTempDirectory "desktop-drill" (make-array java.nio.file.attribute.FileAttribute 0)))
        origin "http://127.0.0.1:3466"
        {:keys [conn local-start! local-handoff! handler shutdown!]}
        (server/open! {:offline-candidate {:target root :origin origin :clock (constantly 10)
                                           :synthetic-product {:options-for (constantly {})}}})
        redeem (fn [from ticket]
                 (handler {:uri "/api/desktop/session/complete" :request-method :post
                           :headers {"origin" from "content-type" "application/json"}
                           :body (json/write-str {:ticket ticket})} identity #(throw %)))]
    (try
      (let [{:keys [token user_id handoff_ticket id]} (local-start!)
            spare (:handoff_ticket (local-handoff! token))
            _ (is (= 403 (:status (redeem "https://example.invalid" handoff_ticket))))
            response (redeem origin handoff_ticket)
            cookie (second (re-find #"server-session=([^;]+)" (get-in response [:headers "set-cookie"] "")))]
        (is (= 200 (:status response)))
        (is (= 400 (:status (redeem origin handoff_ticket))))
        (is (= user_id (:user_id (auth/browser-identity @conn cookie 10))))
        (let [fresh (local-start!)]
          (is (= user_id (:user_id fresh)))
          (is (nil? (auth/browser-identity @conn cookie 10)))
          (is (nil? (auth/runner-identity @conn token)))
          (is (= 400 (:status (redeem origin spare))))
          (is (thrown? Exception (local-handoff! token)))
          (is (= id (:id (auth/runner-identity @conn (:token fresh)))))
          (d/transact! conn [[:db/add [:credential/id id] :credential/revoked? true]])
          (is (thrown? Exception (local-start!)))))
      (finally (shutdown!) (doseq [f (reverse (file-seq root))] (io/delete-file f))))))

(deftest product-roundtrip
  (let [root (.toFile (Files/createTempDirectory "product-drill" (make-array java.nio.file.attribute.FileAttribute 0)))
        idle (java.util.concurrent.LinkedBlockingQueue.) origin "http://127.0.0.1:3466"
        completed? #(= :turn/completed (.poll idle 3 java.util.concurrent.TimeUnit/SECONDS))
        live (atom #{})
        graph-job (atom nil)
        answer-id (atom nil)
        plan-id (str (random-uuid))
        config {:offline-candidate
                {:target root :clock (constantly 10) :origin origin
                 :sandbox {:available? (fn [uid machine] (and (= "u" uid) (= "box" machine)))
                           :create! #(swap! live conj (:thread %)) :destroy! #(swap! live disj (:thread %))}
                 :synthetic-product
                 {:desktop-plan {:chatgpt-models (fn [uid] (when (= uid "u") [{:id plan-id :name "Personal" :provider-id "chatgpt-plan:home"}]))}
                  :options-for (fn [_ _] {:round-task (fn [_ _] (m/sp {:model "fixture" :text "blue heron"
                                                                        :stop-reason "Complete" :tool-calls []}))})
                  :execute-graph! #(reset! graph-job %)
                  :graph-transport {:extractor (fn [_ _] (fn [_] {:model "fixture" :text (json/write-str
                                                      {:propositions [{:id "p1" :message_id @answer-id :name "Herons"
                                                                       :statement "Herons hunt in wetlands" :aliases ["Ardeidae"]}]
                                                       :chains []})}))
                                    :auditor (fn [_ _] (constantly {:model "fixture" :text "{\"verdicts\":{}}"}))}
                  :on-committed! (fn [_ event]
                                   (when (#{:round/failed :turn/completed} (:kind event))
                                     (.offer idle (:kind event))))}}}
        host (atom (server/open! config))
        call (fn [token method uri data]
               (let [reply (promise)]
                 ((:handler @host) {:uri (str "/api/" uri) :request-method method :body (json/write-str data)
                                    :headers {"origin" origin "content-type" "application/json"
                                              "cookie" (str "server-session=" token)}}
                  #(deliver reply %) #(deliver reply %))
                 (let [{:keys [status body]} (deref reply 3000 nil)]
                   (when-not status (throw (ex-info "Missing response" {:uri uri})))
                   [status (if (string? body) (json/read-str body :key-fn keyword) (vec body))])))]
    (try
      (let [{:keys [conn runners catalogue]} @host u (login! conn "u") v (login! conn "v")
            post #(call u :post %1 %2)
            [_ provider] (post "providers" {:name "fixture" :protocol "openai-responses" :api_key "test"
                                            :base_url "https://example.invalid" :initial_model
                                            {:name "first" :remote_model "m" :context_window 128000
                                             :max_output_tokens 1024 :supports_images true}})
            request {:model_id (get-in provider [:models 0 :id]) :runner_id "r" :workdir "/work"}
            image {:name "photo.png" :media_type "image/png" :data_base64 "AQIDBA=="}
            asset (str "images/" (:id (second (post "uploads/image" image))))]
        (is (string? (:model_id request)) (pr-str provider))
        (is (= 401 (first (call "invalid" :get "models" nil))))
        (is (= #{(:model_id request) plan-id} (set (map :id (get-in (call u :get "models" nil) [1 :models])))))
        (is (= [(:model_id request)] (mapv :id (get-in (call u :get "spaces" nil) [1 :models]))))
        (is (= 404 (first (call v :get asset nil))))
        (is (= false (:enter_to_send (second (call u :patch "preferences" {:enter_to_send false})))))
        (d/transact! conn [{:runner/id "r" :runner/owner [:user/id "u"] :runner/directories ["/work"]}])
        (runner/register! runners "r" {:token (Object.) :request-task (fn [_] (m/sp {:state :ok :skills []}))})
        (is (not= 201 (first (post "sessions" request))))
        (d/transact! conn [[:db/add [:runner/id "r"] :runner/paired-user [:user/id "u"]]])
        ((:report! ((:for-user catalogue) "u")) "r" {:directories ["/work"]})
        (let [[status result] (post "sessions" request) sid (:session_id result) path (str "sessions/" sid)]
          (is (= 201 status) (pr-str result))
          (is (= 404 (first (call v :get path nil))))
          (let [id (get-in (post "tags" {:name "Marsh"}) [1 :tag :id]) route (str "tags/" id)]
            (is (string? id))
            (is (= 404 (first (call v :patch route {:name "Other"}))))
            (is (= [200 {:tag_ids [id]}] (call u :put (str path "/tags") {:tag_ids [id]})))
            (is (= 200 (first (call u :patch route {:name "Coast"}))))
            (is (= "Coast" (get-in (call u :get "tags" nil) [1 :tags 0 :name])))
            (is (= [id] (get-in ((:metadata-for (:sessions @host)) "u" sid) [:summary :tags])))
            (is (= [sid] (get-in (call u :delete route nil) [1 :thread_ids])))
            (is (empty? (get-in ((:metadata-for (:sessions @host)) "u" sid) [:summary :tags]))))
          (is (= 200 (first (post (str path "/model") (select-keys request [:model_id])))))
          (let [item (get-in (post "items/commands" {:op "create" :request "new" :title "Birds" :description "" :labels []}) [1 :item])
                question (get-in (post "items/commands" {:op "ask" :request "q" :item item :body "Where?"}) [1 :entry])
                first! (fn [uid resource params]
                         (let [f ((:flow-for (:product @host)) uid [:any resource params])
                               result (promise) stop ((m/reduce (fn [_ v] (reduced v)) nil f) #(deliver result %) #(deliver result %))]
                           (try (deref result 2000 nil) (finally (stop)))))
                detail (first! "u" :items/detail {:id item :question question :limit 1})]
            (is (true? (:more detail)) (pr-str detail))
            (is (= "Where?" (get-in detail [:focused-question :body])))
            (is (= 1 (:total (first! "u" :items/count {}))))
            (is (:missing (first! "v" :items/detail {:id item})))
            (let [grant! (get-in @host [:sandbox :grant!])
                  create #(post "sessions" {:machine "box" :model_id (:model_id request)})]
              (is (= 409 (first (create))))
              (grant! "u" nil "box" 1)
              (is (= "box" (get-in (first! "u" :spaces/directory {}) [:sandboxes 0 :machine])))
              (is (= [(:model_id request)] (mapv :id (:models (first! "u" :spaces/directory {})))))
              (let [[code data] (create) id (:session_id data) route (str "sessions/" id)
                    send! #(post (str route "/messages") {:text "isolated"})]
                (is (= 201 code) (pr-str data))
                (is (= #{id} @live))
                (is (= 409 (first (create))))
                (is (= 202 (first (send!))))
                (is (completed?))
                (grant! "u" nil "box" 0)
                (is (= 403 (first (send!))))
                (is (= 404 (first (call v :delete route nil))))
                (is (= #{id} @live))
                (is (= 200 (first (call u :delete route nil))))
                (is (empty? @live))))
            (let [room (get-in (post "spaces/commands" {:op "create-space" :title "Wetland"}) [1 :space])
                  change #(post "spaces/commands" {:op % :member "v" :space room})]
              (is (= 200 (first (change "add-member"))))
              (is (= room (get-in (first! "v" :spaces/directory {}) [:spaces 0 :id])))
              (is (= 200 (first (post "spaces/commands" {:op "post" :space room :body "Nest"}))))
              (is (= "Nest" (get-in (first! "v" :spaces/posts {:space room}) [:posts 0 :body])))
              (let [old ((:flow-for (:product @host)) "v" [:any :spaces/posts {:space room}])]
                (is (= 200 (first (change "remove-member"))))
                (is (= 404 (first (call v :post "spaces/read" {:space room}))))
                (is (= 200 (first (change "add-member"))))
                (is (thrown? Exception (m/? (m/reduce (fn [_ x] (reduced x)) nil old))))))
            (is (= 200 (first (post "triggers/commands" {:op "create" :request "a" :kind "interval"
                                                         :thread sid :instruction "check" :seconds 60}))))
            (is (= sid (get-in (first! "u" :triggers/list {}) [:rows 0 :thread]))))
          (is (= 202 (first (post (str path "/messages") {:text "freshwater" :image_ids [(subs asset 7)]}))))
          (is (completed?))
          (is (= 202 (first (post (str path "/messages") {:text "estuary"}))))
          (is (completed?))
          (is (= sid (get-in (post "search" {:query "estuary"}) [1 :rows 0 :id])))
          (let [slots {:extractor_model_id (:model_id request) :auditor_model_id (:model_id request)}
                start #(post "graph/extract" {:thread-id sid})
                latest #(get-in (call u :get "graph/status" nil) [1 :extractions 0])]
            (reset! answer-id (get-in (post "search" {:query "blue heron"}) [1 :rows 0 :message]))
            (is (= 422 (first (call v :put "graph/models" slots))))
            (is (= 200 (first (call u :put "graph/models" (assoc slots :extractor_model_id plan-id)))))
            (is (= 200 (first (call u :put "graph/models" (assoc slots :auditor_model_id plan-id)))))
            (is (= 200 (first (call u :put "graph/models" slots))))
            (is (false? ((:busy? @host))))
            (is (= "started" (get-in (start) [1 :status])))
            (is (= "busy" (get-in (start) [1 :status])))
            (is (= 404 (first (call v :post "graph/abort" {:source-id sid}))))
            (is (= 200 (first (post "graph/abort" {:source-id sid}))))
            (is ((:busy? @host)))
            (@graph-job)
            (is (false? ((:busy? @host))))
            (is (= "cancelled" (:status (latest))))
            (is (= 200 (first (post "graph/retry" {:history-id (:id (latest))}))))
            (@graph-job)
            (is (= "completed" (:status (latest))) (pr-str (latest)))
            (is (= "nothing-to-extract" (get-in (start) [1 :status])))
            (is (= 1 (count (get-in (call u :get "graph" nil) [1 :propositions]))))
            (is (empty? (get-in (call v :get "graph" nil) [1 :propositions]))))
          (let [bot (get-in (post "spaces/commands" {:op "save-bot" :settings {:name "Watcher" :trigger "off"
                                                                               :model_id (:model_id request)
                                                                               :prompt "Watch birds" :tool_ids []}}) [1 :bot])
                dm (get-in (post "spaces/private" {:bot bot}) [1 :thread-id])
                native (post "sessions" (assoc request :bot_id bot))]
            (is (string? dm))
            (is (= dm (get-in (post "spaces/private" {:bot bot}) [1 :thread-id])))
            (is (= 404 (first (call v :post "spaces/private" {:bot bot}))))
            (is (= 201 (first native)) (pr-str native))
            (doseq [id [dm (get-in native [1 :session_id])]]
              (is (= 202 (first (post (str "sessions/" id "/messages") {:text "egret"}))))
              (is (completed?)))
            (is (= [(get-in native [1 :session_id])] (mapv :id (get-in (post "search" {:query "egret"}) [1 :rows])))))
          ((:shutdown! @host)) (reset! host nil) (reset! host (server/open! config))
          (let [tasks (fn [uid] ((get-in @host [:teaching :tool-tasks]) sid
                                 {:tools [{:name "list_sessions"} {:name "list_propositions"}]} uid))
                names-for (fn [uid] (m/? ((get (tasks uid) "list_propositions") {} {:args {"session" sid}})))]
            (is (= ["Herons"] (:propositions (names-for "u"))))
            (is (empty? (:propositions (names-for "v"))))
            (is (= sid (get-in (m/? ((get (tasks "u") "list_sessions") {} {})) [:sessions 0 :id]))))
          (is (= 1 (count (get-in (post "search" {:query "Ardeidae"}) [1 :rows]))))
          (is (= "nothing-to-extract" (get-in (post "graph/extract" {:thread-id sid}) [1 :status])))
          (is (= @answer-id (get-in (post "search" {:query "hunt in wetlands"}) [1 :rows 0 :sources 0 :message])))
          (is (= [200 [1 2 3 4]] (call u :get asset nil)))
          (is (= false (:enter_to_send (second (call u :get "preferences" nil)))))
          (is (= 200 (first (call u :get path nil))))
          (is (some #{sid} (map :id (get-in (post "search" {:query "blue heron"}) [1 :rows]))))
          (is (empty? (get-in (call v :post "search" {:query "freshwater"}) [1 :rows])))
          (let [sessions (:sessions @host) archive #(post (str path "/archive-tree") {:total %})]
            ((:create! sessions) "child" {:user-id "u" :config {:user-id "u"} :parent-session-id sid})
            (is (= 409 (first (archive 3))))
            (is (= 200 (first (archive 2))))
            (doseq [id [sid "child"]]
              (is (true? (get-in ((:metadata-for sessions) "u" id) [:summary :archived?])))))
          (let [{:keys [db sessions]} @host
                answer {:turn_id 0 :round_id 0 :tool_id "quiz" :answer {:selected_option_ids ["a"]}}
                messages [{:text "Quiz me" :time 10 :source {:kind :human :user-id "u"}}]
                route "sessions/lesson/answers"
                storage (:sessions db)
                quiz (fn [prompt generation]
                       (doseq [e [{:kind :input/queued :messages messages}
                                  {:kind :turn/started :turn 0 :messages messages}
                                  {:kind :round/started :turn 0 :round 0}
                                  {:kind :round/completed :turn 0 :round 0
                                   :result {:text "Quiz" :content [] :stop-reason "ToolUse"
                                            :tool-calls [{:id "quiz" :name "ask_user_question"
                                                          :args {"kind" "single-choice" "prompt" prompt
                                                                 "options" [{"id" "a" "label" "A"} {"id" "b" "label" "B"}]
                                                                 "correct_answer_ids" ["a"] "explanation" "First option"}}]}}]]
                         ((:commit! storage) "lesson" e 10 {:writer-generation generation})))]
            ((:create! sessions) "lesson" {:user-id "u" :config {:user-id "u"}})
            (quiz "Old question" nil)
            (session/commit! db "lesson" {:kind :turn/cancelled :turn 0
                                          :turn-state {:cancellation {:round-id 0 :unresolved-tools {"quiz" :not-dispatched}}}})
            ((:truncate! storage) "u" "lesson" 0 {:changed! (constantly nil)})
            (let [generation (get-in ((:metadata-for sessions) "u" "lesson") [:metadata :writer-generation])
                  current (assoc answer :writer_generation generation)]
              (is (string? generation))
              (quiz "New question" generation)
              (is (= 409 (first (post route answer))))
              (is (nil? (get-in (session/load-session db "lesson") [:state :turns 0 :rounds 0 :tools "quiz" :output])))
              (is (= [200 200 409] (mapv #(first (post route %))
                                         [current current (assoc-in current [:answer :selected_option_ids] ["b"])]))))
            (is ((:busy? @host)))
            (is (= 404 (first (call v :post route answer))))
            (is (true? (get-in (session/load-session db "lesson")
                               [:state :turns 0 :rounds 0 :tools "quiz" :output :value :correct]))))
          (is (not (.exists (io/file root "server.sqlite"))))))
      (finally (when-let [stop (:shutdown! @host)] (stop))
               (doseq [f (reverse (file-seq root))] (io/delete-file f))))))
