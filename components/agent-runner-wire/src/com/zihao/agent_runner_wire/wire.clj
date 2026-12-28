(ns com.zihao.agent-runner-wire.wire
  "JSON v2 only. Internal RPC maps are kept separate from transport field names."
  (:require [clojure.data.json :as json]
            [clojure.string :as str]))

(defn welcome [hello]
  (if (= {:kind "hello" :protocol 2} (select-keys hello [:kind :protocol]))
    (cond-> {:kind "welcome" :protocol 2}
      (and (vector? (:capabilities hello)) (some #{"http_result_upload"} (:capabilities hello)))
      (assoc :capabilities ["http_result_upload"] :inline_result_max_bytes 262144))
    {:kind "error" :code "runner_upgrade_required"
     :message "Runner protocol v2 is required. Upgrade Runner and Server."}))

(defn- request->wire [request]
  (-> request
      (dissoc :session-id :runner-id :turn-id)
      (assoc :session_id (:session-id request) :runner_id (:runner-id request))
      (cond-> (:turn-id request) (assoc :turn_id (:turn-id request)))))

(defn- wire->request [request]
  (-> request
      (dissoc :session_id :runner_id :turn_id)
      (assoc :session-id (:session_id request) :runner-id (:runner_id request))
      (cond-> (:turn_id request) (assoc :turn-id (:turn_id request)))))

(defn encode [message]
  (json/write-str
    (if-let [op (:op message)]
      (cond-> {:kind (if (= :reply op) "reply" "request") :request_id (:request-id message)}
        (= :reply op) (assoc :response (:response message))
        (not= :reply op) (assoc :op (name op))
        (:key message) (assoc :execution_key (:key message))
        (:request message) (assoc :request (request->wire (:request message)))
        (:query message) (assoc :query (:query message)))
      message)
    :escape-unicode false))

(defn decode-message [message]
  (let [{:keys [kind request_id]} message]
    (when-not (map? message) (throw (ex-info "Expected JSON object" {:code :runner_protocol})))
    (if (contains? #{"request" "reply"} kind)
      (do
        (when (or (not (string? request_id)) (str/blank? request_id))
          (throw (ex-info "request_id is required" {:code :runner_protocol})))
        (if (= "reply" kind)
          {:op :reply :request-id request_id
           :response (cond-> (:response message)
                       (get-in message [:response :state]) (update :state keyword))}
          (cond-> {:op (keyword (:op message)) :request-id request_id}
            (:execution_key message) (assoc :key (:execution_key message))
            (:request message) (assoc :request (wire->request (:request message)))
            (:query message) (assoc :query (:query message)))))
      message)))

(defn decode [text]
  (when (> (count text) (* 32 1024 1024))
    (throw (ex-info "Runner message too large" {:code :runner_protocol})))
  (decode-message (json/read-str (str/trim text) :key-fn keyword :extra-data-fn json/on-extra-throw)))
