(ns com.zihao.agent-model.interface
  "Model providers, the BAML relay, the server-side model loop adapter and the
   in-flight request read model.

   The engine is the generated BAML Java SDK, so this brick only builds and runs
   against the host classpath a project supplies through its `:baml` alias."
  (:require [com.zihao.agent-model.baml-agent :as baml-agent]
            [com.zihao.agent-model.baml-relay :as baml-relay]
            [com.zihao.agent-model.request-trace :as request-trace]
            [com.zihao.agent-model.model-provider :as providers]
            [com.zihao.agent-model.model-request-server :as model-request]))

(defn request-input-trace
  "Trusted host access to the native relay input trace; callers supply the account owner."
  [path]
  (let [db (request-trace/open! path)]
    {:record! (partial request-trace/record! db)
     :read-round (partial request-trace/read-round db)}))

;; Server agent loop adapter.
(defn options-for
  "Builds the `options-for` callback the session loop asks for per session.

  Parameters:
  - `opts` — host wiring map:
    - `:catalogue` — provider/model catalogue handle from `service`.
    - `:definition` — global host agent definition
      `{:prompt string :tools [{:name :description :input-schema}]}`, never user
      CRUD.
    - `:owner-for` — optional function of `session-id` returning the owning user
      id; without it the owner is read from the session's frozen `:config`.
    - `:read-image` — optional function of `(user-id asset-id)`; it MUST
      authorize image access and return that asset as
      `{:media_type mime :bytes byte-array}`. Nothing here fetches provider
      URLs, and the adapter — not the host — decides how one stored image
      becomes provider media.

  Returns: function of `(session-id {:keys [config]})` returning that session's
  model-loop options:
  - `:config` — the frozen config the session was created with.
  - `:context-token-bound` — function of `journal` estimating reserved context
    tokens, with a deliberately large per-image allowance.
  - `:round-task` — cold task `[journal emit!]` running one model round; it
    throws `ex-info` (`:code :images_not_supported`) when the model cannot take
    the journal's images.
  - `:title-task` — cold task `[journal]` producing a thread title from the
    conversation, throwing `ex-info` (`:status` 422, `:code
    :empty_conversation`) when there is nothing to summarize.
  - `:summarize-task` — cold task taking
    `{:previous :history :retained :instructions :max-summary-tokens}` and
    returning `{:summary :usage :stop-reason :request-id :tool-calls}`.

  A frozen `:agent-definition` and `:creation-context` (`:agents-md`, `:skills`,
  `:shell-instructions`) override the host definition on session replay, and the
  owner check throws `ex-info` (`:code :model_owner_mismatch`) before any
  credential is read."
  [opts]
  (baml-agent/options-for opts))

(defn round-task
  "Runs one cold model round against an already chosen request template.

  Parameters:
  - `request-for` — function of `journal` returning the generated
    `RelayRequest` template to adapt (see `fixture-request`).
  - `journal` — conversation journal: messages with `:role` (`:user`,
    `:assistant`, `:tool`), `:content`, `:client-id`, `:id`.
  - `emit!` — function receiving ordered stream event maps, each with `:kind`
    (`:text-delta`, `:reasoning-delta`, `:tool-use-done`, `:usage`, `:done`,
    `:error`); it must return promptly and not throw.

  Returns: cold task completing with
  `{:ok? :content :text :tool-calls :usage :stop-reason ...}`, where final
  content — not the streamed previews — decides the tool calls to execute.

  Throws `ex-info` (`:code :model_call_failed`) for a failed call, with
  `:model/error :context-overflow` for a provider context overflow. The normalized
  classification is under `:error` (public) and the upstream diagnostics under
  `:error/trusted`, which durable storage and logs keep and reader projections
  strip; credentials themselves are never included."
  [request-for journal emit!]
  (baml-agent/round-task request-for journal emit!))

(defn model->java
  "Builds the generated Java model for one frozen session selection.

  Only custom (user-owned) models exist here: there is no environment credential
  fallback, and the credential is read at call time.

  Parameters:
  - `catalogue` — provider/model catalogue handle from `service`.
  - `user` — authenticated user id; it must equal the config's `:user-id`.
  - `config` — frozen model selection map:
    - `:user-id` — required; owner of the selection.
    - `:model-id` — model row id.
    - `:provider-id` — provider the credential is read from.
    - `:protocol` — `:openai-chat-completions`, `:openai-responses`, or
      `:anthropic-messages`.
    - `:base-url` — provider base URL.
    - `:remote-model` — provider model name.
    - `:effort` — optional reasoning effort.
    - `:max-output-tokens` — output token cap.
    - `:reasoning-replay` — optional reasoning replay flag.
  - `session-id` — owning session id; used as the Responses prompt cache key
    and the OpenCode Go routing header across rounds, retries and summaries.
  - `program` — optional relay program identity (see `request-template`), which
    the model renders for: a title call and an agent turn speak the same wire but
    one uses the model differently. Nil is `:agent-turn`.

  Returns: the generated `RelayModel` value. It carries the secret, so it must
  never be persisted or logged.

  Throws `ex-info` (`:code :model_owner_mismatch`) when `user` does not own the
  config, `:code :unknown_relay_program` for an unknown program keyword, and the
  `current-credential` errors when the provider has no stored credential."
  ([catalogue user config session-id]
   (baml-agent/model->java catalogue user config session-id))
  ([catalogue user config session-id program]
   (baml-agent/model->java catalogue user config session-id
                           (baml-agent/program-id program))))

(defn request-template
  "Builds the relay request *template* one turn adapts.

  This is the template `round-task`'s `request-for` documents: a program identity,
  a model, a prompt and the tools the model may call. It is journal-independent
  because `round-task` installs the journal into it itself, so a caller that runs
  one prompt over a growing conversation builds the template once and returns it
  unchanged from `request-for`.

  Parameters:
  - `opts` — map:
    - `:catalogue` — provider/model catalogue handle from `service`.
    - `:user` — authenticated owner id.
    - `:config` — frozen model selection, as `model->java` documents it.
    - `:session-id` — the routing identity this call is accounted under.
    - `:program` — required program identity, one of `:agent-turn`,
      `:graph-extractor`, `:graph-auditor`, `:thread-title`,
      `:compaction-summary`. A graph run passes its own program so a trace or a
      token budget can tell it apart from a Thread turn.
    - `:prompt` — the system prompt the caller composed.
    - `:tools` — the model's tool declarations
      (`{:name :description :input-schema}`).
    - `:tenant-id` — optional trace tenant; defaults to `:user`.

  Returns: the generated `RelayRequest` template, to hand to `round-task` or
  `invoke-task`. It carries a model, and therefore the account's credential: never
  persist it, never log it.

  Throws `ex-info` (`:code :unknown_relay_program`) for an unknown program — a
  misspelling must not be charged to the default program — plus the errors
  `model->java` documents."
  [opts]
  (baml-agent/request-template opts))

(defn journal->java
  "Converts one conversation journal to the generated Java `Journal`.

  Parameters:
  - `read-image` — optional function of `asset-id` returning the media parts the
    model reads for that image: one `{:data_base64 :media_type}` map, or a
    vector of them when a model's limits make one stored image reach it as
    several parts (see `com.zihao.agent-model.image`).
  - `journal` — conversation journal. Supports `:text`/`:images` user messages,
    structured tool maps with `:media`, and an explicit `:content` vector of
    `{:text s}` or `{:asset-id id}` parts.

  Returns: the generated `Journal` value.

  Throws `ex-info` (`:code :image_unavailable`) when an image asset cannot be
  read or has an unsupported media type, and `ex-info` (`:code
  :unsupported_content`) for a block that is neither text nor an image."
  ([journal] (baml-agent/journal->java journal))
  ([read-image journal] (baml-agent/journal->java read-image journal)))

;; BAML relay: one streaming engine call.
(defn invoke-task
  "Wraps one generated relay request as a cold streaming task.

  Parameters:
  - `request` — the generated `RelayRequest` to execute; it is consumed once per
    execution.
  - `emit!` — function receiving ordered event maps (`:kind` `:text-delta`,
    `:reasoning-delta`, `:tool-use-done`, `:usage`, `:done`, `:error`); it must
    return promptly and not throw, because it runs on a native callback thread.

  Returns: cold task `[success failure]` that completes with the authoritative
  result map `{:ok? :program :model :turn-json :output-json :usage :stop-reason
  :error}`. A model failure is `{:ok? false}`, not a task exception; a cancelled
  call fails with `Cancelled`. Cancelling the returned task cancels the engine
  call."
  [request emit!]
  (baml-relay/invoke-task request emit!))

(defn fixture-request
  "Builds a generated request served by the BAML fixture: no provider, no network.

  Parameters:
  - `opts` — fixture map:
    - `:request-id` — optional; defaults to a fresh random uuid.
    - `:text` — optional response text; defaults to `\"Fixture response\"`.
    - `:thinking` — optional reasoning text.
    - `:chunk-size` — optional stream chunk size; defaults to 3.
    - `:tool-name` / `:tool-args-json` — optional single tool call to emit.
    - `:failures` — optional scripted failure mode for the fixture.
    - `:program` — optional program identity; defaults to `:AgentTurn`. A
      knowledge-graph caller passes `:GraphExtractor` or `:GraphAuditor`.

  Returns: the generated `RelayRequest` to hand to `invoke-task`, `round-task` or
  `model-request!`."
  [opts]
  (baml-relay/fixture-request opts))

;; Configured providers and models, owned per user.
(defn service
  "Opens the user-owned provider and model catalogue in one SQLite file.

  Creates only its own tables. Every `user` argument must come from
  authenticated host authority, never from HTTP input; ids are generated here
  and can never be reassigned.

  Parameters:
  - `path` — file path of the catalogue database; parent directories are
    created.

  Returns: catalogue handle map with `:db`, to pass to every other provider and
  model function."
  [path]
  (providers/service path))

(defn set-credential!
  "Rotates or removes one provider's stored credential.

  Works for a deleted provider too, to repair its identity. Setting a credential
  does not restore a deleted provider to new-session selection.

  Parameters:
  - `catalogue` — catalogue handle from `service`.
  - `user` — authenticated owner id.
  - `id` — provider id.
  - `credential` — new secret string, or nil to remove the stored credential
    without changing provider or model identity.

  Returns: nil.

  Throws `ex-info` with `:code :user_required` for a blank owner, `:code
  :invalid_credential` for a blank string, and `:code :provider_not_found` for
  an unknown provider."
  [catalogue user id credential]
  (providers/set-credential! catalogue user id credential))

(defn current-credential
  "Reads one provider's stored credential for an outgoing call.

  Execution-only capability: the value must never be returned over HTTP or
  persisted.

  Parameters:
  - `catalogue` — catalogue handle from `service`.
  - `user` — authenticated owner id.
  - `provider-id` — provider the credential belongs to.

  Returns: the credential string.

  Throws `ex-info` with `:code :provider_not_found` for an unknown provider and
  `:code :provider_credential_missing` when none is stored."
  [catalogue user provider-id]
  (providers/current-credential catalogue user provider-id))

(defn static-chat-model
  "One host-configured Chat Completions model. Pass :catalogue to options-for;
   only :config may be persisted. The credential lives in the process only."
  [owner data key]
  (providers/static-chat-model owner data key))

(defn create-provider!
  "Creates one user-owned model provider, optionally with its first model.

  Parameters:
  - `catalogue` — catalogue handle from `service`.
  - `user` — authenticated owner id.
  - `data` — `{:preset-id string}` to create the official provider and its
    code-managed initial model, or a custom provider config:
    - `:name` — required; non-blank display name.
    - `:protocol` — required; `:openai-chat-completions`, `:openai-responses`, or
      `:anthropic-messages`.
    - `:base-url` — required; `http`/`https` URL with a host and no user info,
      query, or fragment.
  - `credential` — required; non-blank secret stored with the provider.
  - `initial-model` — custom providers only; optional model config (same shape as `create-model!`
    `data`) created in the same transaction; `:provider-id` is filled in here.

  Returns: the public provider map (`:id`, config keys, `:credential-present?
  true`) plus `:models [model]` when `initial-model` was supplied. The secret is
  never included.

  Throws `ex-info` with `:code :invalid_provider`, `:code :invalid_credential`,
  `:code :user_required`, `:code :invalid_model_fields`, or `:code
  :invalid_model`."
  ([catalogue user data credential]
   (providers/create-provider! catalogue user data credential))
  ([catalogue user data credential initial-model]
   (providers/create-provider! catalogue user data credential initial-model)))

(defn update-provider!
  "Replaces one provider's public config, keeping its id and credential.
  Providers with an official model reject edits with `:invalid_provider`.

  Parameters:
  - `catalogue` — catalogue handle from `service`.
  - `user` — authenticated owner id.
  - `id` — provider id.
  - `data` — new provider config (`:name`, `:protocol`, `:base-url`; see
    `create-provider!`).

  Returns: the updated public provider map.

  Throws `ex-info` with `:code :invalid_provider` for a bad config, `:code
  :invalid_model_fields` for unexpected keys, `:code :provider_not_found` when
  the provider is unknown or deleted, and `:code :user_required`."
  [catalogue user id data]
  (providers/update-provider! catalogue user id data))

(defn delete-provider!
  "Soft-deletes one provider and its credential.

  The row keeps its identity so existing sessions can still show what they were
  created with, and `resolve-config` refuses it for new sessions.

  Parameters:
  - `catalogue` — catalogue handle from `service`.
  - `user` — authenticated owner id.
  - `id` — provider id.

  Returns: nil.

  Throws `ex-info` with `:code :provider_not_found` for an unknown provider and
  `:code :user_required`."
  [catalogue user id]
  (providers/delete-provider! catalogue user id))

(defn list-providers
  "Lists one user's live providers.

  Parameters:
  - `catalogue` — catalogue handle from `service`.
  - `user` — authenticated owner id.

  Returns: vector of public provider maps ordered by id; deleted providers are
  omitted and credentials are never included.

  Throws `ex-info` with `:code :user_required` for a blank owner."
  [catalogue user]
  (providers/list-providers catalogue user))

(defn create-model!
  "Creates one user-owned model under an existing provider.

  Parameters:
  - `catalogue` — catalogue handle from `service`.
  - `user` — authenticated owner id.
  - `data` — model config:
    - `:name` — required; non-blank.
    - `:provider-id` — required; an existing live provider of this user.
    - `:remote-model` — required; provider model name.
    - `:context-window` — required; positive integer token limit.
    - `:max-output-tokens` — required; positive integer that leaves room for the
      prompt inside the context window.
    - `:supports-images` — required; boolean.
    - `:effort-options` — optional vector of distinct non-blank effort names.
    - `:default-effort` — optional; must be one of `:effort-options`.
    - `:reasoning-replay` — optional boolean; only for
      `:openai-chat-completions` providers.

  Returns: the public model map (`:id` plus the config).

  Throws `ex-info` with `:code :invalid_model`, `:code :invalid_model_fields`,
  `:code :provider_not_found`, and `:code :user_required`."
  [catalogue user data]
  (providers/create-model! catalogue user data))

(defn update-model!
  "Replaces one custom model's config, keeping its id. Official models
  reject edits with `:invalid_model_fields`.

  Parameters:
  - `catalogue` — catalogue handle from `service`.
  - `user` — authenticated owner id.
  - `id` — model id.
  - `data` — new model config (same keys as `create-model!`).

  Returns: the updated public model map.

  Throws `ex-info` with `:code :model_not_found`, `:code :invalid_model`,
  `:code :invalid_model_fields`, `:code :provider_not_found`, and `:code
  :user_required`."
  [catalogue user id data]
  (providers/update-model! catalogue user id data))

(defn delete-model!
  "Deletes one model row.

  Parameters:
  - `catalogue` — catalogue handle from `service`.
  - `user` — authenticated owner id.
  - `id` — model id.

  Returns: nil.

  Throws `ex-info` with `:code :model_not_found` and `:code :user_required`."
  [catalogue user id]
  (providers/delete-model! catalogue user id))

(defn list-models
  "Lists one user's models whose provider is still live.

  Parameters:
  - `catalogue` — catalogue handle from `service`.
  - `user` — authenticated owner id.

  Returns: stored models ordered by id, excluding deleted providers, then
  the local owner's enabled ChatGPT models in account catalogue order.
  Preset models include a string `:preset-id` and current preset parameters.

  Throws `ex-info` with `:code :user_required` for a blank owner."
  [catalogue user]
  (providers/list-models catalogue user))

(defn resolve-config
  "Resolves a model reference for display or one execution.

  Parameters:
  - `catalogue` — catalogue handle from `service`.
  - `user` — authenticated owner id.
  - `model-id` — model the session selects.
  - `effort` — optional reasoning effort; nil uses the model's default effort.

  Returns: the frozen selection map with `:user-id`, `:model-id`, `:name`,
  `:remote-model`, `:provider-id`, `:context-window`, `:max-output-tokens`,
  `:supports-images`, `:reasoning-replay`, the provider's `:protocol` and
  `:base-url`, and `:effort` when one applies. Local subscription models have
  `:provider-source :chatgpt-plan` instead of a configurable `:base-url`.
  `:name` and `:remote-model` are
  kept so a durable session can still render a selection whose catalogue row was
  later renamed or deleted.

  Throws `ex-info` with `:code :invalid_effort` when `effort` is not one of the
  model's options, plus `:code :model_not_found`, `:code :provider_not_found`,
  `:code :invalid_model`, and `:code :user_required`."
  [catalogue user model-id effort]
  (providers/resolve-config catalogue user model-id effort))

;; In-flight model request read model.
(defn model-request!
  "Starts one in-flight model request and exposes its aggregate signal.

  Parameters:
  - `request` — optional generated `RelayRequest` to execute (see
    `fixture-request`). Without one, the aggregate stays a manual demo driven by
    `:append!`.

  Returns: request map:
  - `:signal` — aggregated state signal, for `flow-for`.
  - `:cancel!` — zero-argument cancellation that stops the actual model call
    even while clients still subscribe.
  - `:result` — with a request, a task completing with the authoritative result
    (and failing with it when it did not succeed).
  - `:append!` — without a request, function of `text` appending to the manual
    aggregate.

  The request owns the keep-reading subscriber, so the aggregate stays current
  without any client."
  ([] (model-request/model-request!))
  ([request] (model-request/model-request! request)))

(defn flow-for
  "Builds the read flow of one in-flight model request.

  Parameters:
  - `request` — request map from `model-request!`.

  Returns: flow whose first transfer is tagged `:kind :snapshot` and later ones
  `:kind :delta`, possibly batched, carrying the aggregated request state."
  [request]
  (model-request/flow-for request))
