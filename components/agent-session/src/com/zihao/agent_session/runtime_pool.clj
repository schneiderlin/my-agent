(ns com.zihao.agent-session.runtime-pool
  "Interpret lifecycle decisions after CAS. No storage, callbacks or waits inside it."
  (:require [com.zihao.agent-session.runtime-pool.state :as state]
            [missionary.core :as m]))

(defn create [options]
  (assoc options :machine (atom state/initial)))

(defn- transition! [machine step event]
  (loop []
    (let [before @machine
          [after effect] (step before event)]
      (if (compare-and-set! machine before after) effect (recur)))))

(defn- dispatch! [pool event]
  (transition! (:machine pool) state/step event))

(defn- admit! [pool event]
  (loop []
    (let [[op value :as effect] (dispatch! pool event)]
      (case op
        :wait (do @value (recur))
        :fail (throw value)
        :closed (throw (ex-info "Runtime pool closed" {:code :runtime_pool_closed}))
        effect))))

(defn- initialize! [{:keys [open! now] :as pool} id token]
  (let [touch! #(dispatch! pool [:activity id (Object.) token (now)])
        outcome (try {:resource (open! id touch!)} (catch Throwable e {:error e}))]
    (dispatch! pool [:opened id token outcome (now)])
    (deliver token nil)))

(declare close!)

(defn- acquire! [{:keys [now] :as pool} id target]
  (loop [replace? true]
    (let [token (promise)
          [op resource generation] (admit! pool [:acquire id token target])]
      (case op
        :open (do (initialize! pool id token) (recur false))
        :missing nil
        :use (let [release #(dispatch! pool [:release id token generation (now)])]
               ;; Only replace a writer after its failure checkpoint committed.
               ;; Generation-bound operations must not cross into a new writer.
               (if (and replace? (= target :any) (some-> resource :restartable? deref))
                 (do (release)
                     (when (= :close (first (admit! pool [:replace id token generation])))
                       (close! pool id token resource))
                     (recur false))
                 [resource generation release]))))))

(defn bind! [pool id target f]
  (when-let [[resource generation release] (acquire! pool id target)]
    (try (f resource generation) (finally (release)))))

(defn call! [pool id target f]
  (bind! pool id target (fn [resource _] (f resource))))

(defn- required! [pool id target]
  (or (acquire! pool id target)
      (throw (ex-info "Runtime unavailable" {:code :session_not_found :session-id id}))))

(defn task [pool id target f]
  (m/sp
    (let [[resource _ release] (required! pool id target)]
      (try (m/? (f resource)) (finally (release))))))

(defn flow [pool id target k]
  (fn [notify terminate]
    (let [[resource _ release] (required! pool id target)
          source (volatile! nil)
          step! (partial transition! (atom {}) state/reader-step)
          publish! (fn [event]
                     (loop [effect (step! event)]
                       (case effect
                         :notify (notify)
                         :end (do (release) (terminate))
                         :drain (do (try @@source
                                         (catch missionary.Cancelled _)
                                         (catch Throwable error
                                           (when (= :end (step! :transferred))
                                             (release) (terminate))
                                           (throw error)))
                                    (recur (step! :transferred)))
                         :ignore nil)))]
      (try
        (vreset! source ((k resource) #(publish! :ready) #(publish! :end)))
        (reify
          clojure.lang.IFn
          (invoke [_]
            (when (= :cancel (step! :cancel))
              (try (@source) (finally (publish! :cancelled)))))
          clojure.lang.IDeref
          (deref [_]
            (when-not (= :take (step! :take))
              (throw (missionary.Cancelled. "Subscription retired")))
            (try @@source (finally (publish! :transferred)))))
        (catch Throwable error (release) (throw error))))))

(defn- close! [{:keys [close!] :as pool} id token resource]
  ;; The callback owns completion even when the sweeping thread is interrupted.
  (let [finish (fn [error]
                 (dispatch! pool [:closed id token error])
                 (deliver token error))]
    (try
      (if-let [drain (close! resource)]
        (drain (fn [_] (finish nil)) finish)
        (finish nil))
      (catch Throwable e (finish e)))
    (when-let [error @token] (throw error))))

(defn- write! [{:keys [now] :as pool} id kind f]
  (let [token (promise)]
    (admit! pool [:write id token])
    (let [result (try (f)
                      (catch Throwable error
                        (dispatch! pool [:written id token :failed (now)])
                        (deliver token nil)
                        (throw error)))
          [op resource] (dispatch! pool [:written id token kind (now)])]
      (if (= op :close) (close! pool id token resource) (deliver token nil))
      result)))

(defn create-id! [pool id f] (write! pool id :create f))
(defn delete-id! [pool id f] (write! pool id :delete f))
(defn update-id! [pool id f] (write! pool id :update f))

(defn sweep! [{:keys [machine now ttl idle?] :as pool}]
  (let [cutoff (- (now) ttl)]
    (doseq [id (keys (:slots @machine))
            :let [[op revision resource] (dispatch! pool [:probe id nil cutoff])]
            :when (and (= op :check) (or (nil? resource) (idle? id resource cutoff)))]
      (let [token (promise)
            [action writer] (dispatch! pool [:expire id token revision])]
        (when (= action :close) (close! pool id token writer))))))

(defn shutdown! [pool]
  (let [[_ ids] (dispatch! pool [:shutdown])
        failure (volatile! nil)]
    (doseq [id ids]
      (try
        (let [token (promise)
              [op resource] (admit! pool [:drain id token])]
          (when (= op :close) (close! pool id token resource)))
        (catch Exception e (vreset! failure e))))
    (when-let [error @failure] (throw error))))
