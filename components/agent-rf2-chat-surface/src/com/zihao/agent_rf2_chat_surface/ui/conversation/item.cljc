(ns com.zihao.agent-rf2-chat-surface.ui.conversation.item
  "Identity of one conversation item.

   This is the item's stable id — `step-id`, `tool-use-id`, `codex-item-id`, or
   `id`, in that order (see the component README on `conversation-items-upsert`).
   It is what an upsert merges on, what a row is painted under as `data-item-id`,
   and what a host points at when it wants *this item* (`interface/conversation-item-id`).

   It is not the row's address. A row can stand somewhere in a Thread —
   `<thread>/<turn>/<round>/assistant/tool/<call>` — and that grammar has its own
   owner, `session.row`, with its own attribute (`data-row-id`). One item, two
   facts: identify it with this id, land a reader on it with the row address.")

(defn item-id
  [item]
  (or (:step-id item)
      (:tool-use-id item)
      (:codex-item-id item)
      (:id item)))

(defn item-key
  [item]
  (or (item-id item)
      (str (:type item) "-" (:timestamp item) "-" (subs (str (hash item)) 0 6))))

(defn row-id
  "The address this item's row stands at, or nil for an item that is not part of
   a Thread's projection (a host's own row).

   Projected items carry it as `:id`; `session.row` composes it. Kept here so the
   render reads one item map for both facts instead of reaching into `:id`
   itself."
  [item]
  (:id item))
