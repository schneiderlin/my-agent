(ns com.zihao.my-agent-missionary.http-test
  (:require [clojure.test :refer [deftest is testing]]
            [clojure.data.json :as json]
            [clojure.java.io :as io]
            [com.zihao.agent-account.interface :as account]
            [com.zihao.my-agent-missionary.http :as http]
            [com.zihao.my-agent-missionary.runner-plugins :as runner-plugins]
            [missionary.core :as m])
  (:import [java.nio.file Files]
           [java.nio.file.attribute FileAttribute]))

(deftest result-upload-requires-runner-identity-and-preserves-the-body
  (let [body (java.io.ByteArrayInputStream. (.getBytes "{}"))
        received (atom [])
        host {:sessions {:receive-upload! (fn [& args] (swap! received conj args) {:status 204})}}
        send! (fn [auth]
                (let [reply (promise)]
                  (http/handler host {:request-method :put :uri "/api/runner/results/b4b77077-1c9a-4d99-bb72-d910e23edc19"
                                      :headers {"authorization" auth "content-length" "2"} :body body}
                                #(deliver reply %) #(deliver reply %))
                  (:status (deref reply 1000 nil))))]
    (with-redefs [account/handler (constantly nil)
                  account/runner-identity! (fn [_ req]
                                             (if (= "Bearer valid" (get-in req [:headers "authorization"]))
                                               {:runner_id "owned"}
                                               (throw (ex-info "Denied" {:status 401 :code :unauthorized}))))]
      (is (= 401 (send! nil)))
      (is (= 204 (send! "Bearer valid")))
      (is (= [["owned" "b4b77077-1c9a-4d99-bb72-d910e23edc19" 2 body]] @received)))))

(deftest official-plugin-catalogue-only-exposes-published-packages
  (let [root (.toFile (Files/createTempDirectory "official-plugins" (make-array FileAttribute 0)))
        file (io/file root "countdown-1.0.0-macos-arm64.zip")
        docx (io/file root "docx-1.0.0-windows-x64.zip")
        pdf (io/file root "pdf-1.0.0-windows-x64.zip")
        unlisted (io/file root "other.zip")]
    (try
      (spit file "abc")
      (spit docx "word")
      (spit pdf "pdf")
      (spit unlisted "unlisted")
      (let [host {:plugin-catalogue (runner-plugins/open root)}
            call (fn [uri & [authorized?]]
                   (let [reply (promise)]
                     (http/handler host {:uri uri :request-method :get :authorized? authorized?}
                                   #(deliver reply %) #(deliver reply %))
                     @reply))]
        (with-redefs [account/handler (fn [_ _] nil)
                      account/browser-identity! (fn [_ request]
                                                  (if (:authorized? request)
                                                    {:user_id "owner"}
                                                    (throw (ex-info "Unauthorized" {:status 401 :code :unauthorized}))))]
          (is (= 401 (:status (call "/api/plugins"))))
          (is (true? (get (json/read-str (:body (call "/api/runtime" true))) "runner_plugins")))
          (let [catalogue (call "/api/plugins" true)
                [{:keys [id packages]} word pdf-plugin] (:plugins (json/read-str (:body catalogue) :key-fn keyword))
                [{:keys [url] :as package}] packages
                download (call url)]
            (is (= 200 (:status catalogue)))
            (is (= "countdown" id))
            (is (= [{:os "macos" :arch "arm64" :size 3
                     :sha256 "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
                     :url "/runner-plugins/countdown-1.0.0-macos-arm64.zip"}]
                   [package]))
            (is (= 200 (:status download)))
            (is (= "abc" (slurp (:body download))))
            (is (= "docx" (:id word)))
            (is (= "word" (slurp (:body (call (get-in word [:packages 0 :url]))))))
            (is (= 404 (:status (call "/runner-plugins/docx-1.0.0-macos-arm64.zip"))))
            (is (= "pdf" (:id pdf-plugin)))
            (is (= "pdf" (slurp (:body (call (get-in pdf-plugin [:packages 0 :url]))))))
            (is (= 404 (:status (call "/runner-plugins/other.zip")))))))
      (finally (doseq [file (reverse (file-seq root))] (io/delete-file file true))))))

(deftest plugin-install-only-dispatches-official-packages-to-owned-runners
  (let [published {:id "example" :version "1.0.0" :packages [{:url "/runner-plugins/official.zip"}]}
        calls (atom [])
        host {:plugin-catalogue {:list {:plugins [published]}}
              :catalogue {:for-user (fn [uid] {:snapshot #(if (= uid "owner") {"r1" {}} {})})}
              :runners (atom {"r1" {:request-task (fn [request]
                                                    (m/sp (swap! calls conj request) {:state :ok}))}})}
        request! (fn [uid plugin]
                   (let [result (promise)]
                     (with-redefs [account/handler (fn [_ _] nil)
                                   account/require-origin! (fn [_ _] nil)
                                   account/browser-identity! (fn [_ _] {:user_id uid})]
                       (http/handler host {:uri "/api/runners/r1/plugins" :request-method :post
                                           :headers {"content-type" "application/json"}
                                           :body (json/write-str {:plugin_id plugin :url "https://untrusted.example/other.zip"})}
                                     #(deliver result %) #(deliver result %)))
                     (deref result 2000 nil)))]
    (is (= 404 (:status (request! "other" "example"))))
    (is (= 404 (:status (request! "owner" "unknown"))))
    (is (= 200 (:status (request! "owner" "example"))))
    (is (= [{:op :plugin-install :query published}] @calls))))

(deftest session-paths-decode-opaque-ids-once
  (with-redefs [account/handler (fn [_ _] nil)
                account/browser-identity! (fn [_ _] {:user_id "owner"})
                account/require-origin! (fn [_ _] nil)]
    (doseq [[encoded expected] [["server-search%3A%5B%22parent%22%2C%22tool%22%5D"
                                 "server-search:[\"parent\",\"tool\"]"]
                                ["a+b%20c%2520%3F%23%E4%B8%AD" "a+b c%20?#中"]]
            [method action] [[:get nil] [:post "rename"]]]
      (let [result (promise)
            product {:metadata! (fn [uid id] {:uid uid :id id})
                     :rename-task (fn [uid id title]
                                    (m/sp
                                      (is (= ["owner" expected "renamed"] [uid id title]))
                                      {:updated true}))}]
        (http/handler {:product product}
                      {:uri (str "/api/sessions/" encoded (when action (str "/" action)))
                       :request-method method :headers {"content-type" "application/json"}
                       :body "{\"title\":\"renamed\"}"}
                      #(deliver result %) #(deliver result %))
        (is (= 200 (:status @result)))
        (when (= :get method)
          (is (= {"uid" "owner" "id" expected} (json/read-str (:body @result)))))))))

(deftest model-selection-uses-the-authenticated-owner-and-nullable-effort
  (with-redefs [account/handler (fn [_ _] nil)
                account/browser-identity! (fn [_ _] {:user_id "owner"})
                account/require-origin! (fn [_ _] nil)]
    (let [result (promise)
          product {:select-model-task (fn [uid id data]
                                        (m/sp
                                          (is (= ["owner" "a+b" {:model_id "m" :reasoning_effort nil}]
                                                 [uid id data]))
                                          {:ok true}))}]
      (http/handler {:product product}
                    {:uri "/api/sessions/a+b/model" :request-method :post
                     :headers {"content-type" "application/json"}
                     :body "{\"model_id\":\"m\",\"reasoning_effort\":null}"}
                    #(deliver result %) #(deliver result %))
      (is (= 200 (:status @result)))
      (is (= {"ok" true} (json/read-str (:body @result)))))))

(deftest malformed-session-path-is-a-client-error
  (with-redefs [account/handler (fn [_ _] nil)
                account/browser-identity! (fn [_ _] {:user_id "owner"})]
    (doseq [encoded ["bad%" "bad%ZZ"]]
      (let [result (promise)]
        (http/handler {} {:uri (str "/api/sessions/" encoded) :request-method :get}
                      #(deliver result %) #(deliver result %))
        (is (= 400 (:status @result)))
        (is (= {"error" {"code" "invalid_request"}} (json/read-str (:body @result))))))))

(deftest administrator-console-paths-are-routed-with-origin-and-auth
  (with-redefs [account/handler (fn [_ _] nil)
                account/browser-identity! (fn [_ _] {:user_id "root"})
                account/require-origin! (fn [_ request]
                                          (when (nil? (get-in request [:headers "origin"]))
                                            (throw (ex-info "invalid_origin" {:status 403 :code :invalid_origin}))))]
    (let [seen (atom [])
          admin-handler (fn [actor request]
                          (swap! seen conj [actor (:uri request) (:request-method request)])
                          (http/response 200 {:ok true}))
          call (fn [request]
                 (let [result (promise)]
                   (http/handler {:admin-handler admin-handler} request
                                 #(deliver result %) #(deliver result %))
                   @result))]
      ;; Reads reach the console with the authenticated actor.
      (is (= 200 (:status (call {:uri "/api/admin/accounts" :request-method :get}))))
      (is (= [["root" "/api/admin/accounts" :get]] @seen))
      ;; Writes keep the same-origin requirement the other product writes have.
      (is (= 403 (:status (call {:uri "/api/admin/account/label"
                                 :request-method :post
                                 :headers {"content-type" "application/json"}
                                 :body "{}"}))))
      (is (= 200 (:status (call {:uri "/api/admin/account/label"
                                 :request-method :post
                                 :headers {"content-type" "application/json"
                                           "origin" "https://app.example"}
                                 :body "{}"}))))
      ;; Without a console handler the paths stay unknown, never silently public.
      (let [result (promise)]
        (http/handler {} {:uri "/api/admin/accounts" :request-method :get}
                      #(deliver result %) #(deliver result %))
        (is (= 404 (:status @result)))))))
(deftest graph-read-is-account-scoped-and-unknown-without-a-surface
  (with-redefs [account/handler (fn [_ _] nil)
                account/browser-identity! (fn [_ _] {:user_id "owner"})
                account/require-origin! (fn [_ _] nil)]
    (let [call (fn [deps request]
                 (let [result (promise)]
                   (http/handler deps request #(deliver result %) #(deliver result %))
                   @result))
          seen (atom nil)
          surface {:graph-snapshot (fn [uid]
                                     (reset! seen uid)
                                     {"propositions" [] "sessions" {}})}]
      (testing "the account's own snapshot is served unchanged"
        (let [response (call surface {:uri "/api/graph" :request-method :get})]
          (is (= 200 (:status response)))
          (is (= "owner" @seen))
          (is (= {"propositions" [] "sessions" {}} (json/read-str (:body response))))))
      (testing "reading the graph never accepts a write"
        (is (= 404 (:status (call surface {:uri "/api/graph" :request-method :post
                                           :headers {"content-type" "application/json"}
                                           :body "{}"})))))
      (testing "a host without a graph surface keeps the path unknown"
        (is (= 404 (:status (call {} {:uri "/api/graph" :request-method :get}))))))))
(deftest extraction-settings-routes-pass-the-authenticated-account-through
  (with-redefs [account/handler (fn [_ _] nil)
                account/browser-identity! (fn [_ _] {:user_id "owner"})
                account/require-origin! (fn [_ _] nil)]
    (let [call (fn [deps request]
                 (let [result (promise)]
                   (http/handler deps request #(deliver result %) #(deliver result %))
                   @result))
          seen (atom [])
          settings {:slots (fn [uid] (swap! seen conj [:slots uid]) {:extractor "model-a"})
                    :save-slots! (fn [uid slots] (swap! seen conj [:save uid slots]) slots)
                    :history (fn [uid] (swap! seen conj [:history uid]) [{"id" "run-1"}])}
          extraction {:status (fn [uid] (swap! seen conj [:status uid])
                                {:extractions [{:id "run-1"}]})}]
      (testing "the configured slots are read for this account"
        (let [response (call {:graph-settings settings}
                             {:uri "/api/graph/models" :request-method :get})]
          (is (= 200 (:status response)))
          (is (= [[:slots "owner"]] @seen))
          (is (= {"extractor" "model-a"} (json/read-str (:body response))))))
      (testing "saving translates the wire ids and keeps the account"
        (reset! seen [])
        (let [response (call {:graph-settings settings}
                             {:uri "/api/graph/models" :request-method :put
                              :headers {"content-type" "application/json"}
                              :body "{\"extractor_model_id\":\"model-a\",\"auditor_model_id\":\"model-b\"}"})]
          (is (= 200 (:status response)))
          (is (= [[:save "owner" {:extractor "model-a" :auditor "model-b"}]] @seen))))
      (testing "status answers one list of extraction values"
        (reset! seen [])
        (let [response (call {:graph-extraction extraction}
                             {:uri "/api/graph/status" :request-method :get})]
          (is (= 200 (:status response)))
          (is (= {"extractions" [{"id" "run-1"}]} (json/read-str (:body response)))
              "live runs and terminal history are one shape, not two keys")
          (is (= [[:status "owner"]] @seen))))
      (testing "a host without extraction settings keeps both paths unknown"
        (is (= 404 (:status (call {} {:uri "/api/graph/models" :request-method :get}))))
        (is (= 404 (:status (call {} {:uri "/api/graph/status" :request-method :get}))))))))

(deftest graph-extraction-routes-are-account-scoped-product-commands
  (with-redefs [account/handler (fn [_ _] nil)
                account/browser-identity! (fn [_ _] {:user_id "owner"})
                account/require-origin! (fn [_ _] nil)]
    (let [seen (atom [])
          extraction {:extract! (fn [uid data] (swap! seen conj [:extract uid data])
                                  {:status "started" :extraction {:id "run-1"}})
                      :abort! (fn [uid data] (swap! seen conj [:abort uid data])
                                {:cancelled true :extraction {:id "run-1"}})
                      :retry! (fn [uid data] (swap! seen conj [:retry uid data])
                                {:status "started" :extraction {:id "run-2"}})
                      :status (fn [uid] (swap! seen conj [:status uid]) {:extractions []})
                      :coverage (fn [uid source-id] (swap! seen conj [:coverage uid source-id])
                                  {:slots 3 :covered 1 :uncovered 2
                                   :tokens {:covered 10 :uncovered 20}
                                   :next-batch {:index 1 :of 1}
                                   :state :partial})}
          call (fn [deps request]
                 (let [result (promise)]
                   (http/handler deps request #(deliver result %) #(deliver result %))
                   @result))
          post (fn [uri body]
                 (call {:graph-extraction extraction}
                       {:uri uri :request-method :post
                        :headers {"content-type" "application/json"}
                        :body (json/write-str body)}))]
      (testing "extract starts one source with the authenticated account"
        (let [response (post "/api/graph/extract" {:thread-id "thread-1"})]
          (is (= 200 (:status response)))
          (is (= {"status" "started" "extraction" {"id" "run-1"}}
                 (json/read-str (:body response))))
          (is (= [[:extract "owner" {:thread-id "thread-1"}]] @seen))))
      (testing "abort and retry are the same kind of command"
        (reset! seen [])
        (is (= 200 (:status (post "/api/graph/abort" {:source-id "thread-1"}))))
        (is (= 200 (:status (post "/api/graph/retry" {:history-id "run-1"}))))
        (is (= [[:abort "owner" {:source-id "thread-1"}]
                [:retry "owner" {:history-id "run-1"}]]
               @seen)))
      (testing "status and coverage are the two reads"
        (reset! seen [])
        (is (= {"extractions" []}
               (json/read-str (:body (call {:graph-extraction extraction}
                                           {:uri "/api/graph/status" :request-method :get})))))
        (let [response (call {:graph-extraction extraction}
                             {:uri "/api/graph/coverage"
                              :request-method :get
                              :query-string "source-id=server-search%3A%5B%22a%22%5D%2Bb"})]
          (is (= 200 (:status response)))
          (is (= "partial" (get (json/read-str (:body response)) "state")))
          (is (= [[:status "owner"]
                  [:coverage "owner" "server-search:[\"a\"]+b"]] @seen)
              "the source id is decoded once, literal plus included")))
      (testing "a missing query or body is a client error"
        (is (= 400 (:status (call {:graph-extraction extraction}
                                  {:uri "/api/graph/coverage" :request-method :get}))))
        (is (= 415 (:status (call {:graph-extraction extraction}
                                  {:uri "/api/graph/extract" :request-method :post
                                   :body "{}"}))))
      (testing "a host without extraction keeps every path unknown"
        (doseq [[uri method] [["/api/graph/extract" :post]
                              ["/api/graph/abort" :post]
                              ["/api/graph/retry" :post]
                              ["/api/graph/coverage" :get]]]
          (is (= 404 (:status (call {} {:uri uri :request-method method
                                        :headers {"content-type" "application/json"}
                                        :body "{}"}))))))
      (testing "the refusal a command answers keeps its status"
        (is (= 422 (:status (http/error-response
                             (ex-info "graph_models_missing"
                                      {:status 422 :code :graph_models_missing})))))
        (is (= 409 (:status (http/error-response (ex-info "busy" {:status 409 :code :busy})))))
        (is (= 404 (:status (http/error-response
                             (ex-info "graph_run_not_found"
                                      {:status 404 :code :graph_run_not_found}))))))))))
(deftest thread-tag-paths-are-account-scoped-product-commands
  (with-redefs [account/handler (fn [_ _] nil)
                account/browser-identity! (fn [_ _] {:user_id "owner"})
                account/require-origin! (fn [_ request]
                                          (when (nil? (get-in request [:headers "origin"]))
                                            (throw (ex-info "invalid_origin"
                                                            {:status 403 :code :invalid_origin}))))]
    (let [seen (atom [])
          product {:tags! (fn [uid] (swap! seen conj [:list uid]) [{:id "t1" :name "alpha" :color "red"}])
                   :create-tag! (fn [uid data] (swap! seen conj [:create uid data])
                                             {:id "t2" :name (:name data) :color (:color data)})
                   :update-tag! (fn [uid id data] (swap! seen conj [:update uid id data])
                                             {:id id :name (:name data) :color "gray"})
                   :delete-tag! (fn [uid id] (swap! seen conj [:delete uid id])
                                          {:deleted true :thread-ids ["a"]})
                   :set-thread-tags! (fn [uid id data] (swap! seen conj [:set uid id data])
                                                  {:tag-ids (:tag_ids data)})}
          call (fn [request]
                 (let [result (promise)]
                   (http/handler {:product product :tag-colors ["gray" "red"]} request
                                 #(deliver result %) #(deliver result %))
                   @result))
          write (fn [uri method body]
                  (call {:uri uri :request-method method
                         :headers {"content-type" "application/json"
                                   "origin" "https://app.example"}
                         :body (json/write-str body)}))]
      (testing "the catalog reads with the Server's palette"
        (let [result (call {:uri "/api/tags" :request-method :get})]
          (is (= 200 (:status result)))
          (is (= {"tags" [{"id" "t1" "name" "alpha" "color" "red"}]
                  "colors" ["gray" "red"]}
                 (json/read-str (:body result))))))
      (testing "vocabulary writes and a Thread's tag set are product commands"
        (let [created (write "/api/tags" :post {"name" "beta" "color" "blue"})
              updated (write "/api/tags/t2" :patch {"name" "gamma"})
              deleted (write "/api/tags/t2" :delete {})
              assigned (write "/api/sessions/s1/tags" :put {"tag_ids" ["t1" "t2"]})]
          (is (= 201 (:status created)))
          (is (= {"tag" {"id" "t2" "name" "beta" "color" "blue"}}
                 (json/read-str (:body created))))
          (is (= 200 (:status updated)))
          (is (= 200 (:status deleted)))
          (is (= {"deleted" true "thread_ids" ["a"]} (json/read-str (:body deleted))))
          (is (= {"tag_ids" ["t1" "t2"]} (json/read-str (:body assigned))))
          (is (= [[:list "owner"]
                  [:create "owner" {:name "beta" :color "blue"}]
                  [:update "owner" "t2" {:name "gamma"}]
                  [:delete "owner" "t2"]
                  [:set "owner" "s1" {:tag_ids ["t1" "t2"]}]]
                 @seen))))
      (testing "a tag write keeps the same-origin requirement"
        (is (= 403 (:status (call {:uri "/api/tags" :request-method :post
                                   :headers {"content-type" "application/json"}
                                   :body "{\"name\":\"beta\"}"})))))
      (testing "tag errors keep their product status"
        (is (= 409 (:status (http/error-response (ex-info "tag_exists" {:code :tag_exists})))))
        (is (= 422 (:status (http/error-response (ex-info "invalid_tag" {:code :invalid_tag})))))
        (is (= 404 (:status (http/error-response (ex-info "tag_not_found" {:code :tag_not_found})))))))))

(deftest lite-retries-the-paused-round-by-identity
  (with-redefs [account/browser-identity! (fn [_ _] {:user_id "owner"})]
    (let [snapshot {:kind :snapshot :status :paused
                    :turns {7 {:status :paused :rounds {3 {:status :failed} 2 {:status :done}}}
                            6 {:status :done :rounds {4 {:status :failed}}}}}
          session (atom snapshot)
          seen (atom [])
          product {:metadata! (fn [_ _] {:summary {:title "Lite"}})
                   :flow-for (fn [_ _] (m/seed [@session]))
                   :retry-task (fn [uid id turn round]
                                 (m/sp
                                   (swap! seen conj [uid id turn round])
                                   (when-not (= :paused (:status @session))
                                     (throw (ex-info "Round no longer paused" {:code :retry_conflict})))
                                   (swap! session assoc :status :running)))}
          call (fn [request]
                 (let [result (promise)]
                   (http/handler {:accounts {:origin "https://app.example"} :product product}
                                 (assoc request :query-string "thread=a%2Bb")
                                 #(deliver result %) #(deliver result %))
                   (deref result 1000 nil)))
          post {:uri "/lite/retry" :request-method :post :body "turn_id=7&round_id=3"
                :headers {"content-type" "application/x-www-form-urlencoded"
                          "origin" "https://app.example"}}
          retry-form (fn [uri headers]
                       (re-find #"action='(/lite/retry\?thread=a%2Bb)' method='post'><input type='hidden' name='turn_id' value='(\d+)'><input type='hidden' name='round_id' value='(\d+)'"
                                (:body (call {:uri uri :request-method :get :headers headers}))))]
      (doseq [[uri headers] [["/lite" {}] ["/lite/updates" {"x-lite-version" "old"}]]]
        (is (= ["/lite/retry?thread=a%2Bb" "7" "3"] (some-> (retry-form uri headers) rest))))
      (swap! session assoc-in [:metadata :config :read-only?] true)
      (is (nil? (retry-form "/lite" {})))
      (reset! session snapshot)
      (is (= 403 (:status (call (assoc-in post [:headers "origin"] "https://elsewhere.example")))))
      (is (= 400 (:status (call (assoc post :body "turn_id=7&round_id=-3")))))
      (let [response (call post)]
        (is (= [303 "/lite?thread=a%2Bb"] [(:status response) (get-in response [:headers "location"])])))
      (is (= [["owner" "a+b" 7 3]] @seen))
      (is (nil? (retry-form "/lite" {})))
      (is (= 409 (:status (call post)))))))
