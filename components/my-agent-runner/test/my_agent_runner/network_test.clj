(ns my-agent-runner.network-test
  (:require [babashka.fs :as fs]
            [clojure.test :refer [deftest is run-tests]]
            [my-agent-runner.credentials :as credentials]
            [my-agent-runner.directories :as directories]
            [my-agent-runner.execution-records :as records]
            [my-agent-runner.inbound-test]
            [my-agent-runner.locks :as locks]
            [my-agent-runner.logging :as log]
            [my-agent-runner.processes :as processes]
            [my-agent-runner.protocol :as protocol]
            [my-agent-runner.reconnect-test]
            [my-agent-runner.runtime :as runtime]
            [my-agent-runner.transport :as transport]
            [my-agent-runner.websocket-frames-test]
            [com.zihao.agent-runner-wire.wire :as wire]))

(deftest transport-logging-io-failure-does-not-change-lifecycle
  (with-redefs [log/log! (fn [& _] (throw (java.io.IOException. "Disk full")))]
    (is (nil? (#'transport/ws-diagnostic :connect-started 1)))
    (is (nil? (#'transport/log! :transport-error {:attempt 1 :code :reconnect-failed})))
    (is (nil? (#'transport/ws-diagnostic :reconnect-scheduled 1 [:delay_ms 1000]))))
  ;; Schema mistakes are not environmental output failures and stay visible.
  (is (thrown? Exception (#'transport/log! :unknown-event {}))))

(deftest welcome-poll-keeps-one-deadline-and-observes-stop
  (let [clock (atom 0)
        waits (atom [])]
    (is (nil? (#'transport/await-welcome!
                (fn [wait-ms]
                  (swap! waits conj wait-ms)
                  ;; Include processing overhead: total time, not poll count,
                  ;; must bound this wait.
                  (swap! clock + (* 1000000 (+ wait-ms 7)))
                  nil)
                (constantly false) #(deref clock))))
    (is (<= 10000000000 @clock 10107000000))
    (is (every? #(<= 1 % 100) @waits))
    (is (< (count @waits) 100)))
  (let [stopped? (atom false)
        polls (atom 0)]
    (is (nil? (#'transport/await-welcome!
                (fn [_] (swap! polls inc) (reset! stopped? true) nil)
                #(deref stopped?) (constantly 0))))
    (is (= 1 @polls)))
  (is (= {:kind "welcome" :protocol 1}
         (#'transport/await-welcome!
           (constantly {:kind "welcome" :protocol 1})
           (constantly false) (constantly 0)))))

(deftest cleanup-failure-does-not-skip-ack-drain-or-writer-stop
  (let [steps (atom [])]
    (#'transport/cleanup!
      1 :connected
      [[:abort-socket #(do (swap! steps conj :abort)
                          (throw (ex-info "Abort failed" {})))]
       [:drain-acks #(swap! steps conj :ack-drained)]
       [:stop-writer #(swap! steps conj :writer-stopped)]])
    (is (= [:abort :ack-drained :writer-stopped] @steps))))

(deftest v2-envelope-and-machine-boundaries
  (let [message {:op :execute :request-id "attempt" :key ["s" 12 0 "call"]
                 :request {:session-id "t" :turn-id "u" :runner-id "r" :workdir "/repo"
                           :call {:id "call" :name "bash_status" :args {:process_id "p" :wait_ms 0 :offset 123}}}}
        request (protocol/request (:request (wire/decode (wire/encode message))))]
    (is (= {:kind :bash-status :process-id "p" :wait-ms 0 :offset 123}
           (select-keys (:tool request) [:kind :process-id :wait-ms :offset]))))
  (let [request (protocol/request {:session-id "t" :turn-id "u" :workdir "/repo"
                                   :call {:id "call" :name "render_media" :args {:path "poster.html"
                                          :media_kind "html" :width 1080 :height 1920
                                          :scale 2.0 :delay_ms 250}}})]
    (is (= {:kind :render-media :path "poster.html" :media-kind "html"
            :width 1080 :height 1920 :scale 2.0 :delay-ms 250}
           (select-keys (:tool request)
                        [:kind :path :media-kind :width :height :scale :delay-ms])))))

(deftest protected-credentials-and-origin-policy
  (doseq [url ["http://example.com" "ws://localhost:1" "https://user:secret@example.com"
               "https://example.com/path" "https://example.com?token=secret"]]
    (is (thrown? Exception (credentials/server-url url))))
  (is (= "https://example.com" (credentials/server-url "https://example.com/")))
  (is (= "http://[::1]:123" (credentials/server-url "http://[::1]:123")))
  (let [root (fs/create-temp-dir {:prefix "runner-credentials-"})
        dir (str (fs/path root "data"))
        value {:server "https://example.com" :runner_id "r" :token "never-log-me"}]
    (try
      (credentials/save! dir value)
      (is (= value (credentials/load! dir)))
      (is (= "rwx------" (fs/posix->str (fs/posix-file-permissions dir))))
      (is (= "rw-------" (fs/posix->str
                          (fs/posix-file-permissions (fs/path dir "credentials.json")))))
      (is (thrown? Exception (credentials/ensure-login! {:server "https://other.example" :data-dir dir})))
      (finally (fs/delete-tree root)))))

(defn- until [f]
  (let [deadline (+ (System/nanoTime) 12000000000)]
    (loop []
      (if-let [result (f)] result
        (if (> (System/nanoTime) deadline) (throw (ex-info "Timed out waiting for network contract" {}))
          (do (Thread/sleep 20) (recur)))))))

(defn- real-transport! [root server]
  (System/setProperty "user.home" (str (fs/path root "home")))
  (let [opts {:data-dir (str (fs/path root "data")) :server server}
        first-login (credentials/ensure-login! opts)
        authorization (atom nil)
        identity (credentials/login! opts #(reset! authorization %))]
    (assert (= (:runner_id first-login) (:runner_id identity)))
    (assert (not= (:token first-login) (:token identity)))
    (assert (= {:user_code "CODE"
                :verification_uri (str server "/runner/authorize")
                :verification_uri_complete (str server "/runner/authorize?user_code=CODE")
                :expires_in 20}
               @authorization))
    (assert (= (select-keys identity [:server :runner_id :token])
               (select-keys (credentials/ensure-login! opts) [:server :runner_id :token])))
    (with-redefs [locks/runner-lock-path (constantly (str (fs/path root "runner.lock")))]
      (let [rt (runtime/start! (assoc opts
                                      :runner-id (:runner_id identity)
                                      :device-name "Test Mac"
                                      :interval-ms 40))
            states (atom [])
            connection (transport/start! rt identity {:on-state #(swap! states conj %)})]
        (try
          (until #(fs/exists? (fs/path root "add-directory")))
          (directories/add! (:directories rt) root)
          (until #(and (every? (fn [key] (= :delivered (get-in (records/lookup (:store rt) ["s" 1 0 key]) [:response :state])))
                               ["1" "2" "3" "4"])
                       (fs/exists? (fs/path root "passed"))
                       (realized? (:worker connection))))
          (Thread/sleep 200)
          (assert (= "x" (slurp (str (fs/path root "count")))))
          (assert (not (fs/exists? (fs/path root "forbidden"))))
          (assert (empty? (runtime/pending-results rt)))
          (assert (every? (set @states) [:connecting :connected :reconnecting]))
          (println "Native device login / WSS reconnect / dedup / ACK / context / directories / rejection passed.")
          (finally (transport/stop! connection) (runtime/stop! rt)))))))

(defn- rejected-connections! [root server]
  (with-redefs [locks/runner-lock-path (constantly (str (fs/path root "runner.lock")))]
    (doseq [token ["unauthorized-test" "upgrade-test" "revoked-test"]]
      (let [rt (runtime/start! {:data-dir (str (fs/path root token)) :runner-id "rejections" :interval-ms 30})]
        (try
          (runtime/handle! rt {:op :execute :key [1] :request {:session-id "t" :turn-id "u" :workdir root
                               :call {:id "c" :name "bash" :args {:command "sleep 60" :wait_ms 0}}}})
          (let [saved (until #(first (runtime/pending-results rt)))
                id (get-in saved [:result :shell :id])
                connection (transport/start! rt {:server server :token token})]
            (try
              (until #(realized? (:worker connection)))
              (assert (= :running (:status (processes/read-process (:processes rt) {:id id :thread-id "t" :wait-ms 0}))))
              (assert (= [saved] (runtime/pending-results rt)))
              (assert (nil? @(:transport rt)))
              (finally (transport/stop! connection))))
          (finally (runtime/stop! rt)))))
    (println "HTTP 401 and pre-welcome upgrade/revocation rejection retain live tools and unsent results.")))

(defn- frame-errors! [root server]
  (with-redefs [locks/runner-lock-path (constantly (str (fs/path root "runner.lock")))]
    (doseq [scenario ["frame-binary" "frame-malformed" "frame-oversized" "frame-merged"]]
      (let [rt (runtime/start! {:data-dir (str (fs/path root scenario))
                                :runner-id scenario
                                :interval-ms 30})
            states (atom [])
            connection (transport/start! rt {:server server :token scenario}
                                         {:on-state #(swap! states conj %)})]
        (try
          (until #(fs/exists? (fs/path root (str scenario "-closed"))))
          (until #(some #{:reconnecting} @states))
          (assert (some #{:connected} @states))
          (assert (empty? (runtime/pending-results rt)))
          (finally
            (transport/stop! connection)
            (runtime/stop! rt))))))
  (println "Native WSS fragmented welcome, binary, malformed, oversized and merged-frame handling passed."))

(defn -main [mode & [root server]]
  (try
    (case mode
      "unit" (let [{:keys [fail error]} (run-tests 'my-agent-runner.websocket-frames-test
                                                   'my-agent-runner.inbound-test
                                                   'my-agent-runner.reconnect-test
                                                   'my-agent-runner.network-test)]
               (when (pos? (+ fail error)) (System/exit 1)))
      "transport" (do (real-transport! root server) (rejected-connections! root server))
      "frame-errors" (frame-errors! root server)
      "untrusted" (let [dir (str (fs/path root "untrusted"))]
                    (assert (try (credentials/ensure-login! {:server server :data-dir dir}) false
                                 (catch Exception _ true)))
                    (assert (nil? (credentials/load! dir)))
                    (println "Untrusted TLS certificate rejected.")))
    (finally (shutdown-agents))))
