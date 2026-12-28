(ns com.zihao.agent-account.email
  "Bounded mail enqueue adapter. Never logs recipient, token, link or provider body."
  (:require [clojure.data.json :as json])
  (:import [java.net URI]
           [java.net.http HttpClient HttpRequest HttpRequest$BodyPublishers HttpResponse$BodyHandlers]
           [java.time Duration]
           [java.util.concurrent ThreadPoolExecutor TimeUnit ArrayBlockingQueue
            ThreadFactory RejectedExecutionException]))

(defn sender
  "Resend HTTPS sender; api-key is resolved by the host, never from HTTP input.
   Acceptance means enqueued in this process, not durable delivery. Shutdown
   stops queued work. Provider failures are reported only as a stable code."
  [{:keys [from api-key on-error] :or {on-error (fn [_])}}]
  (when-not (every? #(and (string? %) (seq %)) [from api-key])
    (throw (ex-info "Missing email configuration" {:code :invalid_configuration})))
  (let [client (-> (HttpClient/newBuilder) (.connectTimeout (Duration/ofSeconds 10)) .build)
        worker (ThreadPoolExecutor. 1 1 0 TimeUnit/MILLISECONDS (ArrayBlockingQueue. 64)
                 (reify ThreadFactory
                   (newThread [_ runnable] (doto (Thread. runnable "account-mail") (.setDaemon true)))))]
    {:send! (fn [{:keys [to url]}]
              (try
                (.execute worker
                  ^Runnable
                  (fn []
                    (try
                      (let [request (-> (HttpRequest/newBuilder (URI. "https://api.resend.com/emails"))
                                        (.timeout (Duration/ofSeconds 20))
                                        (.header "Authorization" (str "Bearer " api-key))
                                        (.header "Content-Type" "application/json")
                                        (.POST (HttpRequest$BodyPublishers/ofString
                                                 (json/write-str {:from from :to [to] :subject "Sign in to My Agent"
                                                                  :text (str "Confirm your sign-in:\n" url)})))
                                        .build)
                            reply (.send client request (HttpResponse$BodyHandlers/discarding))]
                        (when-not (<= 200 (.statusCode reply) 299) (on-error :email_delivery_failed)))
                      (catch Exception _ (on-error :email_delivery_failed)))))
                true
                (catch RejectedExecutionException _ false)))
     :shutdown! #(.shutdownNow worker)}))
