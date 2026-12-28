(ns com.zihao.my-agent-missionary.search-preview
  "Loopback-only synthetic search host. Never load a product configuration."
  (:require [clojure.java.io :as io]
            [clojure.string :as str]
            [com.zihao.agent-account.interface :as account]
            [com.zihao.agent-account.interface.datalevin :as auth]
            [com.zihao.agent-model.interface :as model]
            [com.zihao.agent-runner-server.interface :as runner]
            [com.zihao.my-agent-missionary.candidate :as candidate]
            [com.zihao.my-agent-missionary.http :as http]
            [com.zihao.my-agent-missionary.server :as server]
            [com.zihao.my-agent-missionary.static :as static]
            [datalevin.core :as d]
            [missionary.core :as m])
  (:import [java.nio.file Files]))

(defn- seed! [conn]
  (let [ticket (str (random-uuid)) now (System/currentTimeMillis)]
    (d/transact! conn
      [{:db/id "u" :user/id "demo" :user/active? true :user/role :user}
       {:db/id "other" :user/id "other" :user/active? true :user/role :user}
       {:grant/user "u" :grant/kind :handoff :grant/expires-at (+ now 60000)
        :grant/token-hash (.encodeToString (java.util.Base64/getUrlEncoder)
                           (.digest (java.security.MessageDigest/getInstance "SHA-256") (.getBytes ticket "UTF-8")))}
       {:thread/id "private" :thread/owner "other" :thread/kind :personal :thread/title "Recursion private"}
       {:db/id "t" :thread/id "notes" :thread/owner "u" :thread/kind :personal :thread/title "递归笔记"}
       {:db/id "turn" :turn/thread "t" :turn/number 1}
       {:db/id "round" :round/turn "turn" :round/number 1}
       {:message/id "question" :message/thread "t" :message/turn "turn" :message/position 0
        :message/role :user :message/content "什么是开放递归？" :message/source-kind :human :message/source-details {:user-id "demo"}}
       {:db/id "answer" :message/id "reply" :message/thread "t" :message/turn "turn" :message/round "round"
        :message/role :assistant :message/position 1 :message/content "Open recursion（开放递归）把递归调用交给外部传入的函数。"}
       {:db/id "p" :proposition/id "p" :proposition/owner "u" :proposition/name "Open recursion"
        :proposition/statement "递归调用的目标可由调用方提供。" :proposition/concepts ["c"]}
       {:db/id "c" :concept/id "c" :concept/owner "u" :concept/name "高阶函数"}
       {:wording/id "w" :wording/proposition "p" :wording/kind :alias :wording/text "开放式递归"}
       {:db/id "s" :source/owner "u" :source/thread "t" :source/label "递归笔记"}
       {:evidence/proposition "p" :evidence/source "s" :evidence/message "answer" :evidence/message-id "reply"}])
    (d/transact! conn
      (vec (mapcat (fn [n]
                     (let [turn (str "turn-" n) tid [:thread/id "notes"]]
                       [{:thread/id (str "lesson-" n) :thread/owner [:user/id "demo"] :thread/kind :personal
                         :thread/title (format "Study journal · %02d" n)}
                        {:db/id turn :turn/thread tid :turn/number n}
                        {:message/id (str "lesson-question-" n) :message/thread tid :message/turn turn
                         :message/position 0 :message/role :user :message/content (str "Review exercise " n)}]))
                   (range 2 42))))
    ;; A first-page title with two matching messages while page two is in flight.
    (let [thread [:thread/id "lesson-10"]]
      (d/transact! conn [{:db/id "a" :turn/thread thread :turn/number 0}
                         {:db/id "b" :turn/thread thread :turn/number 1}
                         {:message/id "journal-a" :message/thread thread :message/turn "a" :message/position 0
                          :message/role :user :message/content "Journal entry A"}
                         {:message/id "journal-b" :message/thread thread :message/turn "b" :message/position 0
                          :message/role :user :message/content "Journal entry B"}]))
    (:token (auth/complete-handoff! conn ticket now 86400000))))

(defn- workspace! [root]
  (let [host (candidate/open! {:target (io/file root "workspace") :origin "http://127.0.0.1:3466"
                               :synthetic-product
                               {:options-for (fn [_ _]
                                               {:round-task (fn [_ _] (m/sp {:model "fixture" :text "Blue herons forage in wetlands."
                                                                              :stop-reason "Complete" :tool-calls []}))})}})]
    (try
      (let [{:keys [runner_id user_id handoff_ticket]} ((:local-start! host))
            login (auth/complete-handoff! (:conn host) handoff_ticket (System/currentTimeMillis) 86400000)]
        (runner/register! (:runners host) runner_id {:token (Object.) :request-task (fn [_] (m/sp {:state :ok :skills []}))})
        ((:report! ((:for-user (:catalogue host)) user_id)) runner_id {:device-name "Synthetic Mac" :directories ["/work"]})
        (model/create-provider! (:models host) user_id {:name "Fixture" :protocol :openai-responses :base-url "https://example.invalid"}
                                "fixture" {:name "Preview" :remote-model "fixture" :context-window 128000 :max-output-tokens 1024
                                           :supports-images false})
        (assoc host :login (:token login)))
      (catch Throwable e ((:shutdown! host)) (throw e)))))

(defn -main [& _]
  (let [root (.toFile (Files/createTempDirectory "search-preview-" (make-array java.nio.file.attribute.FileAttribute 0)))
        {:keys [conn handler shutdown!]} (candidate/open! {:target (io/file root "search") :origin "http://127.0.0.1:3466"})
        stop-workspace (atom nil)
        cleanup (delay (when-let [stop @stop-workspace] (stop))
                       (shutdown!) (doseq [f (reverse (file-seq root))] (io/delete-file f)))
        assets {:roots (into ["../../bases/my-agent-web/resources/public"]
                             (map #(str "../../components/" % "/resources/public"))
                             ["my-agent-classic-ui" "my-agent-graphite-ui" "my-agent-minimal-ui"
                              "re-frame-component" "re-frame-playbook" "re-frame-workspace" "math-rendering"])}]
    (try
      (let [token (seed! conn)
            workspace (workspace! root)
            _ (reset! stop-workspace (:shutdown! workspace))
            serve (fn [{:keys [uri headers] :as req} respond raise]
                    (cond
                      (not= "127.0.0.1:3466" (get headers "host")) (respond {:status 403})
                      (= uri "/health") (respond (http/response 200 {:status :ok}))
                      (str/starts-with? uri "/api/")
                      (let [cookie (account/cookie-token req "search-preview")
                            route (if (and cookie (= cookie (:login workspace))) (:handler workspace) handler)]
                        (route (assoc-in req [:headers "cookie"] (str "server-session=" cookie)) respond raise))
                      (#{"/" "/workspace"} uri)
                      (let [login (if (= uri "/workspace") (:login workspace) token)]
                        (respond (assoc-in (static/response assets req) [:headers "set-cookie"]
                                           (str "search-preview=" login "; HttpOnly; SameSite=Strict; Path=/api/"))))
                      :else (respond (or (static/response assets req) {:status 404}))))
            server (server/listen! serve "127.0.0.1" 3466)]
        (.addShutdownHook (Runtime/getRuntime) (Thread. #(try (.stop server) (finally @cleanup))))
        (.join server))
      (finally @cleanup))))
