# Shared Agent chat surface

## Wire contract

Product requests go through `interface/request!`, `post-json!`, `get-json!`
and `interface/error->data`; JSON payloads decode through
`interface/read-json`. Parsed data speaks kebab-case keywords, request call
sites pass kebab-case keywords, and the transport encodes them to snake_case
wire keys. See
[docs/decisions/my-agent-web-wire-contract.md](../../docs/decisions/my-agent-web-wire-contract.md).

The surface registers its session folds with [re-frame-runtime](../re-frame-runtime/README.md).
[flow-transport](../flow-transport/README.md) owns the browser and server EDN transport.

## Conversation events

`interface/apply-business-event` owns common live conversation state updates.
Hosts may run additional state updates/effects afterwards (for example,
invalidate host-owned trajectory query caches after `conversation-replaced`).
Hosts should not maintain a second implementation of streaming or upsert.

- `conversation-items-upsert` identifies an item by stable ID within the target
  Thread (`step-id`, `tool-use-id`, `codex-item-id`, or `id`). It shallow-merges
  fields at the existing position, or appends a new item. Missing fields retain
  their values; explicit `nil`/JSON `null` clears a field. Nested values replace
  whole values. Invalid/missing IDs are ignored.
- `conversation-replaced` is an authoritative whole-list replacement. It needs
  an explicit Thread ID. It is not a merge with transient streamed items.
- Tool lifecycle status is supplied by the backend: `pending` when declared,
  `running` when actual execution starts, and `completed`/`failed` on completion.
  Generating a tool call is not execution; child linkage is not a status signal.

## Subthread tool rows

A producer sets `:tool-kind "subthread"` from declaration, before a child exists.
The My Agent renderer keeps the same one-line layout throughout startup and
completion. `:sub-thread-id` is set only once a real child exists. Rows without
an ID are disabled; linked rows invoke the host's `:on-inspect-subthread` callback
with `:thread-id`, `:tool`, and `:owner-tool-use-id`. Existing producers that only
supply `:sub-thread-id` are also rendered as subthread rows.

`:latest-activity-preview` carries the latest child activity. The My Agent CSS
ellipsizes it without truncating the underlying text. Hosts own the inspection
surface (for example a Popup); opening it need not navigate the main Thread.

## Standalone tool rows

Most tool calls fold into a consecutive-tool group. A row that stands outside one
is declared per tool in the render registry (`:standalone?` in
`ui.tool-result.model`) and read through `shared/standalone-tool-item?`, never
listed in the grouping code. Shipped members are the artifacts (`view_media`,
`render_media`, generated images) and the Thread calls (`spawn_thread`,
`send_message`); a call that names another Thread carries it as `:thread` (spawn)
or `:to` (send), which `:thread-ref` resolves into the same reference chip a
message sender paints.

That chip carries the named Thread's own indicator — the same element and the same
rules the Thread list paints (`thread-attention.view/indicator` in each UI brick) — so a chip
reports whether what it names is working or has settled unread without opening
the list. The state comes from `:thread-peeks`, one snapshot per handle, and
`conversation.model/thread-peeks` builds it from `session/presentation-state`:
`:running-thread-ids`, the runner catalogue and the workdir rows are derived
there, so a snapshot built from the raw store would call a working Thread idle.

A row whose tool also declares an `:event` kind speaks in the event voice instead
of `Tool <name> <args>`: a glyph, a host-translated verb (`:tool-event-*` copy
keys), and the reference the event is about — the Thread as a chip, or the
artifact's path. The row never inlines the payload (what a message said, what a
Thread was told to do): it reads in Details, where the tool's `:arg-blocks` set it
as prose. Each UI brick owns its row markup and styling.

A host that re-derives the conversation outline must project
`shared/outline-fields`: it is the same input set the grouping rule reads, so a
field missing there is a row that groups one way in the outline and another in
the leaf that paints it.

## Session resources

`session.model` projects a Missionary session resource (`:turns` → `:rounds`)
into conversation items; it does not keep a second copy of the conversation.
Round fields have one owner each:

- `:text` and `:thinking` live on the round. A running round appends streaming
  deltas onto them; a completed round keeps them while `:result` is merged in,
  and a loaded session puts the same two fields there from the committed result.
- `:result` is the committed model result (`:content`, `:text`, `:tool-calls`,
  `:usage`). It never carries `:thinking`, so items must read reasoning from the
  round, not through `:result`.
- `:tools` holds per-call status and output, keyed by tool-call id.

## Two ids per row, and who owns which

A conversation row answers to two different facts, painted as two attributes:

- `data-item-id` — the item's **identity** (`conversation-item/item-id`:
  `step-id`, `tool-use-id`, `codex-item-id`, `id`). It is what an upsert merges
  on, and what a host points at to mean *this item* — read it through
  `interface/conversation-item-id` instead of re-deriving the order.
- `data-row-id` — the row's **address** in its Thread
  (`<thread>/<turn>/user/<n>`, `<thread>/<turn>/<round>/assistant`,
  `<assistant row>/tool/<call>`), which is what a Thread reference lands on.
  `session.row` is its only writer: the projection paints rows through those
  constructors and a reference resolves a sender's `:source` `:origin` through
  them, long after the projection built its own. Treat a row address as opaque
  elsewhere: matching is comparing two of them, never composing one by hand.

A tool row reads differently in each — identity is the bare tool call, address is
the path to it — which is exactly why the two are separate attributes. Composing
the address a second time is how a landing silently finds nothing.

`data-step-id` stays for the Server's own step id, and is the fallback a landing
matches when a reference was written against it instead of an address.

## Conversation images

The My Agent UI consumes `:images` entries with `:asset-id` and `:alt` (and optional
`:media-type`). JSON transport converts wire `asset_id` to `:asset-id`; Clojure
live/history projections convert provider/storage image sources to this same
shape. The renderer does not accept raw provider/wire field names. Both user
images and tool-result images link to `/api/assets/{id}/raw`. Entries without an
asset ID show a filename placeholder.
