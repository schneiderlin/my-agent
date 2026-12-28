(ns com.zihao.agent-runner-wire.interface
  "The portable Runner v2 contract: wire codec, result shape, connection state
   machine and the admission core.

   This brick is consumed by the native Jolt Runner as well as the JVM Server, so
   it must stay free of `next.jdbc`, Ring and any other server-only dependency."
  (:require [com.zihao.agent-runner-wire.connection :as connection]
            [com.zihao.agent-runner-wire.execution.core :as execution-core]
            [com.zihao.agent-runner-wire.result :as result]
            [com.zihao.agent-runner-wire.wire :as wire]))

;; JSON v2 frames.
(defn welcome
  "Answers a Runner hello frame with the protocol v2 welcome, or with an upgrade error.

  Parameters:
  - `hello` — decoded inbound frame map:
    - `:kind` — must be `\"hello\"` for a v2 Runner.
    - `:protocol` — must be `2`; other values are rejected.
    - other keys (`:device-name`, `:directories`) — ignored here; the Server keeps
      whatever it needs from the frame itself.

  Returns: `{:kind \"welcome\" :protocol 2}` for a v2 hello, otherwise
  `{:kind \"error\" :code \"runner_upgrade_required\" :message \"...\"}`; this
  function never throws for an old Runner."
  [hello]
  (wire/welcome hello))

(defn encode
  "Encodes one protocol message as a JSON v2 frame string.

  Parameters:
  - `message` — protocol message map:
    - `:op` — optional; when present the frame is a `request`/`reply` frame,
      otherwise `message` is written as its own frame kind (for example a
      `hello` or `directories` frame).
    - `:request-id` — required for request/reply frames; the wire field is
      `request_id`.
    - `:key` — optional execution key, written as `execution_key`.
    - `:request` — optional execution request map, rewritten with snake_case
      keys (`:session-id` -> `session_id`, `:runner-id` -> `runner_id`,
      `:turn-id` -> `turn_id`).
    - `:query` — optional poll query, written unchanged.
    - `:response` — required for a `:reply` frame; written unchanged.

  Returns: JSON text with non-ASCII characters left unescaped, ready to write to
  a text channel."
  [message]
  (wire/encode message))

(defn decode
  "Parses one JSON v2 frame string into a protocol message map.

  Parameters:
  - `text` — one frame's text; surrounding whitespace is trimmed.

  Returns: the same map `decode-message` produces for the parsed frame.

  Throws `ex-info` with `:code :runner_protocol` when the frame exceeds 32 MiB,
  and the JSON reader's error when `text` is not a single well-formed JSON
  object (trailing data after the object is rejected, not ignored)."
  [text]
  (wire/decode text))

(defn decode-message
  "Converts one already-parsed JSON frame map into an internal protocol message.

  Parameters:
  - `message` — frame map with keyword keys, as produced by the JSON reader:
    - `:kind` — optional; `\"request\"` / `\"reply\"` are recognized as RPC
      frames, any other value leaves the map untouched.
    - `:request_id` — required for RPC frames; non-blank string.
    - `:op` — request operation name, keywordized.
    - `:execution_key` — optional execution key, becomes `:key`.
    - `:request` — optional execution request, rewritten back to kebab-case
      keys (`session_id` -> `:session-id`, `runner_id` -> `:runner-id`,
      `turn_id` -> `:turn-id`).
    - `:query` — optional poll query, passed through.
    - `:response` — reply payload; a `:state` string is keywordized.

  Returns: for an RPC frame, `{:op :reply ...}` or
  `{:op <operation> :request-id ... :key ... :request ... :query ...}`; for any
  other frame, `message` unchanged.

  Throws `ex-info` (`\"Expected JSON object\"`, `:code :runner_protocol`) when
  `message` is not a map, and `ex-info` (`\"request_id is required\"`, same
  code) when an RPC frame has no usable `:request_id`."
  [message]
  (wire/decode-message message))

;; Structured machine results.
(defn validate!
  "Validates one structured Runner result and returns it unchanged.

  Parameters:
  - `result` — machine result map, never UI/model text:
    - `:kind` — required; `\"succeeded\"` requires a string `:output`,
      `\"failed\"` / `\"cancelled\"` require a string `:message`.
    - `:code` — optional failure code.
    - `:retryable` — optional retry flag.
    - `:image` — optional image attachment map:
      - `:name` — required non-blank string file name.
      - `:media_type` — required; one of `image/png`, `image/jpeg`, `image/gif`,
        `image/webp`.
      - `:data_base64` — required standard base64 body whose decoded size is
        between 1 byte and 10 MiB.

  Returns: `machine-result` unchanged when it is valid, so it can be threaded
  inline.

  Throws `ex-info` (`:code :invalid_tool_result`) when the result is not a map
  or the discriminant fields are wrong, and `ex-info`
  (`:code :invalid_tool_image`) when `:image` is present but not a valid image
  attachment."
  [machine-result]
  (result/validate! machine-result))

(defn failure
  "Builds a structured failed Runner result.

  Parameters:
  - `code` — failure code, keywordized or string; stored with `name` applied.
  - `message` — human-readable failure message; must be a string to pass
    `validate!`.

  Returns: `{:kind \"failed\" :code \"<code>\" :message message :retryable false}`."
  [code message]
  (result/failure code message))

;; One task owns a duplex runner socket.
(defn connection
  "Builds the runner connection state machine over one duplex value channel.

  Each protocol message is transferred discretely (never combined). The returned
  task executes exactly once, owns the only consumer of both flows, and closes
  the channel when it ends. There is no replay and no reconnect here: the caller
  builds a new connection instead.

  Parameters:
  - `channel` — value channel (`com.zihao.agent-net.channel/encode`):
    - `:send!` — function of `(message success failure)` reporting local write
      completion.
    - `:close!` — zero-argument function tearing the link down.
  - `handle-task` — function of `(send-task message)` returning a task that
    handles one inbound message; the `message` is whatever the receive side put
    on the inbound mailbox (`receive!`), and `send-task` is a cold task that
    waits for the local write of one outbound message and then completes with
    that write's acknowledgement.

  Returns: map with
  - `:receive!` — mailbox to feed with inbound protocol messages;
  - `:fail!` — deferred that accepts one throwable to fail the connection with;
  - `:send-task` — cold task sending one outbound message, completing after the
    local write;
  - `:task` — the connection task; completing it means the link ended, and it
    throws `ex-info` (`:code :runner_disconnected`) into anything waiting on
    `:send-task` once the outbound side has ended."
  [channel handle-task]
  (connection/connection channel handle-task))

;; Portable admission contract, shared by the JVM adapter and the native Runner.
(defn handle-execution!
  "Applies one execution operation to the caller's admission store.

  There is no store here: the process owner serializes calls and supplies the
  ports, so the same contract runs on the JVM Server and in the native Runner.
  An adapter commits `accept!` before `start!`.

  Parameters:
  - `ports` — admission ports map:
    - `:lookup` — function of `key` returning the stored entry
      `{:request request :response response}` or nil.
    - `:accept!` — function of `(key request)` persisting the accepted request
      before any work starts.
    - `:deliver!` — function of `key` releasing a completed result to its
      owner; called only by `:ack` on a completed execution.
    - `:start!` — function of `(key request)` starting the work.
  - `message` — operation map:
    - `:op` — required; `:execute`, `:poll`, or `:ack`.
    - `:key` — required; non-empty vector of strings/integers identifying the
      execution.
    - `:request` — required for `:execute`; the request map being admitted.

  Returns: `{:state :running}` for a newly accepted execution; the stored
  response for an already accepted `:execute` or a known `:poll`; `{:state
  :missing}` for an unknown key; the stored response for `:ack`.

  Throws `ex-info` (`:code :invalid_execution_key`) when `:key` is not a
  non-empty vector of strings/integers, `ex-info`
  (`:code :invalid_execution_request`) when `:execute` carries no request map,
  `ex-info` (`:code :execution_key_conflict`) when the same key is reused for a
  different request, and `ex-info` (`:code :invalid_execution_operation`) for an
  unknown `:op`."
  [ports message]
  (execution-core/handle! ports message))
