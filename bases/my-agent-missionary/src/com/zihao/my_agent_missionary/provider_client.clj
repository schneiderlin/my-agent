(ns com.zihao.my-agent-missionary.provider-client
  "Minimal HTTP/JSON client for the neutral local Provider service socket.
   This namespace knows nothing about Muse accounts or Muse protocol."
  (:require [clojure.data.json :as json]
            [clojure.string :as str])
  (:import (java.net UnixDomainSocketAddress URLEncoder)
           (java.net.http WebSocketHandshakeException)
           (java.nio ByteBuffer)
           (java.nio.channels SocketChannel)
           (java.nio.charset StandardCharsets)
           (java.nio.file Paths)))

(defn open-client [socket]
  {:socket socket})

(defn- encode-segment [s]
  (-> (URLEncoder/encode (str s) StandardCharsets/UTF_8)
      (str/replace "+" "%20")))

(defn- read-all! [^SocketChannel channel]
  (let [out (java.io.ByteArrayOutputStream.)]
    (loop []
      (let [buf (ByteBuffer/allocate 8192)
            n (.read channel buf)]
        (if (neg? n)
          (.toByteArray out)
          (do (.write out (.array buf) 0 n)
              (recur)))))))

(defn- write-all! [^SocketChannel channel ^bytes data]
  (let [buf (ByteBuffer/wrap data)]
    (loop []
      (when (.hasRemaining buf)
        (.write channel buf)
        (recur)))))

(defn- parse-http [^bytes raw]
  (let [text (String. raw StandardCharsets/UTF_8)
        idx (str/index-of text "\r\n\r\n")]
    (when-not idx
      (throw (ex-info "Invalid provider response" {:error :invalid-provider-response})))
    (let [head (subs text 0 idx)
          body (subs text (+ idx 4))
          lines (str/split-lines head)
          status-line (first lines)
          m (re-find #"^HTTP/1\.[01]\s+(\d{3})" status-line)]
      (when-not m
        (throw (ex-info "Invalid provider response" {:error :invalid-provider-response})))
      (let [headers (into {}
                          (keep (fn [line]
                                  (when-let [[_ k v] (re-matches #"([^:]+):\s*(.*)" line)]
                                    [(str/lower-case (str/trim k)) (str/trim v)])))
                          (rest lines))
            body (if-let [len (some-> (get headers "content-length") parse-long)]
                   (subs body 0 (min len (count body)))
                   body)]
        {:status (parse-long (second m))
         :body (when-not (str/blank? body)
                 (try (json/read-str body)
                      (catch Exception _
                        (throw (ex-info "Invalid provider JSON"
                                        {:error :invalid-provider-response})))))}))))

(defn request!
  [{:keys [socket]} {:keys [method path body]}]
  (when (str/blank? socket)
    (throw (ex-info "Provider socket is not configured" {:error :provider-not-configured})))
  (let [payload (when (some? body)
                  (.getBytes (json/write-str body) StandardCharsets/UTF_8))
        headers (cond-> {"Host" "localhost"
                         "Accept" "application/json"
                         "Connection" "close"}
                  payload (assoc "Content-Type" "application/json"
                                 "Content-Length" (str (alength ^bytes payload))))
        request-lines (concat [(str method " " path " HTTP/1.1")]
                              (map (fn [[k v]] (str k ": " v)) headers)
                              [""])
        head (.getBytes (str (str/join "\r\n" request-lines) "\r\n") StandardCharsets/UTF_8)
        address (UnixDomainSocketAddress/of (Paths/get ^String socket (make-array String 0)))]
    (with-open [channel (SocketChannel/open java.net.StandardProtocolFamily/UNIX)]
      (try
        (.connect channel address)
        (write-all! channel head)
        (when payload (write-all! channel payload))
        (parse-http (read-all! channel))
        (catch java.io.IOException e
          (throw (ex-info "Provider service unavailable"
                          {:error :provider-unavailable} e)))))))

(defn create-thread!
  [client body]
  (request! client {:method "POST" :path "/v1/threads" :body body}))

(defn send-message!
  [client local-thread-id body]
  (request! client {:method "POST"
                    :path (str "/v1/threads/" (encode-segment local-thread-id) "/messages")
                    :body body}))

(defn read-thread
  [client local-thread-id {:keys [after-seq limit]}]
  (let [qs (str/join "&"
                     (remove nil?
                             [(when (some? after-seq) (str "after_seq=" (encode-segment after-seq)))
                              (when (some? limit) (str "limit=" (encode-segment limit)))]))]
    (request! client {:method "GET"
                      :path (str "/v1/threads/" (encode-segment local-thread-id) "/messages"
                                 (when-not (str/blank? qs) (str "?" qs)))})))

(defn poll-inbound
  [client]
  (request! client {:method "GET" :path "/v1/inbound"}))

(defn ack-inbound!
  [client ids]
  (request! client {:method "POST" :path "/v1/inbound/ack" :body {"ids" (vec ids)}}))

(defn upload-attachment!
  [client body]
  (request! client {:method "POST" :path "/v1/attachments" :body body}))

(defn download-attachment
  [client id]
  (request! client {:method "GET"
                    :path (str "/v1/attachments/" (encode-segment id))}))

(defn request-status
  [client request-id]
  (request! client {:method "GET"
                    :path (str "/v1/requests/" (encode-segment request-id))}))
