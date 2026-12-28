(ns com.zihao.agent-rf2-chat-surface.host.intent-test
  (:require
   [clojure.test :refer [deftest is testing]]
   [com.zihao.agent-rf2-chat-surface.host.intent :as intent]
   [com.zihao.agent-rf2-chat-surface.host.model :as host]
   [com.zihao.agent-rf2-chat-surface.ui.thread-title.model :as title]))

(def db
  (host/ensure-host-config {}))

(deftest title-generation-targets-the-clicked-row-and-allows-retry-after-failure
  (let [state (assoc db :rf2/host {:kind :missionary :capabilities #{:generate-thread-title}}
                       :active-thread-id "active" :threads [{:id "active"} {:id "other"}])
        request (title/generate-title-intent state "other")
        pending (title/generate-title-requested state "other")
        failed (title/generate-title-failed pending {:intent request :error {:message "private diagnostic"}})
        done (title/generate-title-succeeded pending {:intent request :result {:title "Generated"}})]
    (is (= {:url "/api/sessions/other/generate-title" :method :post :body {}} (:request request)))
    (is (title/generating-thread? pending "other"))
    (is (nil? (title/generate-title-intent pending "other")))
    (is (= :thread/title-generation-failed (:generate-error (title/build-render-model
                                                           (assoc failed :active-thread-id "other")))))
    (is (= request (title/generate-title-intent failed "other")))
    (is (not (title/generating-thread? done "other")))
    (is (= [nil "Generated"] (mapv :title (:threads done))))
    (is (nil? (title/generate-title-intent db "other")))))

(deftest archive-thread-intents-require-the-archive-capability
  (testing "archive and unarchive send the session archive action"
    (let [archive-db (assoc db :rf2/host {:kind :missionary
                                         :capabilities #{:archive-thread}})]
      (is (= {:source :thread-selector
              :action "thread-selector/archive"
              :op "session/archive"
              :thread-id "t-1"
              :request {:url "/api/sessions/t-1/archive"
                        :method :post
                        :body {:archived true}}}
             (intent/archive-thread archive-db {:source :thread-selector
                                                :action "thread-selector/archive"
                                                :thread-id "t-1"})))
      (is (= {:url "/api/sessions/t-1/archive" :method :post
              :body {:archived false}}
             (:request (intent/unarchive-thread
                        archive-db
                        {:source :thread-selector
                         :action "thread-selector/archive"
                         :thread-id "t-1"}))))))
  (testing "a host without the capability cannot archive"
    (is (nil? (intent/archive-thread db {:source :thread-selector
                                         :action "thread-selector/archive"
                                         :thread-id "t-1"})))))

(deftest submit-and-cancel-send-session-requests
  (testing "submit posts the message body for the session"
    (is (= {:source :composer
            :action "composer/submit"
            :op "session/submit"
            :thread-id "t-1"
            :request {:url "/api/sessions/t-1/messages"
                      :method :post
                      :body {:text "hello" :image_ids ["upload-1"]}}}
           (intent/submit db
                          {:source :composer
                           :action "composer/submit"
                           :thread-id "t-1"
                           :text "hello"
                           :attachments [{:upload-id "upload-1"
                                          :name "diagram.png"}]}))))
  (testing "submit carries resolved context resources when the host supplies them"
    (is (= [{:resource "page"}]
           (get-in (intent/submit db
                                  {:source :composer
                                   :action "composer/submit"
                                   :thread-id "t-1"
                                   :text "hello"
                                   :attachments []
                                   :context-resources [{:resource "page"}]})
                   [:request :body :context_resources]))))
  (testing "cancel is reported only while a turn is running"
    (let [running {:active-thread-id "t-1"
                   :resources {[:rf.scope/global :agent/session {:session-id "t-1"}]
                               {:data {:turns {1 {:status :running}}}}}}]
      (is (= {:url "/api/sessions/t-1/cancel" :method :post :body {:turn_id 1}}
             (:request (intent/cancel running
                                      {:source :composer
                                       :action "composer/cancel"
                                       :thread-id "t-1"}))))
      (is (nil? (intent/cancel db {:source :composer
                                   :action "composer/cancel"
                                   :thread-id "t-1"}))))))

(deftest submit-targets-the-running-external-turn-with-steer
  (let [path [:resources [:rf.scope/global :agent/session {:session-id "t-1"}] :data :current-turn]
        running (-> db
                    (assoc :active-thread-id "t-1")
                    (update-in [:rf2/host :capabilities] conj :steer)
                    (assoc-in path [4 {:status :running :external? true}]))
        params {:source :composer :action "composer/submit" :thread-id "t-1" :text "Change course"}]
    (is (= {:url "/api/sessions/t-1/steer" :method :post :body {:turn-id 4 :text "Change course"}}
           (:request (intent/submit running params))))
    (is (nil? (intent/submit running (assoc params :attachments [{:upload-id "image"}]))))
    (is (= "/api/sessions/t-1/messages"
           (get-in (intent/submit (assoc-in running path [4 {:status :running}]) params) [:request :url])))))

(deftest thread-actions-send-session-requests
  (testing "rename posts the new title"
    (is (= {:url "/api/sessions/t-1/rename" :method :post :body {:title "Renamed"}}
           (:request (intent/rename-thread db
                                           {:source :thread-title
                                            :action "thread-title/submit-edit"
                                            :thread-id "t-1"
                                            :title "Renamed"})))))
  (testing "copy-step-reference stays local and never sends a request"
    (is (= {:source :conversation
            :action "conversation/copy-step-reference"
            :thread-id "t-1"
            :step-id "s-1"
            :step-reference "t-1#s-1"}
           (intent/copy-step-reference db
                                       {:source :conversation
                                        :action "conversation/copy-step-reference"
                                        :thread-id "t-1"
                                        :step-id "s-1"
                                        :step-reference "t-1#s-1"})))))

(deftest actions-without-a-session-endpoint-stay-unavailable
  (doseq [[f params] [[intent/retry {:thread-id "t-1" :step-id "s-1"}]
                      [intent/regenerate {:thread-id "t-1" :step-id "s-1"}]
                      [intent/truncate {:thread-id "t-1" :step-id "s-1"}]
                      [intent/fork {:thread-id "t-1" :step-id "s-1" :turn-index 0}]
                      [intent/enhance-diff {:thread-id "t-1" :old "a" :new "b"}]
                      [intent/generate-thread-title {:thread-id "t-1"}]]]
    (is (nil? (f db params)))))

(deftest unsupported-host-intents-do-not-produce-requests
  (let [no-submit-db (host/ensure-host-config
                      {:rf2/host {:kind :missionary
                                  :capabilities #{:cancel}}})]
    (is (nil? (intent/submit no-submit-db
                             {:source :composer
                              :action "composer/submit"
                              :thread-id "t-1"
                              :text "hello"
                              :attachments []})))))
