(ns com.zihao.agent-rf2-chat-surface.http
  "One product request to the Agent HTTP API.

  This namespace is transport only: method/body, response decoding by
  content type, and the error shape handlers consume. Wire key conversion lives
  in `wire`; Markdown never crosses this boundary because the browser owns
  that projection."
  (:require
   [clojure.string :as str]
   [com.zihao.agent-rf2-chat-surface.wire :as wire]))

(defn- response-content-type
  [res]
  (some-> (.get (.-headers res) "content-type")
          (str/split #";")
          first
          str/trim
          str/lower-case))

(defn- parse-response-body
  "Decode one response body. JSON is the product contract; anything else is
  handed back as raw text so a caller can surface it. A missing content type
  still decodes as JSON, because the product API does not always label its
  bodies."
  [res body]
  (let [body (or body "")
        content-type (response-content-type res)]
    (cond
      (str/blank? body)
      nil

      (or (nil? content-type)
          (= "application/json" content-type))
      (try
        (wire/read-json body)
        (catch :default _
          body))

      :else
      body)))

(defn response-message
  [payload fallback]
  (or (get-in payload [:error :message])
      (when (string? (:error payload))
        (:error payload))
      (:message payload)
      (when (string? payload)
        payload)
      fallback))

(defn- response-error
  [url payload res body parsed]
  (let [err (js/Error. (response-message parsed
                                         (str "HTTP " (.-status res))))]
    (aset err "url" url)
    (aset err "payload" payload)
    (aset err "httpStatus" (.-status res))
    (aset err "responseText" body)
    (aset err "responseBody" parsed)
    err))

(defn request!
  "Send one product request. No retries and no client-generated mutation IDs:
   the server owns idempotency for every session action.

   `:body` is parsed data: it is encoded to wire keys (kebab-case keywords to
   snake_case) before it leaves the client. `:form` sends a FormData body
   instead and lets the browser own the multipart content type."
  [{:keys [url method body form]}]
  (let [json-body (when-not form
                    (when body
                      (js/JSON.stringify (clj->js (wire/encode-value body)))))]
    (-> (js/fetch url
                  #js {:method (str/upper-case (name (or method :post)))
                       :headers (if form
                                  #js {"accept" "application/json"}
                                  #js {"accept" "application/json"
                                       "content-type" "application/json"})
                       :body (or form json-body)})
        (.then (fn [res]
                 (-> (.text res)
                     (.then (fn [text]
                              (let [parsed (parse-response-body res text)]
                                (if (.-ok res) parsed
                                    (js/Promise.reject
                                     (response-error url (or body form) res text parsed))))))))))))

(defn post-json!
  "POST one JSON payload and return the parsed body."
  [url payload]
  (request! {:url url :method :post :body payload}))

(defn get-json!
  [url]
  (-> (js/fetch url
                #js {:method "GET"
                     :headers #js {"accept" "application/json"}})
      (.then
       (fn [res]
         (-> (.text res)
             (.then
              (fn [body]
                (let [parsed (parse-response-body res body)]
                  (if (.-ok res)
                    parsed
                    (js/Promise.reject
                     (response-error url nil res body parsed)))))))))))

(defn error->data
  "The failure shape handlers store: one message plus the transport detail a
  caller may need for a status-specific branch."
  [err]
  (let [body (some-> err (aget "responseBody"))
        message (response-message body
                                  (or (some-> err .-message)
                                      "Request failed"))]
    (cond-> {:message message}
      (some-> err (aget "httpStatus"))
      (assoc :http-status (aget err "httpStatus"))

      body
      (assoc :response-body body)

      (some-> err (aget "responseText"))
      (assoc :response-text (aget err "responseText")))))
