(ns my-agent-runner.reconnect
  "Pure connection outcomes, liveness decisions and reconnect backoff.")

(def initial-state {:attempt 1 :delay-ms 1000})
(def peer-timeout-ns 90000000000)

(defn retry [reason connected?]
  {:outcome :retry :reason reason :connected? connected?})

(defn rejected [state]
  {:outcome :rejected :state state})

(defn rejection-outcome
  "Classify explicit protocol/auth rejection. Unknown codes stop generic retries."
  [code]
  (rejected
    (case code
      "runner_upgrade_required" :upgrade-required
      "runner_revoked" :authorization-required
      :offline)))

(defn failure-outcome
  "Classify adapter failure text without logging or retaining it. The pinned
   HTTP adapter exposes upgrade status in exception text, not structured data."
  [message connected?]
  (if (re-find #"\b(401|403)\b" (str message))
    (rejection-outcome "runner_revoked")
    (retry :connection-failed connected?)))

(def stopped {:outcome :stopped})

(defn welcome-outcome
  "Classify the handshake response. Only a matching welcome enters the session."
  [message]
  (cond
    (nil? message) (retry :welcome-timeout false)
    (= "error" (:kind message)) {:outcome :rejected :code (:code message)}
    (= {:kind "welcome" :protocol 2} (select-keys message [:kind :protocol]))
    {:outcome :connected}
    :else {:outcome :rejected :code "runner_upgrade_required"}))

(defn session-outcome
  "Decide whether a connected session can continue, using an injected clock.
   Owner stop wins over disconnect and idle timeout. The boundary is inclusive."
  [stop? ended? now-ns last-message-ns]
  (cond
    stop? stopped
    ended? (retry :disconnected true)
    (>= (- now-ns last-message-ns) peer-timeout-ns) (retry :peer-timeout true)
    :else {:outcome :continue}))

(defn transition
  "Turn an explicit completed connection outcome into the next loop action.
   A welcomed connection resets backoff; only consecutive failures increase it.
   Reject malformed results rather than interpreting truthiness as rejection."
  [{:keys [attempt delay-ms]} {:keys [outcome connected? state] :as result}]
  (case outcome
    :retry (let [wait-ms (if connected? (:delay-ms initial-state) delay-ms)]
             {:action :retry :delay-ms wait-ms
              :next-state {:attempt (inc attempt)
                           :delay-ms (min 30000 (* 2 wait-ms))}})
    :rejected (if (#{:offline :authorization-required :upgrade-required} state)
                {:action :rejected :state state}
                (throw (ex-info "Invalid Runner rejection" {:result result})))
    :stopped {:action :stopped}
    (throw (ex-info "Invalid Runner connection outcome" {:result result}))))
