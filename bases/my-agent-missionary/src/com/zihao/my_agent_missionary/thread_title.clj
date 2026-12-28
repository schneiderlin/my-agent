(ns com.zihao.my-agent-missionary.thread-title
  "Automatic Thread titles: one pure trigger policy, one MiniMax generator, and
   the commit hook that joins them.

   The policy is code, not a preference knob: a Thread is named once, as soon as
   its first Turn says enough about itself, and the threshold below is the only
   place that decides what \"enough\" means.

   Titles deliberately use one model for every Thread — the account's MiniMax
   model — independent of the model the Thread itself runs on, so a title never
   depends on which agent or effort a conversation selected."
  (:require [clojure.string :as str]
            [missionary.core :as m]
            [com.zihao.agent-model.interface :as models]
            [com.zihao.my-agent-missionary.hooks :as hooks]))

(def round-threshold
  "Accepted model responses in the first Turn that are enough to name it early."
  3)

(def minimax-provider-name
  "Provider name whose models title a Thread. One product decision, one place."
  "minimax")

(defn judge
  "Decides whether one committed event should name the Thread.

  Pure. `context` carries what `read-progress` reports plus the account's
  preference:

  - `:title` — the Thread's current title; anything but nil means somebody (the
    user or an earlier run) already owns it, and a second run must stay away.
  - `:first-turn` — `{:number :status :responses}`; the first Turn of a Thread is
    number 0, as everywhere else in storage.
  - `:preferences` — `{:auto-thread-title? boolean}`.
  - `:threshold` — optional override of `round-threshold`.

  Returns `{:reason :first-turn-completed|:round-threshold-reached …}` or nil.
  The earliest trigger wins: the third accepted response while the first Turn is
  still running, otherwise the end of a first Turn that finished sooner."
  [{:keys [preferences title first-turn threshold]
    :or {threshold round-threshold}}]
  (when (and (true? (:auto-thread-title? preferences))
             (nil? title))
    (when-let [{:keys [number status responses]} first-turn]
      (when (= 0 number)
        (let [responses (or responses 0)]
          (cond
            ;; A first Turn that never reaches the threshold is named when it is
            ;; over. A turn that failed, was cancelled or was interrupted says
            ;; less about the Thread than the work that follows it, so only a
            ;; completed one names it.
            (and (= :completed status) (<= responses threshold))
            {:reason :first-turn-completed :responses responses :threshold threshold}

            (and (= :running status) (<= threshold responses))
            {:reason :round-threshold-reached :responses responses :threshold threshold}))))))

(defn minimax-model
  "The account's MiniMax model, or nil: a model whose provider is named
   `minimax`. Nothing falls back to another provider — a missing model means the
   account cannot generate titles, which the callers report differently (a quiet
   `:info` record for the automatic hook, a `422` for the command)."
  [catalogue user-id]
  (when (and (string? user-id) (not (str/blank? user-id)))
    (let [provider-ids (into #{}
                             (comp (filter #(= minimax-provider-name
                                               (str/lower-case (str (:name %)))))
                                   (map :id))
                             (models/list-providers catalogue user-id))]
      (when (seq provider-ids)
        (some (fn [model] (when (contains? provider-ids (:provider-id model)) model))
              (models/list-models catalogue user-id))))))

(defn title-task-for
  "Title generation as the product offers it, for one account and Thread.

  `deps`:

  - `:catalogue` — the model catalogue (`com.zihao.agent-model.interface`).
  - `:model-options` — `(fn [thread-id {:config config}])` returning the model
    tasks; the same callback the Session runtimes use, so a title task and a
    round task speak one adapter.
  - `:load-journal` — `(fn [thread-id])` returning the durable journal the title
    summarizes.

  Returns nil when this account has no MiniMax model, otherwise a cold task
  yielding the title text."
  [{:keys [catalogue model-options load-journal]}]
  (fn [user-id thread-id]
    (when-let [model (minimax-model catalogue user-id)]
      (let [config (models/resolve-config catalogue user-id (:id model) nil)]
        (when-let [title-task (:title-task (model-options thread-id {:config config}))]
          (m/sp (m/? (title-task (load-journal thread-id)))))))))

(defn- run-now!
  "Runs one cold task to completion on the calling thread. The hook executor
   thread is the caller, so blocking here blocks only that run."
  [task]
  (let [done (promise)]
    (task #(deliver done [:ok %]) #(deliver done [:error %]))
    (let [[status value] @done]
      (if (= :ok status) value (throw value)))))

(defn- generate!
  [{:keys [title-task-for rename!]}
   {:keys [user-id thread-id title]} {:keys [reason]}]
  (if-let [task (title-task-for user-id thread-id)]
    (try
      (let [generated (some-> (run-now! task) str str/trim)]
        (if (str/blank? generated)
          (hooks/report! {:event :thread-title/empty :thread-id thread-id :reason reason} nil)
          ;; `rename!` is the guarded write: it only lands while the title is
          ;; still the one this run judged, so a user rename during the model
          ;; call wins.
          (rename! user-id thread-id title generated)))
      (catch Throwable error
        (hooks/report! {:stack? true
                        :event :thread-title/failed
                        :thread-id thread-id
                        :reason reason}
                       error)))
    ;; No MiniMax model for this account: expected, not a failure, and not worth
    ;; a warning on every first Turn. The rename command answers the same
    ;; question as a 422.
    (hooks/report! {:level :info
                    :event :thread-title/unavailable
                    :thread-id thread-id
                    :reason :no-minimax-model}
                   nil)))

(defn hook
  "The Thread-title hook for `hooks/service`.

  `deps` are `title-task-for`'s plus `:rename!` — `(fn [user-id thread-id
  expected-title title])`, the session service's guarded write."
  [deps]
  {:id :thread-title
   :kinds #{:round/completed :turn/completed}
   :judge judge
   :run (fn [context action] (generate! deps context action))})
