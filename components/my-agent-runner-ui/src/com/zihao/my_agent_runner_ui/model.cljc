(ns com.zihao.my-agent-runner-ui.model
  (:require
   [com.zihao.my-agent-runner-state.interface :as runner-state]))

(def connection-states runner-state/connection-states)

(def authorization-states runner-state/authorization-states)

(def settings-states runner-state/settings-states)

(def diagnostic-logging-modes runner-state/diagnostic-logging-modes)

(def account-states runner-state/account-states)

(defn normalize-connection
  [status]
  (:connection (runner-state/normalize-state {:connection status})))

(defn normalize-authorization
  [authorization]
  (:authorization (runner-state/normalize-state {:authorization authorization})))

(defn directory-state
  [directories]
  (cond
    (empty? directories) :empty
    (some #(false? (:available? %)) directories) :attention
    :else :ready))

(defn render-model
  [runner]
  (let [runner (runner-state/normalize-state runner)]
    (cond-> (assoc runner :directory-state (directory-state (runner-state/folders runner)))
      (runner-state/just-connected? runner) (assoc :last-connected :just-now))))
