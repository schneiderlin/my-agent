(ns my-agent-runner.logging
  "Bounded structured local logging for Runner lifecycle diagnostics.

   Events and fields are closed sets. Callers cannot log payloads, exception
   messages, credentials, paths, file contents, or arbitrary maps."
  (:require [clojure.data.json :as json]
            [clojure.string :as str]))

(def ^:private levels #{:standard :detailed})
(def ^:private event-definitions
  {:runner-starting {:level :standard :fields #{}}
   :runner-started {:level :standard :fields #{}}
   :runner-stopping {:level :standard :fields #{}}
   :kernel-lifecycle {:level :standard
                      :fields #{:kernel-id :thread-id :generation :pid :status :event-index}}
   :runner-error {:level :standard :fields #{:stage :code :exception-class}}
   :authorization-started {:level :standard :fields #{}}
   :authorization-completed {:level :standard :fields #{}}
   :authorization-poll-retry {:level :detailed :fields #{}}
   :transport-connecting {:level :standard :fields #{:attempt}}
   :transport-connected {:level :standard :fields #{:attempt}}
   :transport-disconnected {:level :standard :fields #{:attempt :phase}}
   :transport-reconnect-scheduled {:level :standard :fields #{:attempt :delay-ms}}
   :transport-error {:level :standard :fields #{:attempt :phase :code :exception-class}}
   :transport-detail {:level :detailed :fields #{:attempt :phase :stage :kind}}
   :inbound-queued {:level :detailed :fields #{:lane :kind :queue-size}}
   :ack-received {:level :standard :fields #{:sequence} :required #{:sequence}}
   :ack-applied {:level :standard :fields #{:sequence :status :settled-through}
                 :required #{:sequence}}
   :ack-failed {:level :standard :fields #{:sequence :exception-class :code}
                :required #{:sequence}}
   :delivery-snapshot {:level :detailed :fields #{:count}}
   :result-send-started {:level :detailed :fields #{:sequence :attempt}}
   :result-sent {:level :detailed :fields #{:sequence :attempt}}
   :result-redelivery {:level :standard :fields #{:sequence :attempt}}
   :result-delivery-retry {:level :standard :fields #{:exception-class :code}}
   :directories-advertised {:level :detailed :fields #{:count}}
   :execution-storage-opening {:level :detailed :fields #{}}
   :execution-storage-opened {:level :detailed :fields #{}}
   :execution-storage-recovered {:level :standard :fields #{:count}}
   :execution-storage-error {:level :standard :fields #{:exception-class :code}}
   :diagnostic-logging-changed {:level :standard :fields #{:mode}}
   :desktop-action {:level :detailed :fields #{:action}}
   :desktop-action-failed {:level :standard
                           :fields #{:action :code :exception-class}}
   :update-check {:level :standard :fields #{:status :code}}
   :update-download-cancelled {:level :standard :fields #{}}
   :update-download-restart {:level :standard :fields #{}}
   :update-download-failed {:level :standard :fields #{:code}}
   :update-download-finished {:level :standard :fields #{:code}}
   :update-install-started {:level :standard :fields #{}}
   :update-install-failed {:level :standard :fields #{:code}}
   :desktop-login-stage {:level :detailed :fields #{:stage}}
   :desktop-login-error {:level :standard :fields #{:stage :code}}
   :web-diagnostic {:level :detailed
                    :fields #{:kind :provider :outcome :action :error-name
                              :line :app-children :visibility}}
   :startup-failed {:level :standard
                    :fields #{:code :kind :stage :diagnostic-id :exception-class
                              :exception-code :stack}}})

(defn- configured-level []
  (let [value (some-> (System/getenv "MY_AGENT_RUNNER_LOG_LEVEL") str/lower-case keyword)]
    (if (levels value) value :standard)))

(defonce ^:private level* (atom (configured-level)))
(def ^:dynamic *now-ms* #(System/currentTimeMillis))
(def ^:dynamic *writer* nil)
(def ^:private write-lock (Object.))

(defn level [] @level*)

(defn set-level!
  "Switch local logging immediately. Accepts :standard/:detailed or their names."
  [value]
  (let [value (if (string? value) (keyword (str/lower-case value)) value)]
    (when-not (levels value)
      (throw (ex-info "Runner log level must be standard or detailed"
                      {:code :log-level :level value})))
    (reset! level* value)))

(defn enabled?
  [event]
  (let [{event-level :level} (get event-definitions event)]
    (when-not event-level
      (throw (ex-info "Unknown Runner log event" {:event event})))
    (or (= event-level :standard) (= @level* :detailed))))

(defn error-fields
  "Return the only exception metadata accepted by the logging API."
  [error]
  (cond-> {:exception-class (.getName (class error))}
    (or (keyword? (:code (ex-data error)))
        (number? (:code (ex-data error))))
    (assoc :code (:code (ex-data error)))))

(defn- safe-stack-frame [frame]
  (let [allowed #{:class :method :file :line}
        unknown (seq (remove allowed (keys frame)))
        safe-text? #(and (string? %)
                         (<= (count %) 128)
                         (re-matches #"[A-Za-z0-9._:$<>-]+" %))]
    (when unknown
      (throw (ex-info "Unsafe Runner stack frame" {})))
    {:class (if (safe-text? (:class frame)) (:class frame) "unknown")
     :method (if (safe-text? (:method frame)) (:method frame) "unknown")
     :file (when (safe-text? (:file frame)) (:file frame))
     :line (if (integer? (:line frame)) (:line frame) -1)}))

(defn- safe-value [key value]
  (cond
    (nil? value) nil
    (= key :sequence) (if (and (integer? value) (pos? value))
                        value
                        (throw (ex-info "Unsafe Runner sequence" {})))
    (= key :stack) (if (and (vector? value) (<= (count value) 24))
                     (mapv safe-stack-frame value)
                     (throw (ex-info "Unsafe Runner stack" {})))
    (or (number? value) (boolean? value)) value
    (keyword? value) (name value)
    (and (string? value)
         (<= (count value) 128)
         (re-matches #"[A-Za-z0-9._:$-]+" value)) value
    :else (throw (ex-info "Unsafe Runner log field" {:field key :type (type value)}))))

(defn log!
  "Write one JSON event to stderr when enabled. Unknown events, unknown fields,
   and unsafe values are rejected rather than accidentally serialized."
  ([event] (log! event {}))
  ([event data]
   (let [{event-level :level allowed-fields :fields required-fields :required
          :as definition}
         (get event-definitions event)]
     (when-not definition
       (throw (ex-info "Unknown Runner log event" {:event event})))
     (let [unknown (seq (remove allowed-fields (keys data)))]
       (when unknown
         (throw (ex-info "Unknown Runner log fields" {:event event :fields (vec unknown)}))))
     (let [missing (seq (remove #(some? (get data %)) required-fields))]
       (when missing
         (throw (ex-info "Missing Runner log fields" {:event event :fields (vec missing)}))))
     (when (or (= event-level :standard) (= @level* :detailed))
       (let [entry (reduce-kv (fn [result key value]
                               (if-some [safe (safe-value key value)]
                                 (assoc result key safe)
                                 result))
                             {:timestamp-ms (*now-ms*)
                              :level (name event-level)
                              :event (name event)}
                             data)
             writer (or *writer* *err*)]
         (locking write-lock
           (.write writer (str (json/write-str entry) "\n"))
           (.flush writer)))
       true))))
