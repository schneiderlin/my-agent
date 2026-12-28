(ns com.zihao.my-agent-web.rf2.ui.kernel.model
  (:require
   [com.zihao.agent-rf2-chat-surface.interface :as chat-surface]))

(def restart-action "details/restart-kernel")

(defn render-model
  [state thread]
  (when (= "clojure_eval" (:execution-profile thread))
    (let [kernel (:active-kernel state)
          status (or (:status kernel) "not-started")
          runner (some #(when (= (:runner-id thread) (:id %)) %) (:runners state))
          online? (true? (:online? runner))
          ;; Kernel state is a report from the runner, so restart is only offered
          ;; while both links are up: the browser's session resource and the
          ;; runner itself. A dead kernel is not restartable through a dead
          ;; connection.
          connected? (= :open (chat-surface/session-connection-status state))
          available? (and online? connected?)
          pending? (= :pending (get-in state [:ui :command-status restart-action :state]))]
      {:status status
       :status-label (if available?
                       status
                       (str (if connected? "Runner offline" "Connection unavailable")
                            (when kernel (str " · last seen " status))))
       :tone (cond
               (not available?) :warning
               (contains? #{"lost" "crashed" "failed"} status) :danger
               (= "ready" status) :success
               (contains? #{"busy" "running" "starting"} status) :info
               :else :neutral)
       :kernel-id (:kernel-id kernel)
       :generation (:generation kernel)
       :notice-text (:notice kernel)
       :pending? pending?
       :disabled? (not available?)})))

(defn restart-intent
  [state thread]
  (let [model (render-model state thread)]
    (when (and model (not (:disabled? model)) (not (:pending? model)))
      {:source :details
       :action restart-action
       :op "kernel/restart"
       :path-params {:id (:id thread)}
       :input {}
       :thread-id (:id thread)})))
