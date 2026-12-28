(ns com.zihao.agent-rf2-chat-surface.interface
  "Scoped chat state, queries, commands and transport for RF2 applications."
  (:require
   [com.zihao.agent-rf2-chat-surface.command-model :as command-model]
   [com.zihao.agent-rf2-chat-surface.host.model :as host]
   [com.zihao.agent-rf2-chat-surface.preferences :as preferences]
   [com.zihao.agent-rf2-chat-surface.session.model :as session-model]
   [com.zihao.agent-rf2-chat-surface.scope :as scope]
   [com.zihao.agent-rf2-chat-surface.turn-trajectory :as turn-trajectory]
   [com.zihao.agent-rf2-chat-surface.ui.conversation.item :as conversation-item-model]
   [com.zihao.agent-rf2-chat-surface.ui.conversation.model :as conversation-model]
   [com.zihao.agent-rf2-chat-surface.ui.conversation.shared :as conversation-shared]
   [com.zihao.agent-rf2-chat-surface.ui.thread-selector.model :as thread-selector-model]
   #?(:cljs [com.zihao.markdown-rendering.interface :as markdown-rendering])
   #?(:cljs [com.zihao.agent-rf2-chat-surface.command :as command])
   #?(:cljs [com.zihao.agent-rf2-chat-surface.keystroke :as keystroke])
   #?(:cljs [com.zihao.agent-rf2-chat-surface.http :as http])
   #?(:cljs [com.zihao.agent-rf2-chat-surface.markdown :as markdown])
   #?(:cljs [com.zihao.re-frame-runtime.interface.flow :as flow])
   #?(:cljs [com.zihao.agent-rf2-chat-surface.sub :as sub])
   #?(:cljs [com.zihao.agent-rf2-chat-surface.wire :as wire])
   #?(:cljs [com.zihao.agent-rf2-chat-surface.ui.agent-drawer.event :as agent-drawer-event])
   #?(:cljs [com.zihao.agent-rf2-chat-surface.ui.thread-selector.event :as thread-selector-event])))

;; Scoped state paths: one surface can be embedded several times in one app-db.
(def default-root-path
  "Root state path an unscoped surface reads and writes (an empty vector, i.e.
  app-db itself)."
  scope/default-root-path)

(defn scope-context
  "Builds the root-path context map a scoped event or subscription carries.

  Parameters:
  - `value` — optional; a root-path vector, a map already holding
    `:root-path`, or nil.

  Returns: `{:root-path [...]}`, retaining an optional `:thread-id` to bind
  a Conversation independently of host selection. The default path is empty."
  ([] (scope/context))
  ([value] (scope/context value)))

(defn scoped-state
  "Reads one surface's scoped state out of app-db.

  Parameters:
  - `db` — the whole app-db.
  - `value` — root-path vector or context map (see `scope-context`).

  Returns: the state at that path, `{}` when nothing is stored there yet, or the
  whole `db` when the path is empty (the unscoped surface)."
  [db value]
  (scope/state db value))

(defn assoc-scoped-state
  "Writes one surface's scoped state into app-db.

  Parameters:
  - `db` — the whole app-db.
  - `value` — root-path vector or context map.
  - `scoped-state` — the new state to store at that path.

  Returns: the new app-db. An empty path stores `scoped-state` as the whole
  db."
  [db value scoped-state]
  (scope/assoc-state db value scoped-state))

(defn update-scoped-state
  "Applies a function to one surface's scoped state.

  Parameters:
  - `db` — the whole app-db.
  - `value` — root-path vector or context map.
  - `f` — function of the current scoped state plus `args`.
  - `args` — variadic rest parameter mirroring the scoped update's own
    `& args`: forwarded unchanged to `f` after the current scoped state.

  Returns: the new app-db."
  [db value f & args]
  (apply scope/update-state db value f args))

(defn scoped-event
  "Builds a scoped event vector.

  Parameters:
  - `id` — event id to dispatch.
  - `root` — root-path vector or context map; the second element becomes the
    context map so the handler can re-address the same surface.
  - `args` — variadic rest parameter mirroring the event builder's own
    `& args`: payload arguments appended after the context, in this order.

  Returns: event vector `[id {:root-path [...]} & args]`."
  [id root & args]
  (apply scope/event id root args))

;; Conversation read model and renderer.
(defn conversation-render-model
  "Derives everything the conversation panel needs from one surface state.

  Parameters:
  - `state` — the surface's scoped state (or app-db for the unscoped surface).

  Returns: map with `:items`, `:active-thread-id`,
  `:submit-shortcut` (the account send gesture the inline annotation editor
  reads), `:copied-step-reference`, `:loading?`, `:error`,
  `:collapsed-tool-sections`, `:diff-enhancements`, `:diff-context`,
  `:truncate-supported?`, `:truncate-disabled?`, `:truncate-pending`,
  `:truncate-busy?` and `:last-intent`."
  [state]
  (conversation-model/build-render-model state))

(defn conversation-diff-context
  "Reads the local diff-context state of one surface.

  Parameters:
  - `state` — the surface's scoped state.

  Returns: map of request key to that diff's expanded-context state; `{}` when
  nothing is stored."
  [state]
  (conversation-model/diff-context state))

(defn conversation-diff-request-key
  "Builds the stable identity of one diff request.

  Parameters:
  - `thread-id` — thread the item belongs to.
  - `item` — conversation item; `:ui-diff` (`:old`/`:new`) and the tool argument
    path are read.

  Returns: `\"<thread-id>::<item-id>::<hash>\"`, where the hash covers the old
  and new text plus the file path; nil when the item has no id or no string diff
  pair."
  [thread-id item]
  (conversation-model/diff-request-key thread-id item))

(defn conversation-expand-diff-gap-requested
  "Expands one collapsible gap in a rendered diff.

  Parameters:
  - `state` — the surface's scoped state.
  - `request-key` — diff request key; blank is ignored.
  - `gap-id` — id of the gap to expand; blank is ignored.
  - `direction` — `:head`, `:tail`, or `:all`.

  Returns: the new state with that gap's head/tail page counter advanced, or the
  `:all?` flag set; `state` unchanged when the key, gap, or direction is
  unusable."
  [state request-key gap-id direction]
  (conversation-model/expand-diff-gap-requested state request-key gap-id direction))

(defn conversation-toggle-all-diff-context-requested
  "Toggles full context for one diff request.

  Parameters:
  - `state` — the surface's scoped state.
  - `request-key` — diff request key; blank leaves `state` unchanged.

  Returns: the new state with that request set to `{:all? true}`, or with the
  request removed when it was already fully expanded."
  [state request-key]
  (conversation-model/toggle-all-diff-context-requested state request-key))

(defn conversation-item-id
  "The stable id of one conversation item, or nil for an item that carries none.

  Parameters:
  - `item` — one conversation item.

  Returns: `:step-id`, `:tool-use-id`, `:codex-item-id`, or `:id`, in that
  order, as the item's own value (not stringified). This is the id an upsert
  merges on and the id painted as the row's `data-item-id`, so a host that points
  at *this item* reads it here instead of re-deriving the order. It is not where
  the row stands in its Thread — that address is `session.row`'s, and the row
  carries it as `data-row-id`."
  [item]
  (conversation-item-model/item-id item))

(defn reorder-conversation-items
  "Applies the display reordering rules to a conversation item list.

  Parameters:
  - `items` — conversation items in stored order.
  - `opts` — optional:
    - `:remove-empty-assistant-placeholders?` — defaults to true.
    - `:move-assistant-after-tool-segment?` — defaults to false.

  Returns: display rows in order, with visible thinking separated from replies."
  ([items] (conversation-shared/reorder-items-for-display items))
  ([items opts] (conversation-shared/reorder-items-for-display items opts)))

;; Thread selector.
(defn thread-selector-render-model
  "Derives everything the thread selector and title panels need.

  Parameters:
  - `state` — the surface's scoped state holding `:threads`, `:workdirs`,
    `:model-options`, the local filter paths and the tag catalog.

  Returns: map with the visible `:threads`, flat `:thread-rows`, grouped
  `:thread-groups`, `:workdirs`, `:model-options`, `:create-form`,
  `:delete-pending`, the three filters, `:tag-catalogue`, `:tag-colors`,
  `:tag-filter-tags`, `:tag-editor`, and the capability flags
  (`:generate-title-supported?`, `:archive-supported?`, `:tags-supported?`) plus
  their pending states and `:shown-count`/`:total-count`."
  [state]
  (thread-selector-model/render-model state))

(defn thread-select-intent
  "Builds the intent that activates one thread.

  Parameters:
  - `thread-id` — thread to activate; normalized to a string id.

  Returns: intent map `{:source :thread-selector :action ... :op \"threads/select\"
  :path-params {:id id}}`."
  [thread-id]
  (thread-selector-model/select-intent thread-id))

(defn thread-create-intent
  "Builds the intent that creates one thread.

  Parameters:
  - `input` — optional command input map (wire-style keys such as `model_id`
    and `workdir_id`); defaults to `{}`.

  Returns: intent map `{:source :thread-selector :action ... :op
  \"threads/new\" :input input}`."
  ([] (thread-selector-model/create-intent))
  ([input] (thread-selector-model/create-intent input)))

(defn thread-delete-intent
  "Builds the intent that deletes one thread.

  Parameters:
  - `thread-id` — thread to delete; normalized to a string id.

  Returns: intent map `{:source :thread-selector :action ... :op
  \"threads/delete\" :path-params {:id id}}`."
  [thread-id]
  (thread-selector-model/delete-intent thread-id))

(def thread-delete-action
  "Action string (`\"thread-selector/delete\"`) that identifies the delete
  command in the command-status tree and in recorded intents."
  thread-selector-model/delete-action)

(defn thread-archive-intent
  "Builds the intent that archives one thread, through the host's capability.

  Parameters:
  - `state` — the surface's scoped state (the host decides whether archiving is
    supported).
  - `thread-id` — thread to archive; normalized to a string id.

  Returns: the host's archive intent, or nil when the host does not support it."
  [state thread-id]
  (thread-selector-model/archive-intent state thread-id))

(defn thread-unarchive-intent
  "Builds the intent that restores one archived thread.

  Parameters:
  - `state` — the surface's scoped state.
  - `thread-id` — thread to restore; normalized to a string id.

  Returns: the host's restore intent, or nil when the host does not support it."
  [state thread-id]
  (thread-selector-model/unarchive-intent state thread-id))

(def thread-archive-action
  "Action string (`\"thread-selector/archive\"`) that identifies the
  archive/restore command in the command-status tree."
  thread-selector-model/archive-action)

(def thread-selector-workdir-filter-path
  "State path of the selector's workdir filter, relative to a surface's scoped
  state."
  thread-selector-model/workdir-filter-path)

(def thread-selector-branch-expanded-path
  "State path of the Thread branches a person folded, per folder group, relative
  to a surface's scoped state: `{group-key #{thread-id}}`. Absent means the
  default — the branches holding the open Thread."
  thread-selector-model/branch-expanded-path)

;; Presentation.
;; Host capabilities.
(def host-path
  "State path (below a surface's root path) where the host config lives:
  `[:rf2/host]`."
  host/host-path)

(def default-host
  "The Missionary host config: `:kind :missionary` and the capabilities a
  Missionary Server supports, so a host only declares what it changes."
  host/default-host)

(defn normalize-host-config
  "Normalizes one host config, filling in the defaults.

  Parameters:
  - `config` — host config map; `:capabilities` becomes a set (an explicitly
    empty or nil value means no capabilities) and `:image-upload :encoding`
    becomes a keyword.

  Returns: the config merged over `default-host`."
  [config]
  (host/normalize-host-config config))

(def account-preferences-path
  "State path of the account preferences the shared surface reads, relative to a
  surface's root path: `[:account-preferences]`."
  preferences/path)

(def default-account-preferences
  "Before the host loads preferences, Enter sends a message."
  preferences/defaults)

(defn account-preferences
  "Reads one surface's account preferences, filling in the shared defaults.

  Parameters:
  - `state` — the surface's scoped state (the whole app-db for an unscoped one).

  Returns: map of every preference in `default-account-preferences`, preferring
  the host's stored boolean."
  [state]
  (preferences/account-preferences state))

(defn enter-to-send?
  "Whether Enter alone sends a message instead of Ctrl/Cmd+Enter.

  Parameters:
  - `state` — the surface's scoped state.

  Returns: true when Enter sends (the default), false when the account chose the
  modifier gesture. `submit-shortcut` turns it into the token input's own
  `enter` / `mod+enter` shortcut, and `keydown-submits?` applies it to a plain
  textarea's keystroke."
  [state]
  (preferences/enter-to-send? state))

(def modifier-enter-shortcut
  "The gesture that submits on Ctrl/Cmd+Enter only.

   A surface that must not turn a bare Enter outside its text fields into a
   submit passes this instead of the account's `submit-shortcut`."
  preferences/modifier-enter-shortcut)

(defn submit-shortcut
  "Which keystroke submits text in one surface: `\"enter\"` or `\"mod+enter\"`.

  Parameters:
  - `state` — the surface's scoped state.

  Returns: the account's send gesture. The composer's token input takes it as
  `:submit-shortcut`; a surface with its own `keydown` handler passes it to
  `keydown-submits?`, so no host spells its own modifier rule."
  [state]
  (preferences/submit-shortcut state))

#?(:cljs
   (defn keydown-submits?
     "Whether one `keydown` submits the text field it happened in.

     Parameters:
     - `submit-shortcut` — `\"enter\"` or `\"mod+enter\"`, from `submit-shortcut`.
     - `dom-event` — the `keydown` event.
     - `facts` — optional caller-known facts, e.g. `{:blank? true}` for an empty
       field (which keeps Enter's native meaning).

     Returns: true when the caller should submit and prevent the default. An IME
     composition, Shift, and Alt never submit."
     ([submit-shortcut dom-event] (keydown-submits? submit-shortcut dom-event nil))
     ([submit-shortcut dom-event facts]
      (keystroke/submit? submit-shortcut dom-event facts))))

(defn host-config
  "Reads and normalizes one surface's host config.

  Parameters:
  - `db` — the whole app-db.
  - `root-path` — optional root-path vector of the scoped surface; defaults to
    the unscoped root.

  Returns: the normalized host config map (see `normalize-host-config`)."
  ([db] (host/host-config db))
  ([db root-path] (host/host-config db root-path)))

(defn ensure-host-config
  "Writes the normalized host config into app-db when the host has not set one.

  Parameters:
  - `db` — the whole app-db.
  - `root-path` — optional root-path vector of the scoped surface.

  Returns: the new app-db with `host-path` below `root-path` holding the
  normalized config."
  ([db] (host/ensure-host-config db))
  ([db root-path] (host/ensure-host-config db root-path)))

(defn host-kind
  "Reads the transport kind one surface is wired to.

  Parameters:
  - `db` — the whole app-db.
  - `root-path` — optional root-path vector of the scoped surface.

  Returns: the host `:kind`, defaulting to `:missionary`."
  ([db] (host/host-kind db))
  ([db root-path] (host/host-kind db root-path)))

(defn image-upload
  "Reads the image-upload configuration one surface supports.

  Parameters:
  - `db` — the whole app-db.
  - `root-path` — optional root-path vector of the scoped surface.

  Returns: the host's `:image-upload` map, or nil when the host does not support
  attachments."
  ([db] (host/image-upload db))
  ([db root-path] (host/image-upload db root-path)))

(defn capability?
  "Tests whether one surface's host declares an optional capability.

  Parameters:
  - `db` — the whole app-db.
  - `root-path` — optional root-path vector of the scoped surface; the
    three-argument arity omits it.
  - `capability` — capability keyword such as `:submit`, `:cancel`,
    `:rename-thread`, `:attachments`, `:knowledge-graph`,
    `:knowledge-extraction-settings`, `:generate-thread-title`, `:archive-thread`
    or `:thread-tags`.

  Returns: true when the host's capability set contains it."
  ([db capability] (host/capability? db capability))
  ([db root-path capability] (host/capability? db root-path capability)))

;; Session resource keys and requests.
(def session-index-key
  "Resource key of the thread index resource: `[:rf.scope/global
  :session/index {}]`."
  session-model/index-key)

(def runner-catalogue-key
  "Resource key of the Runner catalogue resource: `[:rf.scope/global
  :runner/catalogue {}]`."
  session-model/runners-key)

(def turn-events-key
  "Resource key of the live turn-events resource: `[:rf.scope/global
  :agent/turn-events {}]`."
  session-model/turn-events-key)

(defn session-key
  "Builds the resource key of one thread's session.

  Parameters:
  - `id` — thread id.
  - `user-id` — optional; the target account for an administrator surface. A
    blank value addresses no account and yields the ordinary key. The Server
    authorizes every subscribe, so the key alone never grants access.

  Returns: `[:rf.scope/global :agent/session {:session-id id}]`, plus
  `:user-id user-id` when an account is addressed."
  ([id] (session-model/session-key id))
  ([id user-id] (session-model/session-key id user-id)))

(def chat-key session-model/chat-key)
(def message-index-key session-model/message-index-key)
(def chat-window session-model/chat-window)

(defn session-data
  "Reads the loaded data of one resource.

  Parameters:
  - `db` — the whole app-db.
  - `key` — resource key such as `session-index-key`.

  Returns: that resource's `:data`, or nil when it is not loaded."
  [db key]
  (session-model/data db key))

(defn session-connection-status
  "Shell-level connection status derived from the session index resource.

  Parameters:
  - `db` — the whole app-db.

  Returns: `:open`, `:closed`, `:connecting`, or `:unknown` (see
  `session.model/connection-status`)."
  [db]
  (session-model/connection-status db))

(defn session-request
  "Builds the HTTP request for one session action.

  Parameters:
  - `id` — thread id.
  - `action` — optional action path segment (for example `\"fork\"`); nil
    addresses the session itself.
  - `body` — request body as data; the transport encodes it to wire keys.

  Returns: `{:url \"/api/sessions/<id>[/<action>]\" :method :post :body body}`,
  with the id percent-encoded but a literal `+` preserved."
  [id action body]
  (session-model/request id action body))

;; Turn trajectory items.
(def turn-trajectory-item-type
  "The conversation item `:type` of a collapsed turn trajectory
  (`:turn-trajectory`)."
  turn-trajectory/item-type)

(def turn-trajectory-capability
  "Host capability keyword that enables turn trajectories
  (`:turn-trajectories`)."
  turn-trajectory/capability)

(defn turn-trajectory-item?
  "Tests whether one conversation item is a turn trajectory.

  Parameters:
  - `item` — conversation item.

  Returns: true when the item's `:type` is `turn-trajectory-item-type`."
  [item]
  (turn-trajectory/item? item))

(defn turn-trajectory-key
  "Builds the identity of one turn's trajectory.

  Parameters:
  - `thread-id` — thread the turn belongs to.
  - `turn-id` — id of the turn.

  Returns: `[thread-id turn-id]`, the key of the host's expanded set."
  [thread-id turn-id]
  (turn-trajectory/turn-key thread-id turn-id))

(defn turn-trajectory-load-descriptor
  "Builds the query payload that loads one turn's intermediate items.

  Parameters:
  - `thread-id` — thread the turn belongs to.
  - `turn-id` — id of the turn.

  Returns: `{:op \"chat/turn-trajectory\" :input {:thread-id ... :turn-id ...}}`
  for the host's loading and cache identity."
  [thread-id turn-id]
  (turn-trajectory/load-descriptor thread-id turn-id))

(defn turn-trajectory-expanded?
  "Tests whether one turn's trajectory is expanded.

  Parameters:
  - `expanded-set` — host expanded set of `turn-trajectory-key` values; nil
    reads as empty.
  - `thread-id` — thread the turn belongs to.
  - `turn-id` — id of the turn.

  Returns: true when the turn's key is in the set."
  [expanded-set thread-id turn-id]
  (turn-trajectory/expanded? expanded-set thread-id turn-id))

(defn toggle-turn-trajectory
  "Toggles one turn's trajectory in the host expanded set.

  Parameters:
  - `expanded-set` — host expanded set; nil reads as empty.
  - `thread-id` — thread the turn belongs to.
  - `turn-id` — id of the turn.

  Returns: the new set with the turn's key added or removed. Pure: the host owns
  where the set lives and dispatches its own toggle event."
  [expanded-set thread-id turn-id]
  (turn-trajectory/toggle expanded-set thread-id turn-id))

(defn turn-trajectory-render-model
  "Builds the view model of one turn-trajectory item.

  Parameters:
  - `expanded?` — the host's expanded state for this turn.
  - `resource-state` — the host loading layer's `{:status :data :error}` map for
    this turn's trajectory load; `:status` is `:idle`, `:loading`, `:success`,
    `:error`, or `:unsupported`.
  - `thread-id` — thread the turn belongs to.
  - `turn-id` — id of the turn.
  - `item-count` — how many intermediate rounds the summary reports.

  Returns: `{:thread-id :turn-id :item-count :expanded? :status :error :items}`.
  `:items` are exposed only when the loaded response names this thread and turn,
  so a stale response for another turn cannot leak in."
  [expanded? resource-state thread-id turn-id item-count]
  (turn-trajectory/render-model expanded? resource-state thread-id turn-id item-count))

;; Command status.
(def status-root-path
  "State path of the command-status tree, relative to a surface's scoped state:
  `[:ui :command-status]`."
  command-model/status-root-path)

(defn op-string
  "Normalizes one command op to its string form.

  Parameters:
  - `op` — op as a keyword, string, nil, or anything else.

  Returns: the name for a keyword, the string itself, nil for nil, and the
  printed value otherwise."
  [op]
  (command-model/op-string op))

(defn status-key
  "Derives the command-status key of one intent.

  Parameters:
  - `intent` — intent map:
    - `:action` — preferred key when present.
    - `:source` and `:op` — combined as `\"<source>/<op>\"` otherwise.
    - `:op` — used alone when no `:source` is recorded.

  Returns: the status key string, or `\"unknown\"` when the intent names no op."
  [intent]
  (command-model/status-key intent))

(defn status-path
  "Builds the state path of one intent's command status.

  Parameters:
  - `intent` — intent map (see `status-key`).
  - `root-path` — optional root-path vector of the scoped surface; the
    one-argument arity addresses the unscoped root.

  Returns a path under `:ui :command-status`; Thread intents use
  `[thread-id status-key]` as the final key instead of `status-key`."
  ([intent] (command-model/status-path intent))
  ([root-path intent] (command-model/status-path root-path intent)))

(defn valid-intent?
  "Tests whether an intent carries a dispatchable op.

  Parameters:
  - `intent` — intent map.

  Returns: true when `:op` is a non-blank keyword, string, or other printable
  value."
  [intent]
  (command-model/valid-intent? intent))

(defn base-status
  "Builds the loader-independent status entry of one intent.

  Parameters:
  - `state` — `:pending`, `:success`, or `:error`.
  - `intent` — intent map; `:source` and `:action` are copied when present.
  - `updated-at-ms` — epoch milliseconds of this transition, used to pick the
    latest error.

  Returns: `{:state :status-key :op :updated-at-ms ...}` status map."
  [state intent updated-at-ms]
  (command-model/base-status state intent updated-at-ms))

(defn command-error
  "Projects one failure onto the fields a status entry keeps.

  Parameters:
  - `error` — error map with any of `:message`, `:http-status`,
    `:response-body`, `:response-text`.

  Returns: the same keys, dropping everything else."
  [error]
  (command-model/command-error error))

(defn mark-pending
  "Records that one intent is in flight.

  Parameters:
  - `db` — the whole app-db.
  - `root-path` — optional root-path vector; the three-argument arity addresses
    the unscoped root.
  - `intent` — intent map.
  - `updated-at-ms` — epoch milliseconds of this transition.

  Returns: the new app-db with a `:pending` status at the intent's
  `status-path`."
  ([db intent updated-at-ms] (command-model/mark-pending db intent updated-at-ms))
  ([db root-path intent updated-at-ms]
   (command-model/mark-pending db root-path intent updated-at-ms)))

(defn mark-succeeded
  "Records that one intent finished successfully.

  Parameters:
  - `db` — the whole app-db.
  - `root-path` — optional root-path vector; the three-argument arity addresses
    the unscoped root.
  - `intent` — intent map.
  - `updated-at-ms` — epoch milliseconds of this transition.

  Returns: the new app-db with a `:success` status at the intent's
  `status-path`."
  ([db intent updated-at-ms] (command-model/mark-succeeded db intent updated-at-ms))
  ([db root-path intent updated-at-ms]
   (command-model/mark-succeeded db root-path intent updated-at-ms)))

(defn mark-failed
  "Records that one intent failed, keeping the transport error detail.

  Parameters:
  - `db` — the whole app-db.
  - `root-path` — optional root-path vector; the four-argument arity addresses
    the unscoped root.
  - `intent` — intent map.
  - `error` — error map, projected by `command-error`.
  - `updated-at-ms` — epoch milliseconds of this transition.

  Returns: the new app-db with an `:error` status, including the projected
  `:error`, at the intent's `status-path`."
  ([db intent error updated-at-ms]
   (command-model/mark-failed db intent error updated-at-ms))
  ([db root-path intent error updated-at-ms]
   (command-model/mark-failed db root-path intent error updated-at-ms)))

(defn latest-error-status
  "Finds the newest visible failure from the active Thread or global commands.

  Parameters:
  - `db` — the whole app-db.
  - `root-path` — optional root-path vector; the one-argument arity addresses the
    unscoped root.

  The latest status in each scope is evaluated independently. Returns nil
  when neither scope's latest status is an error."
  ([db] (command-model/latest-error-status db))
  ([db root-path] (command-model/latest-error-status db root-path)))

#?(:cljs
   (do
     (def execute-id
       "Event id that runs one command intent.
       (`:com.zihao.agent-rf2-chat-surface.command/execute`)."
       command/execute-id)

     (def succeeded-id
       "Event id dispatched when a command finished successfully
       (`:com.zihao.agent-rf2-chat-surface.command/succeeded`)."
       command/succeeded-id)

     (def failed-id
       "Event id dispatched when a command failed
       (`:com.zihao.agent-rf2-chat-surface.command/failed`)."
       command/failed-id)

     (def execute-command-fx-id
       "Effect id the execute event registers
       (`:com.zihao.agent-rf2-chat-surface.command/execute-command`)."
       command/execute-command-fx-id)

     (def current-time-ms-cofx-id
       "Coeffect id that supplies the current epoch milliseconds
       (`:com.zihao.agent-rf2-chat-surface.command/current-time-ms`)."
       command/current-time-ms-cofx-id)

     (doseq [resource-id [:session/index :runner/catalogue :agent/user-message-index :agent/chat :agent/session]]
       (defmethod flow/ingest resource-id [key old value]
         (session-model/ingest key old value)))

     (def session-window-id flow/set-window-id)

     (defn markdown-tree
       "Projects Markdown source into the shared hiccup render tree.

       Authored `$…$`, `$$…$$`, `\\(…\\)` and `\\[…\\]` arrive as `data-math`
       islands, so a host that hands Markdown text to the projection gets
       formulas without building the tree itself.

       Parameters:
       - `source` — Markdown source text; nil reads as empty.

       Returns: `[:div ...]` hiccup tree of the parsed document."
       [source]
       (markdown-rendering/parse source))

     (defn project-markdown
       "Attaches the Markdown projection to one conversation item.

       Parameters:
       - `item` — conversation item.

       Returns: the item with `:content-hiccup` when it is a `:user`/`:assistant`
       message whose `:content` is a Markdown string; any other item unchanged, so
       tool payloads keep their own renderers."
       [item]
       (markdown/project item))

     (defn read-json
       "Parses one JSON response body into the keyword data this surface reads.

       Parameters:
       - `body` — JSON text.

       Returns: decoded data with wire keys mapped back to the surface's keyword
       spelling."
       [body]
       (wire/read-json body))

     (defn post-json!
       "POSTs one JSON payload and resolves with the parsed response body.

       Parameters:
       - `url` — request URL.
       - `payload` — response body as data; encoded to wire keys before it
         leaves the client.

       Returns: a promise resolving with the parsed body.

       Rejects with the transport error object when the response is not ok."
       [url payload]
       (http/post-json! url payload))

     (defn get-json!
       "GETs one URL and resolves with the parsed JSON body.

       Parameters:
       - `url` — request URL.

       Returns: a promise resolving with the parsed body.

       Rejects with the transport error object when the response is not ok."
       [url]
       (http/get-json! url))

     (defn request!
       "Sends one product request; no retries, no client-generated mutation ids.

       Parameters:
       - `opts` — request map:
         - `:url` — request URL.
         - `:method` — optional keyword or string; defaults to `:post`.
         - `:body` — optional data body, encoded to wire keys (`:kebab-case`
           keywords become `snake_case`).
         - `:form` — optional `FormData`, sent instead of `:body` so the browser
           owns the multipart content type.

       Returns: a promise resolving with the parsed body.

       Rejects with the transport error object (`http-status`, `response-text`,
       `response-body`) when the response is not ok."
       [opts]
       (http/request! opts))

     (defn error->data
       "Projects a transport error into the failure shape handlers store.

       Parameters:
       - `err` — the rejected transport error object.

       Returns: `{:message ...}` plus `:http-status`, `:response-body`, and
       `:response-text` when the transport carried them."
       [err]
       (http/error->data err))

     (def app-db-id
       "Subscription id of the whole app-db
       (`:com.zihao.agent-rf2-chat-surface.sub/app-db`)."
       sub/app-db-id)

     (def shell-id
       "Subscription id of the derived shell state
       (`:com.zihao.agent-rf2-chat-surface.sub/shell`)."
       sub/shell-id)

     (defn install-agent-drawer-shortcut!
       "Installs the keyboard shortcut that opens the agent drawer, once per page.

       Parameters:
       - `opts` — map:
         - `:frame-api` — captured frame API; its `:dispatch` is required.
         - `:root-path` — root path of the surface the shortcut addresses.

       Returns: nil.

       Throws a JS `Error` when `:dispatch` is missing."
       [opts]
       (agent-drawer-event/install-shortcut! opts))

     (def thread-archive-id
       "Event id of the selector's archive command
       (`:com.zihao.agent-rf2-chat-surface.ui.thread-selector.event/archive`)."
       thread-selector-event/archive-id)

     (def thread-delete-id
       "Event id of the selector's delete command
       (`:com.zihao.agent-rf2-chat-surface.ui.thread-selector.event/delete`)."
       thread-selector-event/delete-id)

     (def thread-select-id
       "Event id of the selector's select command
       (`:com.zihao.agent-rf2-chat-surface.ui.thread-selector.event/select`)."
       thread-selector-event/select-id)))
