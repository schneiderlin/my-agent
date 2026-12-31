(ns com.zihao.my-agent-missionary.external-provider-test
  (:require [clojure.test :refer [deftest is testing]]
            [com.zihao.agent-db.interface :as db]
            [com.zihao.agent-inbox.interface.datalevin :as inbox]
            [com.zihao.agent-outbox.interface :as outbox]
            [com.zihao.agent-thread-directory.interface :as directory]
            [com.zihao.my-agent-missionary.candidate :as candidate]
            [com.zihao.my-agent-missionary.external-provider :as provider]
            [com.zihao.my-agent-missionary.native-delivery :as native]
            [com.zihao.my-agent-missionary.provider-client :as client]
            [com.zihao.my-agent-missionary.spaces.conversation :as conversation]
            [datalevin.core :as d])
  (:import [java.nio.file Files]))

(defn- with-store [f]
  (let [root (.toFile (Files/createTempDirectory "external-provider"
                                                  (make-array java.nio.file.attribute.FileAttribute 0)))
        conn (db/open! root candidate/declarations candidate/migrations nil)]
    (try
      (d/transact! conn [{:user/id "u" :user/active? true}
                         {:thread/id "main"
                          :thread/owner [:user/id "u"]
                          :thread/handle-key ["u" "main"]
                          :thread/provider :native
                          :thread/creation :ready
                          :thread/kind :personal
                          :thread/title "Main"
                          :thread/control {}
                          :thread/created-at 1}])
      (f conn)
      (finally
        (db/close! conn)
        (doseq [file (reverse (file-seq root))] (.delete file))))))

(def parent {:session-id "main" :config {:user-id "u"}})
(def provider {:provider-id :vendor})

(deftest spawn-enqueues-create-before-task
  (with-store
    (fn [conn]
      (let [receipt (provider/spawn-thread!
                      {:conn conn :provider provider}
                      parent
                      {:name "worker" :task "do work"}
                      {:turn 1 :round 0}
                      {:id "call-1"})
            target-id (:thread-id receipt)
            target (d/entity @conn [:thread/id target-id])
            pending (outbox/pending @conn)
            requests (filterv #(= target-id (:to (:outbox/request %))) pending)
            ops (mapv #(get-in % [:outbox/request :op]) requests)
            calls (mapv :outbox/call requests)
            messages (mapv #(get-in % [:outbox/request :message]) requests)]
        (is (= "worker" (:handle receipt)))
        (is (= :vendor (:thread/provider target)))
        (is (= :creating (:thread/creation target)))
        (is (= [:spawn :send] ops))
        (is (not= (first calls) (second calls)))
        (is (= [{} {:text "do work"
                    :origin {:turn 1 :round 0 :tool-call-id "call-1"}}] messages))
        (testing "the same handle can receive more mail while creating"
          (let [sent (provider/send-message!
                       {:conn conn :provider provider}
                       {:user-id "u" :from-thread "main" :to "worker"
                        :text "more" :context {:turn 1 :round 0}
                        :call {:id "call-2"}})]
            (is (= target-id (:thread-id sent)))
            (is (= 3 (count (filter #(= target-id (:to (:outbox/request %)))
                                    (outbox/pending @conn)))))))))))

(deftest reader-returns-neutral-page-and-marks-archived
  (with-store
    (fn [conn]
      (let [receipt (provider/spawn-thread! {:conn conn :provider provider} parent
                                               {:name "worker" :task "work"}
                                               {:turn 1 :round 0} {:id "call-1"})
            id (:thread-id receipt)
            page {"messages" [{"id" "m1" "seq" 1 "sender" "user" "text" "hi"}]
                  "next_cursor" 1 "has_more" false "stale" false
                  "read_only" true "archived" true}]
        (with-redefs [client/read-thread (fn [_ _ _] {:status 200 :body page})]
          (is (= page ((provider/reader conn provider) id {:since 0})))
          (is (true? (:thread/archived? (d/entity @conn [:thread/id id])))))))))

(deftest inbound-reply-becomes-agent-mail-and-is-idempotent
  (with-store
    (fn [conn]
      (let [receipt (provider/spawn-thread! {:conn conn :provider provider} parent
                                               {:name "worker" :task "work"}
                                               {:turn 1 :round 0} {:id "call-1"})
            worker-id (:thread-id receipt)
            event {"id" "evt-1" "thread_id" worker-id "to" "main"
                   "text" "回信" "created_at" 123}
            sessions {:session-for! (fn [_] nil)}
            host {:conn conn :sessions sessions}]
        (with-redefs [conversation/wake! (fn [_ _] nil)]
          ((var-get #'provider/deliver-inbound!) host provider event)
          ((var-get #'provider/deliver-inbound!) host provider event))
        (let [pending (inbox/pending @conn "main")]
          (is (= 1 (count pending)))
          (is (= :agent (:kind (first pending))))
          (is (= "回信" (get-in (first pending) [:message :text])))
          (is (= "worker" (get-in (first pending) [:message :source :handle]))))))))

(deftest external-outbox-delivery-and-worker-dispatch
  (with-store
    (fn [conn]
      (let [receipt (provider/spawn-thread! {:conn conn :provider provider} parent
                                               {:name "worker" :task "work"}
                                               {:turn 1 :round 0} {:id "call-1"})
            id (:thread-id receipt)
            client-provider {:provider-id :vendor
                             :client {:socket "/tmp/fake-provider.sock"}}]
        (testing "create maps a 200 accepted response to Outbox accepted"
          (with-redefs [client/create-thread!
                        (fn [_ body]
                          (is (= id (get body "local_thread_id")))
                          {:status 200 :body {"status" "accepted"}})]
            (let [outcome ((var-get #'provider/deliver-external!)
                           {:conn conn :provider client-provider}
                           {:op :spawn :to id :request-id "req-create"})]
              (is (= :accepted (:status outcome)))
              (is (= :create (:at outcome))))))

        (testing "send maps a 409 to an explicit rejection"
          (with-redefs [client/send-message!
                        (fn [_ local-id body]
                          (is (= id local-id))
                          (is (= "main" (get body "from_handle")))
                          (is (= "hi" (get body "text")))
                          {:status 409 :body {"status" "rejected"
                                              "reason" "thread_read_only"}})]
            (let [outcome ((var-get #'provider/deliver-external!)
                           {:conn conn :provider client-provider}
                           {:op :send :to id :from "main" :request-id "req-send"
                            :message {:text "hi"}})]
              (is (= :rejected (:status outcome)))
              (is (= :thread_read_only (:reason outcome))))))

        (testing "worker keeps Native path and dispatches external request"
          (let [native-calls (atom 0)]
            (with-redefs [native/worker
                          (fn [_ _]
                            {:deliver! (fn [_] (swap! native-calls inc)
                                         {:status :accepted})
                             :replayable? (fn [_] false)
                             :notify-sender! nil
                             :on-settle! nil})
                          client/send-message!
                          (fn [_ _ _] {:status 200 :body {"status" "accepted"}})]
              (let [w (provider/worker {:conn conn
                                        :external-provider client-provider} println)
                    outcome ((:deliver! w)
                             {:provider :vendor :op :send :to id :from "main"
                              :request-id "req-worker" :message {:text "hi"}})]
                (is (= :accepted (:status outcome)))
                (is (= 0 @native-calls))
                ((:deliver! w) {:provider :native :op :send})
                (is (= 1 @native-calls))))))))))

(deftest outbound-attachment-is-uploaded-before-queueing
  (with-store
    (fn [conn]
      (let [receipt (provider/spawn-thread! {:conn conn :provider provider} parent
                                               {:name "worker" :task "work"}
                                               {:turn 1 :round 0} {:id "call-1"})
            target-id (:thread-id receipt)
            upload (atom nil)
            media {:read! (fn [_ id]
                            (is (= "local-image" id))
                            {:name "pic.png" :media_type "image/png"
                             :bytes (.getBytes "img" "UTF-8")})}
            client-provider {:provider-id :vendor :client {:socket "x"}}]
        (with-redefs [client/upload-attachment!
                      (fn [_ body]
                        (reset! upload body)
                        {:status 200 :body {"id" "att-1"}})]
          (provider/send-message!
            {:conn conn :provider client-provider :media media}
            {:user-id "u" :from-thread "main" :to "worker"
             :text "see image" :attachments ["local-image"]
             :context {:turn 1 :round 0} :call {:id "call-att-out"}}))
        (is (= "u" (get @upload "owner")))
        (is (= "pic.png" (get @upload "name")))
        (is (= "image/png" (get @upload "mime_type")))
        (let [pending (filter #(= target-id (:to (:outbox/request %))) (outbox/pending @conn))
              send-request (first (filter #(= "see image"
                                              (get-in % [:outbox/request :message :text]))
                                          pending))]
          (is (= ["att-1"] (get-in send-request [:outbox/request :message :attachments]))))))))

(deftest inbound-attachments-are-projected-to-mails
  (with-store
    (fn [conn]
      (let [receipt (provider/spawn-thread! {:conn conn :provider provider} parent
                                               {:name "worker" :task "work"}
                                               {:turn 1 :round 0} {:id "call-1"})
            worker-id (:thread-id receipt)
            media {:upload! (fn [_ image]
                              {:id "img-1" :name (:name image)
                               :media_type (:media_type image)})}
            cprov {:provider-id :vendor :client {:socket "x"}}
            event {"id" "evt-img" "thread_id" worker-id "to" "main"
                   "text" "see attachments" "created_at" 123
                   "attachments" [{"id" "att-img" "name" "pic.png"
                                   "mime_type" "image/png" "size" 3}
                                  {"id" "att-doc" "name" "doc.pdf"
                                   "mime_type" "application/pdf" "size" 4}]}]
        (with-redefs [client/download-attachment
                      (fn [_ id]
                        (is (= "att-img" id))
                        {:status 200 :body {"id" id "data_base64" "YWJj"}})
                      conversation/wake! (fn [_ _] nil)]
          ((var-get #'provider/deliver-inbound!)
           {:conn conn
            :sessions {:session-for! (fn [_] nil)}
            :media media}
           cprov
           event))
        (let [message (:message (first (inbox/pending @conn "main")))]
          (is (= "see attachments" (:text message)))
          (is (= [{:id "img-1" :name "pic.png" :media_type "image/png"}]
                 (:images message)))
          (is (= [{:id "att-doc" :mime "application/pdf" :name "doc.pdf"}]
                 (:attachments message))))))))
