(ns com.zihao.agent-session.runtime-pool.state
  "Pure lifecycle protocol. Tokens, resources and errors are opaque values.
   Each transition returns [next-state effect]; only the interpreter runs IO.")

(def initial {:slots {} :stopped? false})

(defn reader-step
  "Cancel is a request, not termination. Once cancellation returns, take over
   outstanding notifications from a downstream consumer that may have left."
  [reader event]
  (let [next (case event
               :ready (assoc reader :ready? true)
               :take (assoc reader :ready? false :reading? true)
               :transferred (assoc reader :reading? false)
               :cancel (assoc reader :cancelling? true)
               :cancelled (assoc reader :cancelled? true)
               :end (assoc reader :ended? true))]
    (cond
      (:released? reader) [reader :ignore]
      (= event :cancel) [next (if (:cancelling? reader) :ignore :cancel)]
      (= event :take) (if (and (:ready? reader) (not (:reading? reader)))
                        [next :take] [reader :ignore])
      (:reading? next) [next :ignore]
      (:ended? next) [(assoc next :released? true) :end]
      (not (:ready? next)) [next :ignore]
      (:cancelled? next) [(assoc next :ready? false :reading? true) :drain]
      :else [next :notify])))

(defn- put-slot [state id slot]
  (if slot (assoc-in state [:slots id] slot) (update state :slots dissoc id)))

(defn- retire [state id slot token]
  (if-let [resource (:resource slot)]
    [(put-slot state id {:closing token}) [:close resource]]
    [(put-slot state id nil) [:done]]))

(defn- acquire [state id slot token]
  (cond
    (nil? slot) [(put-slot state id {:opening token}) [:open]]
    (:error slot) [state [:fail (:error slot)]]
    (nil? (:resource slot)) [state [:missing]]
    :else [(put-slot state id (update slot :leases conj token))
           [:use (:resource slot) (:generation slot)]]))

(defn step
  "A pending operation owns admission for this id only. Releases and activity
   still advance the live slot during a write. A probe does not own admission:
   any subsequent activity invalidates its revision before :expire can win."
  [{:keys [slots stopped?] :as state} [op id token arg at]]
  (let [{:keys [opening writing closing generation leases revision since] :as slot} (slots id)
        pending (or opening writing closing)
        unchanged [state [:done]]]
    (case op
      :shutdown [(assoc state :stopped? true) [:drain (keys slots)]]

      (:acquire :write :drain :replace)
      (cond
        (and stopped? (not= op :drain)) [state [:closed]]
        (and (= op :replace) (not= arg generation)) unchanged
        ;; A retired callback must never wait for its own close, or for an
        ;; unrelated replacement to open. Only :any may start a new writer.
        (and (= op :acquire) (not (#{:any :loaded} arg)) (not= arg generation))
        [state [:missing]]
        (and (= op :acquire) (= arg :loaded) (not opening) (nil? (:resource slot)))
        [state [:missing]]
        (:close-error slot) [state [:fail (:close-error slot)]]
        pending [state [:wait pending]]
        (#{:drain :replace} op) (retire state id slot token)
        (= op :write) [(put-slot state id (assoc slot :writing token)) [:write]]
        :else (acquire state id slot token))

      :opened
      (if (= opening token)
        [(put-slot state id (assoc arg :generation token :revision token :leases #{} :since at)) [:done]]
        unchanged)

      :written
      (if (= writing token)
        (cond
          (= arg :delete) (retire state id slot token)
          (or (:resource slot) (and (:generation slot) (not= arg :create)))
          [(put-slot state id (-> slot (dissoc :writing) (assoc :revision token :since at))) [:done]]
          :else [(put-slot state id nil) [:done]])
        unchanged)

      :closed
      (if (= closing token)
        [(put-slot state id (when arg {:close-error arg})) [:done]]
        unchanged)

      (:release :activity)
      (if (and (= generation arg) (:resource slot)
               (or (= op :activity) (contains? leases token)))
        [(put-slot state id (-> slot (update :leases disj token)
                              (assoc :revision token :since (max since at)))) [:done]]
        unchanged)

      :probe
      (if (and (not stopped?) (not pending) generation (empty? leases) (<= since arg))
        [state [:check revision (:resource slot)]]
        unchanged)

      :expire
      (if (and (not stopped?) (not pending) generation (= revision arg) (empty? leases))
        (retire state id slot token)
        unchanged))))
