(ns com.zihao.my-agent-missionary.external-provider
  "Neutral Provider-service integration for external Threads.

   The local Thread directory remains the identity authority; bindings,
   accounts and message cache are owned by the external Provider service.
   This namespace only speaks the neutral UDS JSON protocol."
  (:require [clojure.data.json :as json]
            [clojure.string :as str]
            [com.zihao.agent-collaboration.interface :as collaboration]
            [com.zihao.agent-inbox.interface.datalevin :as inbox]
            [com.zihao.agent-session.interface.datalevin :as sessions]
            [com.zihao.agent-thread-directory.interface :as directory]
            [com.zihao.my-agent-missionary.native-delivery :as native]
            [com.zihao.my-agent-missionary.provider-client :as client]
            [com.zihao.my-agent-missionary.spaces.conversation :as conversation]
            [datalevin.core :as d])
  (:import (java.util Base64)))

(defn from-env []
  (when-let [socket (not-empty (System/getenv "MY_AGENT_PROVIDER_SOCKET"))]
    (let [provider-id (keyword (or (not-empty (System/getenv "MY_AGENT_PROVIDER_ID"))
                                   "external"))
          poll-ms (or (some-> (System/getenv "MY_AGENT_PROVIDER_POLL_MS") parse-long)
                      1000)]
      {:provider-id provider-id
       :client (client/open-client socket)
       :poll-ms poll-ms})))

(defn- entity [conn id]
  (d/entity @conn [:thread/id id]))

(defn- handle-of [t]
  (second (:thread/handle-key t)))

(defn- summary [t]
  {:thread-id (:thread/id t)
   :handle (handle-of t)
   :title (:thread/title t)})

(defn- receipt [conn id request]
  (assoc (summary (entity conn id)) :request-id (:request-id request)))

(defn- source-ok? [db {:keys [from scope]}]
  (let [t (d/entity db [:thread/id from])
        uid (:user-id scope)
        owner (:thread/owner t)]
    (and t uid
         (= uid (:user/id owner))
         (:user/active? owner)
         (= :native (:thread/provider t))
         (= :ready (:thread/creation t))
         (not (:thread/archived? t))
         (not (:thread/stopping? t))
         (not (#{:stopped :cancelled :failed} (:thread/status t))))))

(defn- authorize-external! [provider-id]
  (fn [tx {:keys [to scope] :as request}]
    (let [target (d/entity @tx [:thread/id to])
          uid (:user-id scope)]
      (and (source-ok? @tx request)
           target
           (= provider-id (:thread/provider target))
           (#{:creating :ready} (:thread/creation target))
           (= uid (:user/id (:thread/owner target)))
           (not (:thread/archived? target))))))

(defn- base-input [uid from context call]
  {:from from
   :scope {:user-id uid}
   :call [(get context :turn) (get context :round) (:id call)]})

(defn- text-of [args]
  (let [v (:task args)]
    (when (string? v) (str/trim v))))

(defn spawn-thread!
  "Create a local external Thread identity and enqueue create + initial task.
   Returns the local receipt immediately; remote creation happens in Outbox."
  [{:keys [conn provider]} parent args context call]
  (let [uid (get-in parent [:config :user-id])
        from (:session-id parent)
        name (some-> (:name args) str str/trim)
        task (text-of args)
        authorize! (authorize-external! (:provider-id provider))
        base (base-input uid from context call)
        created (collaboration/spawn!
                  {:conn conn :authorize! authorize!}
                  (assoc base
                         :call (conj (:call base) :create)
                         :message {}
                         :identity {:owner uid
                                    :title name
                                    :handle name
                                    :kind :personal
                                    :provider (:provider-id provider)}))
        target-id (:to created)
        target (entity conn target-id)]
    (collaboration/send!
      {:conn conn :authorize! authorize!}
      (assoc base
             :call (conj (:call base) :send)
             :to target-id
             :message {:text task
                       :origin {:turn (get context :turn)
                                :round (get context :round)
                                :tool-call-id (:id call)}}))
    (receipt conn target-id created)))

(defn- resolve-provider-attachments!
  "Resolve local media ids to Provider attachment ids. Provider attachment ids
   already start with `att-` and are passed through unchanged."
  [{:keys [provider media]} user-id refs]
  (mapv (fn [ref]
          (if (str/starts-with? ref "att-")
            ref
            (let [image ((:read! media) user-id ref)
                  data (.encodeToString (Base64/getEncoder) ^bytes (:bytes image))
                  response (client/upload-attachment!
                             (:client provider)
                             {"owner" user-id
                              "name" (:name image)
                              "mime_type" (:media_type image)
                              "data_base64" data})]
              (when-not (= 200 (:status response))
                (throw (ex-info "Provider attachment upload failed"
                                {:code :attachment_upload_failed
                                 :status (:status response)})))
              (let [id (get (:body response) "id")]
                (when-not (string? id)
                  (throw (ex-info "Provider attachment upload returned no id"
                                  {:code :attachment_upload_failed})))
                id))))
        refs))

(defn send-message!
  "Resolve a handle and enqueue one message to either a Native or external
   Thread. Returns the resolved local receipt."
  [{:keys [conn provider] :as host} {:keys [user-id from-thread to text context call attachments]}]
  (let [target (directory/by-handle @conn user-id to)]
    (when-not target
      (throw (ex-info "Unknown Thread" {:code :unknown_thread})))
    (let [provider-id (:provider-id provider)]
      (cond
        (= provider-id (:thread/provider target))
        (do
          (when (:thread/archived? target)
            (throw (ex-info "Thread is archived and read-only" {:code :thread_read_only})))
          (let [attachments (vec (or attachments []))
                provider-attachments (if (seq attachments)
                                       (resolve-provider-attachments! host user-id attachments)
                                       [])
                request (collaboration/send!
                          {:conn conn :authorize! (authorize-external! provider-id)}
                          (assoc (base-input user-id from-thread context call)
                                 :call (conj [(get context :turn) (get context :round) (:id call)] :message)
                                 :to (:thread/id target)
                                 :message {:text text
                                           :attachments provider-attachments
                                           :origin {:turn (get context :turn)
                                                    :round (get context :round)
                                                    :tool-call-id (:id call)}}))]
            (receipt conn (:thread/id target) request)))

        (= :native (:thread/provider target))
        (if (seq attachments)
          (throw (ex-info "Native Thread mail does not support attachments yet"
                          {:code :thread_unsupported}))
          (native/send! conn (native/input user-id from-thread context call text) to))

        :else
        (throw (ex-info "Thread provider does not support this send" {:code :thread_unsupported}))))))

(defn reader
  "Create a read_thread reader for external Threads. The returned map is the
   neutral Provider page plus this Thread's messages."
  [conn provider]
  (fn [thread-id request]
    (let [response (client/read-thread (:client provider) thread-id
                                       {:after-seq (when (number? (:since request)) (:since request))
                                        :limit 100})
          body (:body response)]
      (when-not (= 200 (:status response))
        (throw (ex-info "External Thread read failed"
                        {:error :provider-read-failed :status (:status response)})))
      (when (true? (get body "archived"))
        (try
          (when-let [eid (d/entid @conn [:thread/id thread-id])]
            (d/transact! conn [{:db/id eid :thread/archived? true}]))
          (catch Throwable _ nil)))
      body)))

(defn- outcome [response at]
  (let [status (:status response)
        body (:body response)]
    (cond
      (and (= 200 status) (= "accepted" (get body "status")))
      {:status :accepted :at at}

      (and (= 200 status) (= "unknown" (get body "status")))
      {:status :unknown :reason (keyword (or (get body "reason") "provider-unknown"))}

      (and (integer? status) (<= 400 status) (< status 500))
      {:status :rejected :at at :reason (keyword (or (get body "reason") "rejected"))}

      :else
      {:status :unknown :reason :provider-unknown})))

(defn- deliver-external! [{:keys [conn provider]} request]
  (let [to (:to request)
        target (entity conn to)]
    (case (:op request)
      :spawn
      (let [owner (:thread/owner target)]
        (try
          (outcome (client/create-thread! (:client provider)
                                          {"request_id" (:request-id request)
                                           "local_thread_id" to
                                           "owner" (:user/id owner)
                                           "title" (:thread/title target)})
                   :create)
          (catch Throwable _
            {:status :unknown :reason :provider-unavailable})))

      :send
      (let [sender (entity conn (:from request))
            text (get-in request [:message :text])]
        (if-not (and target sender)
          {:status :rejected :at :message :reason :unknown-thread}
          (if (:thread/archived? target)
            {:status :rejected :at :message :reason :thread-read-only}
            (try
              (outcome (client/send-message! (:client provider) to
                                             {"request_id" (:request-id request)
                                              "from_handle" (handle-of sender)
                                              "text" text
                                              "attachments" (vec (get-in request [:message :attachments] []))})
                       :message)
              (catch Throwable _
                {:status :unknown :reason :provider-unavailable}))))))))

(defn worker
  "Wrap Native delivery worker; dispatch external-provider requests to the
   neutral Provider service and keep Native delivery unchanged."
  [host report!]
  (let [native-worker (native/worker host report!)
        provider (:external-provider host)]
    (if-not provider
      native-worker
      (let [pid (:provider-id provider)]
        (assoc native-worker
               :deliver! (fn [request]
                           (if (= pid (:provider request))
                             (deliver-external! host request)
                             ((:deliver! native-worker) request)))
               :replayable? (fn [request]
                              (if (= pid (:provider request))
                                true
                                ((:replayable? native-worker) request))))))))

(defn- deliver-inbound!
  [{:keys [conn sessions media]} provider event]
  (let [local-id (get event "thread_id")
        handle (get event "to")
        text (get event "text")
        event-id (get event "id")
        created-at (or (get event "created_at") (System/currentTimeMillis))
        worker-thread (d/entity @conn [:thread/id local-id])
        uid (:user/id (:thread/owner worker-thread))
        target (when (and worker-thread (string? handle) (string? event-id))
                 (directory/by-handle @conn uid handle))]
    (when-not (and worker-thread target
                   (= (:provider-id provider) (:thread/provider worker-thread))
                   (= :native (:thread/provider target))
                   (= uid (:user/id (:thread/owner target))))
      (throw (ex-info "Inbound message has no native My Agent recipient"
                      {:error :invalid-inbound})))
    (when-not (d/entity @conn [:inbox/id event-id])
      (let [{:keys [images attachments]}
            (reduce
              (fn [acc a]
                (let [att-id (get a "id")
                      name (get a "name")
                      mime (get a "mime_type")
                      as-ref {:id att-id :mime mime :name name}]
                  (if (and media (string? mime) (str/starts-with? mime "image/"))
                    (try
                      (let [response (client/download-attachment (:client provider) att-id)]
                        (if (= 200 (:status response))
                          (let [data (get (:body response) "data_base64")
                                descriptor ((:upload! media)
                                            uid
                                            {:name name :media_type mime :data_base64 data})]
                            (update acc :images conj descriptor))
                          (update acc :attachments conj as-ref)))
                      (catch Throwable _
                        (update acc :attachments conj as-ref)))
                    (update acc :attachments conj as-ref))))
              {:images [] :attachments []}
              (or (get event "attachments") []))]
        (d/with-transaction [tx conn]
          (let [payload (sessions/prepare-mail! tx
                                               {:user-id uid
                                                :session-id (:thread/id target)
                                                :from-thread local-id
                                                :kind :agent
                                                :text text
                                                :time created-at
                                                :images images
                                                :attachments attachments})]
            (inbox/enqueue! tx uid (:thread/id target) event-id :agent :enqueue payload))))
      (conversation/wake! sessions (:thread/id target)))
    true))

(defn start-inbound!
  "Start a background poller for explicit custom-tool replies. Returns a
   zero-arg stop function."
  [{:keys [conn external-provider] :as host}]
  (let [stopped (atom false)
        client-provider external-provider
        poll-ms (:poll-ms client-provider)
        provider {:provider-id (:provider-id client-provider)}
        host (assoc host :provider provider)
        thread (doto
                 (Thread.
                  ^Runnable
                  (fn []
                    (while (not @stopped)
                      (try
                        (let [response (client/poll-inbound (:client client-provider))
                              events (or (get (:body response) "events") [])
                              delivered (filterv (fn [event]
                                                   (try
                                                     (deliver-inbound! host client-provider event)
                                                     true
                                                     (catch Throwable _ false)))
                                                 events)]
                          (when (seq delivered)
                            (client/ack-inbound! (:client client-provider)
                                                 (mapv #(get % "id") delivered))))
                        (catch Throwable _ nil))
                      (try (Thread/sleep (long (or poll-ms 1000)))
                           (catch InterruptedException _ nil)))))
                 (.setName "external-provider-inbound")
                 (.setDaemon true))]
    (.start thread)
    (fn [] (reset! stopped true))))
