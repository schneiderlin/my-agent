(ns com.zihao.agent-session-state.thread-reference
  "One reference to another Thread, and every way it is said.

   Several readers have to name the same Thread: the model that reads a
   `[from ...]` envelope or a tool receipt, the browser that paints a chip, a
   Thread list row, and a history read's `:from`. Written apart, they drifted —
   one chip showed a handle where another showed a handle and a title, and the
   rule for falling back to an id was copied into three places.

   A reference is one map, `{:thread <handle> :title <title> :thread-id <id>}`:

   - `:thread` is the address: the only thing a caller may pass back, under the
     same key a Thread list row and a tool receipt already use for it.
   - `:title` is the human name, optional — a Thread nobody named has none.
   - `:thread-id` is internal. A reference built from provenance still needs it to
     be addressable when its Thread has no handle (one created before handles
     existed), and `display` drops it: an id offered to a reader is an id some
     reader will pass where a handle is required
     (`docs/decisions/thread-discovery.md`).

   Nothing here does IO and nothing here paints: the browser's chip component
   takes the pair `chip` returns. Which title wins is decided once, in `chip` —
   the live card when the reader holds one, else the snapshot the reference
   carries. See `docs/decisions/thread-messaging.md` (*One Reference, Three
   Readers*)."
  (:require [clojure.string :as str]))

(defn- text
  "A non-blank string, or nil. Names arrive from stored blobs, from model calls
   and from tool payloads, so a blank one is nothing rather than a name."
  [value]
  (let [value (some-> value str str/trim)]
    (when-not (str/blank? value) value)))

(defn of
  "The reference one Thread's naming fields make.

   This is the only constructor that reads `:id`/`:handle`/`:title`, so a list
   row, a peek card, a tool receipt and a stamped `:source` cannot disagree about
   which field is the handle. The input is that shape however the caller came by
   it: a summary row from `store/summaries`, or the pieces a Server tool already
   holds for a Thread it just created or resolved.

   Parameters:
   - `fields` — `{:id <id> :handle <handle> :title <title>}`, each optional

   Returns: `{:thread :title :thread-id}`, or nil when nothing names a Thread."
  [fields]
  (when (map? fields)
    (let [ref {:thread (text (:handle fields))
               :title (text (:title fields))
               :thread-id (text (:id fields))}]
      (when (some some? (vals ref)) ref))))

(defn from-source
  "The reference a stored message's `:source` names.

   Parameters:
   - `source` — `:source` as the send edge stamped it (`:kind :agent` with the
     sender's `:thread-id`/`:handle`), or `:kind :human`

   Returns: the reference, or nil for the account's own input — a message from
   the user has no sender to name."
  [source]
  (when (= :agent (:kind source))
    (of {:id (:thread-id source)
         :handle (:handle source)
         :title (:title source)})))

(defn source
  "The provenance a send edge stamps for one reference.

   The edge calls this, never a caller or a tool: if a tool could choose its own
   `:source`, any Thread could speak as another.

   Parameters:
   - `ref` — the sending Thread's own reference
   - `origin` — where in that Thread the message was written
     (`{:turn :round :tool-call-id}`), or nil when the caller knows no position

   Returns: `{:kind :agent :thread-id …}`, with `:handle` when the sender has one
   and `:origin` when one was given."
  ([ref] (source ref nil))
  ([ref origin]
   (cond-> {:kind :agent
            :thread-id (:thread-id ref)}
     (:thread ref) (assoc :handle (:thread ref))
     (some? origin) (assoc :origin origin))))

(defn label
  "The name a reader may pass back for this Thread: its handle, or its id when the
   Thread was created before handles existed.

   One rule, three readers: the model's `[from ...]` envelope, a history read's
   `:from`, and the browser's sender chip.

   Parameters:
   - `ref` — a reference, or nil

   Returns: a string, or nil when the reference names no Thread at all."
  [ref]
  (or (:thread ref) (:thread-id ref)))

(defn display
  "The pair a reader draws, holding back nothing a reader could pass where a
   handle is required.

   Parameters:
   - `ref` — a reference, or nil

   Returns: `{:thread handle :title title}`, or nil for a nil reference. Either
   value may be nil: a Thread without a handle keeps its title, so a list row
   still says what it was called."
  [ref]
  (when ref (select-keys ref [:thread :title])))

(defn chip
  "The pair a chip draws: a Thread a press can open, named by its live title when
   the reader holds one.

   Parameters:
   - `ref` — a reference
   - `live` — the Thread as this reader currently sees it (`{:title …}`, the shape
     `thread-selector/peek-snapshot` returns), or nil when it does not hold the
     Thread

   Returns: `{:thread handle :title title}`, or nil when the reference has no
   handle — navigation that would go nowhere is worse than no chip. A title equal
   to its handle is suppressed by the painter, not here."
  [ref live]
  (when-let [handle (:thread ref)]
    {:thread handle :title (or (:title live) (:title ref))}))
