(ns com.zihao.agent-runner-server.server-test
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is]]
            [missionary.core :as m]
            [com.zihao.agent-net.interface :as channel]
            [com.zihao.agent-runner-server.interface :as runner]
            [com.zihao.agent-runner-wire.interface :as wire]))

(defn- run-task [task]
  (let [done (promise)]
    {:done done :cancel (task #(deliver done [:ok %]) #(deliver done [:error %]))}))

(defn- result [running]
  (deref (:done running) 1000 [:timeout]))

(deftest socket-writes-are-serial-while-receiving-remains-independent
  (let [writes (atom []) received (atom []) closed? (atom false)
        link (wire/connection
               (channel/text
                 (fn [message success failure] (swap! writes conj [message success failure]))
                 #(reset! closed? true))
               (fn [_ message] (m/sp (swap! received conj message))))
        lifetime (run-task (:task link))
        a (run-task ((:send-task link) :a)) b (run-task ((:send-task link) :b))]
    (try
      (is (= [:a] (mapv first @writes)))
      (is (not (realized? (:done a))))
      ((:receive! link) :inbound)
      (is (= [:inbound] @received))
      ;; Ring acknowledges writes without a value; Java futures supply one.
      ((second (first @writes)))
      (is (= :ok (first (result a))))
      (is (= [:a :b] (mapv first @writes)))
      ((:fail! link) (ex-info "Disconnected" {}))
      (is (= :error (first (result b))))
      (is (= :error (first (result lifetime))))
      (is @closed?)
      ;; A completed socket callback may arrive after connection cancellation.
      ((second (second @writes)) nil)
      (finally ((:cancel lifetime)) ((:cancel a)) ((:cancel b))))))

(deftest socket-write-failure-ends-the-connection-and-waiters
  (let [failed (promise)
        link (wire/connection
               (channel/text (fn [_ _ failure] (deliver failed failure)) (fn []))
               (fn [_ _] (m/sp nil)))
        lifetime (run-task (:task link))
        sending (run-task ((:send-task link) :message))]
    (try
      (@failed (ex-info "Write failed" {}))
      (is (= :error (first (result lifetime))))
      (is (= :error (first (result sending))))
      (is (= :error (first (result (run-task ((:send-task link) :after-close))))))
      (finally ((:cancel lifetime)) ((:cancel sending))))))

(defn- connect [runners id]
  (let [messages (atom []) closed? (atom false)]
    (assoc (runner/connect! runners id
             (channel/text
               (fn [message success _] (swap! messages conj message) (success nil))
               #(reset! closed? true)))
           :messages messages :closed? closed?)))

(deftest rpc-attempts-correlate-independently-of-execution-identity
  (let [runners (atom {}) link (connect runners "r")
        request-task (:request-task (get @runners "r"))
        message {:op :poll :key ["s" 1 2 "tool"]}]
    (try
      (let [a (run-task (request-task message)) b (run-task (request-task message))
            [call-a call-b] @(:messages link)]
        (is (= (:key call-a) (:key call-b)))
        (is (not= (:request-id call-a) (:request-id call-b)))
        ((:receive! link) {:op :reply :request-id (:request-id call-b)
                          :response {:state :running}})
        (is (= [:ok {:state :running}] (result b)))
        (is (not (realized? (:done a))))
        ((:receive! link) {:op :reply :request-id (:request-id call-a)
                          :response {:state :completed :result {:kind "succeeded" :output "A"}}})
        (is (= [:ok {:state :completed :result {:kind "succeeded" :output "A"}}] (result a))))
      (finally ((:cancel! link))))))

(deftest upload-permission-is-scoped-to-one-handshake
  (let [runners (atom {})]
    (doseq [offer [["unknown" "http_result_upload"] ["unknown"] nil]]
      (let [writes (atom [])
            negotiated? (= 2 (count offer))
            link (runner/json-connection
                   {:report! identity :connect! #(runner/connect! runners "r" %)}
                   (channel/text (fn [text ok _] (swap! writes conj (wire/decode text)) (ok)) (fn [])))]
        (try
          ((:receive-text! link) (wire/encode {:kind "hello" :protocol 2 :capabilities offer}))
          (is (= (cond-> {:kind "welcome" :protocol 2}
                   negotiated? (assoc :capabilities ["http_result_upload"] :inline_result_max_bytes 262144))
                 (first @writes)))
          (let [attempt (run-task ((:request-task (@runners "r")) {:op :upload :key ["s" 1 2 "t"]}))]
            (try
              (is (= negotiated? (= :upload (:op (last @writes)))))
              (when-not negotiated? (is (= :error (first (result attempt)))))
              (finally ((:cancel attempt)))))
          (finally ((:cancel! link))))))))

(deftest json-v2-handshake-directory-reports-and-request-pairing
  (let [runners (atom {}) reports (atom []) writes (atom []) closed (atom false)
        link (runner/json-connection
               {:report! #(swap! reports conj %)
                :connect! #(runner/connect! runners "authenticated-id" %)}
               (channel/text (fn [text success _] (swap! writes conj text) (success))
                             #(reset! closed true)))]
    (try
      ((:receive-text! link) (wire/encode {:kind "hello" :protocol 2 :device-name "Laptop" :directories ["/a"]}))
      (is (= {:kind "welcome" :protocol 2} (wire/decode (first @writes))))
      (is (= [{:device-name "Laptop" :directories ["/a"]}] @reports))
      (let [request-task (:request-task (get @runners "authenticated-id"))
            a (run-task (request-task {:op :context :query {:workdir "/a"}}))
            b (run-task (request-task {:op :poll :key ["s" 1 0 "tool"]}))
            [_ call-a call-b] (mapv wire/decode @writes)]
        (is (not= (:request-id call-a) (:request-id call-b)))
        (doseq [[call response] [[call-b {:state :running}] [call-a {:state :ok :skills []}]]]
          ((:receive-text! link) (wire/encode {:op :reply :request-id (:request-id call) :response response})))
        (is (= [:ok {:state :ok :skills []}] (result a)))
        (is (= [:ok {:state :running}] (result b))))
      ((:receive-text! link) (wire/encode {:kind "directories" :directories ["/b"]}))
      (is (= {:directories ["/b"]} (last @reports)))
      (finally ((:cancel! link))))
    (is @closed)
    (is (empty? @runners))))

(deftest external-agent-reports-do-not-reply
  (let [reports (atom []) writes (atom [])
        link (runner/json-connection
               {:report! (fn [_])
                :connect! #(runner/connect! (atom {}) "authenticated-id" %)
                :agent-report! #(swap! reports conj %)}
               (channel/text (fn [text success _] (swap! writes conj (wire/decode text)) (success))
                             (fn [])))
        updates [{:kind "item.delta" :item_id "attempt-a" :offset 0 :text "draft"}
                 {:kind "item.discard" :item_id "attempt-a"}
                 {:kind "item.final" :item_id "attempt-b" :text "confirmed"}]]
    (try
      ((:receive-text! link) (wire/encode {:kind "hello" :protocol 2}))
      (doseq [item updates]
        ((:receive-text! link) (wire/encode {:kind "agent.report" :execution_id "run" :item item})))
      (is (= updates (mapv :item @reports)))
      (is (= [{:kind "welcome" :protocol 2}] @writes))
      (finally ((:cancel! link))))))

(deftest v1-and-prehello-requests-are-rejected-with-upgrade
  (doseq [hello [{:kind "hello" :protocol 1} {:kind "execute" :sequence "1"}]]
    (let [writes (atom []) admitted (atom false) closed (atom false)
          link (runner/json-connection
                 {:report! (fn [_] (reset! admitted true)) :connect! (fn [& _] (reset! admitted true))}
                 (channel/text (fn [text success _] (swap! writes conj (wire/decode text)) (success))
                               #(reset! closed true)))]
      ((:receive-text! link) (wire/encode hello))
      (is (= "runner_upgrade_required" (:code (first @writes))))
      (is (not @admitted))
      (is @closed))))

(deftest json-wire-uses-literal-unicode
  (let [message {:kind "directories" :name "📌 中文" :directories []}
        encoded (wire/encode message)]
    (is (str/includes? encoded "📌 中文"))
    (is (= message (wire/decode encoded)))))

(deftest structured-image-contract-and-json-array-identity
  (let [message {:op :execute :request-id "attempt" :key ["session" 7 3 "tool"]
                 :request {:session-id "session" :runner-id "runner" :workdir "/w"
                           :call {:id "tool" :name "read_file" :args {:path "a"}}}}]
    (is (= message (wire/decode (wire/encode message)))))
  (doseq [[mime data] [["image/png" "AQID"] ["image/jpeg" "AQID"]
                      ["image/gif" "AQID"] ["image/webp" "AQID"]]]
    (let [result {:kind "succeeded" :output "image" :image {:name "x" :media_type mime :data_base64 data}}]
      (is (= result (wire/validate! result)))
      (is (= result (get-in (wire/decode (wire/encode {:op :reply :request-id "r" :response {:state :completed :result result}}))
                           [:response :result])))))
  ;; The full image contract matrix lives in agent-runner-wire's result-test.
  (doseq [image [false nil "invalid"
                {:name "x" :media_type "video/mp4" :data_base64 "AQID"}]]
    (is (thrown? Exception (wire/validate! {:kind "succeeded" :output "image" :image image}))))
  (is (thrown? Exception (wire/decode "{\"kind\":\"request\",\"op\":\"poll\"}")))
  (is (= {:kind "hello" :protocol 2} (wire/decode " \n{\"kind\":\"hello\",\"protocol\":2} \n")))
  (is (thrown? Exception (wire/decode "{\"kind\":\"hello\",\"protocol\":2}{}"))))

(deftest cancellation-and-disconnect-do-not-cross-connection-ownership
  (let [runners (atom {}) link (connect runners "r")
        request-task (:request-task (get @runners "r"))
        a (run-task (request-task {:op :poll :key "a"}))]
    (try
      ((:cancel a))
      (is (= :error (first (result a))))
      (is (false? @(:closed? link)))
      (is (thrown? clojure.lang.ExceptionInfo (connect runners "r")))
      (let [b (run-task (request-task {:op :poll :key "b"}))]
        ((:fail! link) (ex-info "Socket lost" {}))
        (is (= :error (first (result b))))
        (is (empty? @runners))
        (is @(:closed? link)))
      (let [next-link (connect runners "r")
            c (run-task ((:request-task (get @runners "r")) {:op :poll :key "c"}))]
        (try
          ((:receive! link) {:op :reply :request-id (:request-id (last @(:messages link)))
                            :response {:state :running}})
          (is (not (realized? (:done c))))
          ((:receive! next-link) {:op :reply :request-id (:request-id (last @(:messages next-link)))
                                 :response {:state :delivered}})
          (is (= [:ok {:state :delivered}] (result c)))
          (finally ((:cancel! next-link)))))
      (finally ((:cancel! link))))))
