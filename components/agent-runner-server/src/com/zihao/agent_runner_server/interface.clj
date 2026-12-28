(ns com.zihao.agent-runner-server.interface
  "Server side of the Runner v2 protocol.

   - The in-memory registry of live connections and the per-connection JSON task.
   - The catalogue service: which Runner may run a tool for a user, plus committed
     row patches for the browser.
   - The delivery service: durable dispatch intents plus result/ACK handoff.

   One database handle and one registry serve all three; the composition root owns
   their lifecycle."
  (:require [com.zihao.agent-runner-server.catalogue.service :as catalogue]
            [com.zihao.agent-runner-server.delivery.service :as delivery]
            [com.zihao.agent-runner-server.delivery.store :as store]
            [com.zihao.agent-runner-server.registry :as registry]
            [com.zihao.agent-runner-server.server :as server]))

;; ---------------------------------------------------------------------------
;; Live runner-id -> connection entries.

(defn register!
  "Admits one live connection for a Runner id.

  Parameters:
  - `runners` — registry atom shared by every service of this Server.
  - `runner-id` — id the Runner reported; at most one live connection per id.
  - `entry` — connection entry map; `:token` is the identity `unregister!`
    checks and `:request-task` is what delivery uses to send RPCs.

  Returns: the registry map after admission.

  Throws `ex-info` with `:runner-id` when that id is already connected."
  [runners runner-id entry]
  (registry/register! runners runner-id entry))

(defn lookup
  "Reads the live connection entry of one Runner.

  Parameters:
  - `runners` — registry atom.
  - `runner-id` — Runner id to look up.

  Returns: the connection entry map, or nil when the Runner is offline."
  [runners runner-id]
  (registry/lookup runners runner-id))

(defn unregister!
  "Removes one Runner's connection entry if the caller still owns it.

  Parameters:
  - `runners` — registry atom.
  - `runner-id` — Runner id to remove.
  - `token` — the entry's `:token`; a replacement connection's entry is never
    removed by the previous connection's teardown.

  Returns: the registry map after the attempt."
  [runners runner-id token]
  (registry/unregister! runners runner-id token))

;; ---------------------------------------------------------------------------
;; The Server end of one Runner socket.

(defn connect!
  "Registers one authenticated Runner connection and starts its per-socket task.

  Parameters:
  - `runners` — registry atom.
  - `runner-id` — id of the connecting Runner; duplicates are rejected.
  - `wire-channel` — value channel whose `:send!` takes one protocol message map
    and `:close!` tears the socket down.
  - `opts` — optional:
    - `:request-timeout-ms` — bound on one RPC attempt, not one execution;
      defaults to 5000. A slower reply retires the link so the durable retry can
      probe the Runner instead of waiting behind a dead socket.

  Returns: `{:receive! :fail! :cancel!}` — the inbound mailbox, the failure
  injector, and the zero-argument cancellation. A disconnect fails pending RPC
  attempts (`ex-info` `:code :runner_disconnected`), never durable executions;
  `:request-id` identifies one transport attempt while the message's `:key`
  identifies the durable execution.

  Throws `ex-info` (`:runner-id`) when the Runner is already connected."
  ([runners runner-id wire-channel]
   (server/connect! runners runner-id wire-channel))
  ([runners runner-id wire-channel opts]
   (server/connect! runners runner-id wire-channel opts)))

(defn json-connection
  "Builds the authenticated JSON boundary for one Runner v2 WebSocket.

  Parameters:
  - `opts` — trusted host callbacks, already bound to the authenticated user:
    - `:connect!` — function of the encoded `wire-channel` returning the
      `connect!` link.
    - `:report!` — persists directories and the optional hello `:device-name`.
  - `text-channel` — `com.zihao.agent-net.channel` link; this boundary owns only
    the JSON codec and the handshake, while conditions and the platform adapter
    stay below it.

  Returns: `{:receive-text! :fail! :cancel!}` — `receive-text!` takes one raw
  socket message and must be invoked off the socket reader, because `:report!`
  may persist metadata. Call `:fail!` on socket close or error, including before
  the hello; no authentication is inferred from hello fields, and registry
  presence is installed only after the welcome was written.

  Protocol errors, rejected reports, and messages before the connection is
  ready close the link."
  [opts text-channel]
  (server/json-connection opts text-channel))

;; ---------------------------------------------------------------------------
;; Catalogue service.

(defn catalogue-service
  "Opens the Runner catalogue over one Server database and registry.

  Tells a host which Runners a user owns, whether they are online, and which
  reported directories a session may use. Adds no socket protocol and no
  authentication of its own.

  Parameters:
  - `db` — Server JDBC datasource, which may be shared with the delivery
    service; the catalogue's own tables are created here.
  - `runners` — registry atom the presence is read from and watched on.

  Returns: service map owned by the composition root:
  - `:for-user` — function of a TRUSTED host user id returning
    `{:snapshot :signal :report! :connect! :validate-directory!}`:
    - `:snapshot` — zero-argument map of that user's Runners with `:display-name`
      and `:online?`.
    - `:signal` — flow emitting
      `{:kind :snapshot|:delta :runners {id metadata-or-patch}}`.
    - `:report!` — function of `(id {:device-name ... :directories [path ...]})`
      committing before publishing. A directory-only report preserves the
      display name; a Runner cannot change owners.
    - `:connect!` — function of `(id wire-channel)` admitting a previously
      reported, owned Runner.
    - `:validate-directory!` — function of `(id path)` for session CREATION
      only; it requires a live Runner and a directory the Runner reported.
  - `:shutdown!` — zero-argument teardown that detaches registry notifications;
    stop observers first.

  Throws `ex-info` with `:code :user_required` for a blank user id, `:code
  :catalogue_stopped` after shutdown, `:code :runner_not_found` for a Runner the
  user does not own, `:code :runner_offline` when a session needs an offline
  Runner, and `:code :runner_directory_not_allowed` for an unreported workdir."
  [db runners]
  (catalogue/service db runners))

;; ---------------------------------------------------------------------------
;; Delivery service.

(defn delivery-service
  "Opens the durable delivery service over one Server database and registry.

  Owns dispatch intents and the result/ACK handoff, independently of business
  waits and socket attempts. Startup resumes pending dispatches and ACKs, even
  for sessions that were cancelled.

  Parameters:
  - `db` — Server JDBC datasource; the delivery tables are created here.
  - `runners` — registry atom deliveries are dispatched through.
  - `opts` — optional:
    - `:pause-task` — injectable cold clock task waited between attempts;
      defaults to a one-second sleep.

  Returns: service map:
  - `:execute-task` — function of `(key request)` returning a cold task that
    starts only when executed, waits while the Runner is offline before
    committing a dispatch intent, and completes with the durably stored machine
    result. Cancelling the observation never cancels an issued intent.
  - `:failures` — atom of fatal storage/protocol errors keyed by execution key;
    retryable network loss is not recorded there.
  - `:shutdown!` — zero-argument teardown that stops polling without changing
    durable state.

  `:execute-task` throws `ex-info` with `:code :delivery_shutdown` after
  shutdown, `:code :execution_key_conflict` when a key is reused for another
  request, and `:code :runner_protocol` for an invalid Runner reply."
  ([db runners] (delivery/service db runners))
  ([db runners opts] (delivery/service db runners opts)))

(defn machine-value
  "Converts one durable raw Runner result into the value a host consumes.

  Applied AFTER the raw result has been durably received, so `:result->value`
  projections and the model never see a partial result.

  Parameters:
  - `result` — raw machine result map (`:kind`, `:code`, `:message`, and for a
    success `:output` or `:image`).

  Returns: a successful result unchanged, retaining its text/diff/image/shell
  payload.

  Throws `ex-info` with the result's `:message`, `:code` (defaulting to
  `:runner_tool_failed`), `:runner/tool-result true` and the raw `:result` for
  any non-success, so a host can tell a business failure from infrastructure."
  [result]
  (delivery/machine-value result))

(defn tool-task
  "Adapts the session's `[context call]` tool contract to Runner execution.

  Server-local tools named in `server-tools` stay local and get the same
  `[context call]` contract, so a host tool can still address the durable
  turn/round it answers for. Everything else is dispatched to the Runner with a
  stable execution key scoped by session, turn, round and tool id.

  Parameters:
  - `delivery` — delivery service map from `delivery-service`.
  - `binding` — execution binding:
    - `:session-id` — owning session.
    - `:runner-id` — Runner the work is dispatched to.
    - `:workdir` — directory the tool runs in.
    - `:result->value` — optional function of `(execution-key raw-result)`
      projecting media after the complete raw result was received.
  - `server-tools` — map of tool name to a local `[context call]` task function.

  Returns: function of `(context call)` returning a cold task. A durable Runner
  result that failed is rethrown as the `machine-value` `ex-info`; any other
  failure (storage, protocol, service) is rethrown as `ex-info` with
  `:session/infrastructure true` so the Session runtime stops instead of
  treating it as a tool failure. Cancellation propagates unchanged."
  [delivery binding server-tools]
  (delivery/tool-task delivery binding server-tools))

;; Durable dispatch bookkeeping. The Session runtime uses `delivery-row` to tell a
;; subscribed local tool from one already handed to a Runner.
(defn initialize-deliveries!
  "Creates the delivery tables when they are absent.

  Parameters:
  - `db` — Server JDBC datasource.

  Returns: `db`. Idempotent, so it may run on every open and in every fixture."
  [db]
  (delivery/initialize! db))

(defn delivery-row
  "Reads the durable delivery row of one execution.

  Parameters:
  - `db` — Server JDBC datasource.
  - `key` — execution key vector.

  Returns: `{:key key :request request :result result :phase phase}` where
  `:phase` is `:pending`, `:ack`, or `:done`; nil when the key was never
  accepted."
  [db key]
  (delivery/load! db key))

(defn accept-delivery!
  "Commits one dispatch intent before any Runner is asked to run it.

  Parameters:
  - `db` — Server JDBC datasource.
  - `key` — execution key vector.
  - `request` — request map this key is dispatched with.

  Returns: the stored delivery row (see `delivery-row`).

  Throws `ex-info` (`:code :execution_key_conflict`) when the key was already
  used for a different request; re-accepting the identical request is a no-op."
  [db key request]
  (delivery/accept! db key request))

(defn complete-delivery!
  "Stores one Runner result and its ACK obligation in the same commit.

  Parameters:
  - `db` — Server JDBC datasource.
  - `key` — execution key vector.
  - `result` — raw machine result to store.

  Returns: the JDBC result of the update. The session may consume the result
  later, or may already have been cancelled; the ACK obligation survives either
  way."
  [db key result]
  (delivery/complete! db key result))

(defn compact-delivery!
  "Replace an unchanged receipt only after its host projection is independently durable."
  [db key original projected]
  (store/compact! db key original projected))

(defn receive-upload!
  "Accept a result stream for an authenticated Runner's current upload ticket."
  [service runner-id upload-id content-length body]
  (delivery/receive-upload! service runner-id upload-id content-length body))
