(ns com.zihao.agent-session-state.failure
  "A round failure has two tiers, and this namespace is the line between them.

   - The **trusted** half is provider diagnostics: the upstream message, the
     provider body summary, the exception type. It is durable (a failed round's
     `round_edn`) and printable (the Server's structured log line), and it is
     exactly what `docs/decisions/my-agent-model-errors.md` requires internal
     surfaces to keep.
   - The **public** half is what a reader may see: a stable code, a
     classification, the upstream status, and the provider name. It reaches the
     browser through the session flow and the Lite page through the same fold.

   The two travel together in one map — `trusted-key` holds the trusted map —
   so a failure is assembled once. Every reader-visible exit (`event->delta`,
   `store/round-view`, a terminated session) passes the error through
   `public-error`, so the trusted half never crosses the presentation boundary,
   the same way `com.zihao.agent-session.tool-result` keeps one envelope shape on
   both sides.

   `classify` is the only place that turns those facts into a failure kind. Hosts
   own the words; this brick owns the taxonomy, so My Agent Web, Lite and any
   later surface cannot drift into three different answers for one 401."
  (:require [clojure.string :as str]))

(def trusted-key
  "Key holding the trusted half inside a round error map. Readers never see it;
   `public-error` is what removes it."
  :error/trusted)

(defn trusted-error
  "The trusted diagnostics of one round error, or nil.

  Parameters:
  - `error` — a round `:error` map, or nil.

  Returns: the provider diagnostic map (message, upstream body summary, exception
  type, …) for logs and durable storage, or nil when the failure carried none."
  [error]
  (get error trusted-key))

(defn public-error
  "The reader-visible form of one round error.

  Parameters:
  - `error` — a round `:error` map, or nil.

  Returns: the same map without `trusted-key`; non-map values and nil pass
  through unchanged, because a reader may still hold a pre-classification row."
  [error]
  (if (map? error) (dissoc error trusted-key) error))

(def kinds
  "Every classification `classify` can return.

  - `:auth` — the provider rejected the credential (HTTP 401/403).
  - `:rate-limit` — quota or concurrency exhausted (HTTP 429).
  - `:transport` — the request never completed: connection, proxy, DNS.
  - `:timeout` — the model call exceeded its deadline.
  - `:context-overflow` — the request no longer fits the model window.
  - `:config` — the frozen selection is unusable (unknown model, bad provider).
  - `:request` — the provider refused this request (HTTP 400/404/422).
  - `:provider` — the provider answered, but unusably (5xx, undecodable body).
  - `:validation` — the Server refused the round before it left (a rejected
    tool batch, a refused transition); retrying is meaningful.
  - `:image-budget` — the round's images exceed what the model accepts, which the
    Server computed before sending anything; retrying unchanged repeats it.
  - `:unknown` — no classification survived."
  #{:auth :rate-limit :transport :timeout :context-overflow :image-budget
    :config :request :provider :validation :unknown})

(def ^:private retryable-kinds
  "Kinds where asking again can plausibly succeed. Credential, configuration,
   context-window and image-budget failures are excluded: retrying them repeats
   the same failure, which is what the old single message told users to do."
  #{:rate-limit :transport :timeout :provider :request :validation :unknown})

(defn retryable?
  "Whether a failure of `kind` is worth retrying."
  [kind]
  (contains? retryable-kinds kind))

(defn- overflow?
  [{:keys [status-code] :as error}]
  (or (= :context-overflow (get error :model/error))
      (= :ContextOverflow (:category error))
      (= 413 status-code)))

(def ^:private category-names
  "The normalized categories the model boundary produces. A round written before
   the public half carried `:category` kept the same value in `:model/error`, so
   an existing failure classifies the same way as a new one."
  #{:Authentication :Configuration :ContextOverflow :RateLimit :Transport
    :InvalidRequest :InvalidResponse :Provider :Timeout :Internal})

(defn- category-of
  [error]
  (let [category (:category error)
        legacy (get error :model/error)]
    (cond
      (contains? category-names category) category
      (contains? category-names legacy) legacy)))

(def ^:private configuration-codes
  "Codes the Server raises while assembling a Round: the frozen selection, its
   credential or its compaction budget is missing or unusable. They are
   configuration failures, not refused content, so the copy must send the reader
   to settings instead of offering a retry."
  #{:compaction_unavailable :compaction_budget_missing
    :model_owner_mismatch :provider_not_found :provider_credential_missing
    :invalid_model_fields :model_not_found :invalid_credential
    :invalid_configuration})

(defn- kind-of
  [{:keys [status-code code] :as error}]
  (let [category (category-of error)]
    (cond
    (overflow? error) :context-overflow
    (or (= :Authentication category) (contains? #{401 403} status-code)) :auth
    (or (= :RateLimit category) (= 429 status-code)) :rate-limit
    (= :Timeout category) :timeout
    (= :Transport category) :transport
    (= :Configuration category) :config
    (= :InvalidRequest category) :request
    (contains? #{:Provider :InvalidResponse :Internal} category) :provider
    ;; A model call that failed before the provider answered (the transport
    ;; layer's own exception) carries no category, only the loop's code.
    (= :model_call_failed code) :transport
    ;; A Round that could not even be assembled.
    (contains? configuration-codes code) :config
    ;; The request's own images cannot fit the model, whatever the provider says.
    (= :image_budget_exceeded code) :image-budget
    ;; Any other code was raised by the Server itself: a rejected batch, a
    ;; refused retry, a learning rule. Nothing left the machine.
    code :validation
    :else :unknown)))

(defn- facts
  [{:keys [status-code provider] :as error}]
  (let [category (category-of error)
        stage (or (get error :model/stage) (get error :stage))]
    (cond-> (cond-> {}
              category (assoc :category category)
              status-code (assoc :status-code status-code)
              provider (assoc :provider provider)
              (and stage (not= :compaction stage)) (assoc :stage stage))
      ;; A failure inside compaction never reached the business request, so the
      ;; presentation says where it happened instead of blaming the round.
      (= :compaction (get error :stage)) (assoc :compaction? true))))

(defn classify
  "Classifies one retryable-or-not failure for presentation.

  Parameters:
  - `error` — a reader-visible round `:error` map (see `public-error`), or nil.

  Returns: map with
  - `:kind` — one of `kinds`.
  - `:retryable?` — whether asking again can plausibly succeed.
  - `:facts` — reader-safe facts for a detail line, only the ones the failure
    actually carries: `:category`, `:status-code`, `:provider`, `:stage`
    (the model stage, never the loop's `:compaction` scope) and `:compaction?`."
  [error]
  (let [kind (kind-of (if (map? error) error {}))]
    {:kind kind
     :retryable? (retryable? kind)
     :facts (facts (if (map? error) error {}))}))

(defn- joined
  [parts]
  (let [text (str/join " · " (remove str/blank? (map str parts)))]
    (when-not (str/blank? text) text)))

(defn detail-line
  "One reader-safe technical line for a classified failure, or nil.

  Parameters:
  - `facts` — the `:facts` map `classify` returned.

  Returns: e.g. `\"HTTP 401 · openai\"`; nil when the failure carried neither an
  upstream status nor a provider name."
  [{:keys [status-code provider]}]
  (joined [(when status-code (str "HTTP " status-code)) provider]))
