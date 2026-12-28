(ns com.zihao.my-agent-missionary.windows-native-test
  (:require [clojure.test :refer [deftest is]]
            [com.zihao.agent-runner-server.interface :as runner]
            [com.zihao.my-agent-missionary.agent-definition :as definition]
            [com.zihao.my-agent-missionary.host-test :as fixture]
            [missionary.core :as m]))

(deftest bot-selects-an-explicit-offer-from-another-account
  (let [machine "windows-native:gpu" seen (atom {}) requests (atom [])
        model (fn [_ {:keys [config]}]
                {:round-task
                 (fn [journal _]
                   (m/sp
                     (let [kind (get-in config [:collaboration :kind])
                           n (count (get (swap! seen update kind conj journal) kind))
                           call (case [kind n]
                                  [:conversation 1] {:name "list_sandboxes" :args {}}
                                  [:conversation 2] {:name "spawn_thread" :args {"machine" machine "name" "game" "task" "run"}}
                                  [:sandbox 1] {:name "bash" :args {"command" "echo workspace-test"}}
                                  nil)]
                       {:model "test" :content [] :text "ok" :tool-calls (if call [(assoc call :id (str n))] [])
                        :stop-reason (if call "ToolUse" "Complete")})))})
        rpc (fn [{:keys [op] :as request}]
              (m/sp
                (swap! requests conj request)
                (case op
                  :windows-native {:state :ok :type "windows-native"}
                  :execute {:state :completed :result {:kind "succeeded" :output "workspace-test"}}
                  :ack {:state :delivered})))]
    (fixture/with-host {:agent-definition (assoc definition/definition :id "shared") :model-options-for model}
      (fn [{:keys [host uid admin token]}]
        (let [cmd (:command! (:spaces host))
              space (cmd admin {:op :create-space :title "Games"})
              model-id (get-in (fixture/request! host token :post "/api/providers" {:preset_id "minimax" :api_key "fixture"})
                               [:body :models 0 :id])
              bot (:id (cmd uid {:op :save-bot :settings {:name "Bob" :definition "shared" :model-id model-id}}))
              grant {:op :grant-compute :space space :machine machine :quota 2}]
          ((:report! ((:for-user (:catalogue host)) admin)) "gpu" {:device-name "GPU" :directories []})
          (runner/register! (:runners host) "gpu" {:token (Object.) :request-task rpc})
          (cmd admin {:op :add-member :space space :member uid})
          (cmd uid {:op :invite-bot :space space :bot bot})
          (is (thrown? Exception (cmd uid grant)))
          (is (thrown? Exception (cmd admin (assoc grant :machine "gpu"))))
          (cmd admin grant)
          (cmd admin {:op :post :space space :body "test"})
          (is (fixture/until 5000 #(= 2 (count (:sandbox @seen)))) (pr-str @seen))
          (is (re-find #"windows-native:gpu" (pr-str (second (:conversation @seen)))))
          (is (re-find #"workspace-test" (pr-str (first (:sandbox @seen)))))
          (let [request (:request (first (filter #(= :execute (:op %)) @requests)))
                thread (:thread (first (:threads ((:view (:spaces host)) uid space))))]
            (is (= [thread "gpu" "windows-native" nil]
                   ((juxt :session-id :runner-id :sandbox :workdir) request)))))))))
