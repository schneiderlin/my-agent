(ns com.zihao.my-agent-missionary.desktop-embedding
  (:require [com.zihao.agent-account.interface.datalevin :as accounts]
            [com.zihao.my-agent-missionary.embedding-component :as component]
            [com.zihao.my-agent-missionary.global-search :as search]
            [com.zihao.my-agent-missionary.semantic-search :as semantic]
            [datalevin.core :as d]))

(defn controller [conn worker channel]
  (let [state (atom :disabled) job (atom nil) stop-index (atom nil)
        gate (atom :idle)
        detach! (fn []
                  (when-let [encoder (first (reset-vals! worker nil))]
                    (locking encoder (.notifyAll encoder))
                    (try ((:stop! encoder))
                         (finally (when-let [stop! (first (reset-vals! stop-index nil))] (stop!))))))
        run! (fn [uid action confirmed?]
               (try
                 (detach!)
                 (let [channel (assoc channel :confirmed? confirmed?)]
                  (case action
                   :remove (do (semantic/remove! conn worker) (component/manage! channel :remove) :absent)
                   :disable :disabled
                   (do
                     (when (= action :install) (component/manage! channel :install))
                     (if-let [encoder (component/manage! channel :open)]
                       (do
                         (reset! worker (assoc encoder :queries (atom {}) :local-owner uid :index-gate gate))
                         (reset! stop-index (semantic/start-index! conn worker (partial search/personal-fields uid)
                                                                   (:paused? encoder)))
                         :ready)
                       :absent))))
                 (catch Exception _ (detach!) :failed)))]
    {:pause-index! #(or (compare-and-set! gate :idle :paused) (= :paused @gate))
     :resume-index! #(compare-and-set! gate :paused :idle)
     :command! (fn [token action confirmed?]
                 (locking job
                   (let [db @conn main (d/entity db [:store/key :main])
                         {:keys [id user_id]} (accounts/runner-identity db token)]
                     (when-not (and id (= id (:credential/id (:store/local-credential main)))
                                    (= (:isolated? channel) (not (or (:store/desktop-generation main)
                                                                    (:store/import-manifest main))))
                                    (not= :closed @state))
                       (throw (ex-info "Local Desktop required" {:status 403})))
                     (when (and (true? confirmed?) (#{:install :open :remove :disable} action) (not= :busy @state))
                       (reset! state :busy)
                       (reset! job (future (reset! state (run! user_id action confirmed?)))))
                     {:state @state})))
     :close! (fn []
               (locking job
                 (when-let [task @job] @task)
                 (reset! state :closed)
                 (detach!)))}))
