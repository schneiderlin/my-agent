(ns com.zihao.my-agent-missionary.graph-extract.read-source
  "The entry cell: what one learn-teach Thread actually taught.

   Extraction reads what a learner was *told*, not everything a Thread holds. A
   Thread also carries tool calls, reasoning, refusals and images; none of it is
   prose somebody could learn from, and the graph is a record of propositions
   read out of prose.

   The cell owns one decision — which of a Thread's messages become coverage
   slots — and it owns it by *not* deciding: the transcript's own row projection
   already decided which assistant messages are learner-facing, and
   `agent-graph`'s `message-slot` already drops a message with no prose. So the
   cell keeps the assistant rows and hands each one's content to the brick. Two
   projections of \"what the learner read\" is how coverage and the extractor input
   drift apart, and the [knowledge graph decision](../../../../docs/decisions/my-agent-knowledge-graph.md)
   requires them to share one.

   IO is injected: `:sources` is `(fn [user-id source-id] -> {:title :items})`,
   where `:items` is the Thread's transcript rows in turn order — the same values
   `com.zihao.agent-session-state.interface.chat/turn-items` produces for the
   browser, concatenated over the turns sorted by turn id and read together with
   the Thread's title so one read answers both. The host composes that read; the
   cell never sees a Session store. A Thread that does not exist answers nil,
   which is the same answer as a Thread that taught nothing: there is nothing
   here to extract.

   Only a *finished* assistant row becomes a slot. A row still streaming
   (`:receiving-assistant-output?`) is half a sentence, and the graph is
   append-only, so extracting it would make the rest of the sentence a second
   permanent node that reads like a contradiction; a row carrying an `:error` is
   an answer the learner was told failed. Skipping both costs nothing, because a
   retry re-reads the transcript. `assistant-visible?` is deliberately *not* the
   filter: it also admits thinking-only and media-only rows, which carry no
   prose, and this cell already drops those by asking for prose.

   Residual risk, recorded rather than coded around: a *cancelled* round can keep
   a partial `:text` with neither `:error` nor `:receiving-assistant-output?`, so
   such a row would be extracted. If that ever produces junk nodes the fix is an
   accepted-round fact on the shared chat projection
   (`agent-session-state.interface.chat`), not a visibility policy grown here —
   that projection is shared with the browser.

   Slot order is the order the rows arrive in, oldest first, because that is the
   order a learner read them and the order batches are taken in. Every slot
   carries the fingerprint coverage is keyed by — and that fingerprint embeds the
   row id — so this cell is also what makes an interrupted source resumable at
   the next uncovered message. It is why the id is used verbatim and never
   derived: the same Thread must read to the same fingerprints. A forked Thread
   has its own turn and round ids, so it is a new source that inherits no
   coverage, which is the intended answer."
  (:require [clojure.string :as str]
            [com.zihao.agent-graph.interface :as graph]
            [com.zihao.my-agent-missionary.graph-extract.contract :as contract]
            [missionary.core :as m]))

(defn- content-blocks
  "A transcript row's content as the content blocks the brick reads.

   A row carries its answer as one text — `chat/turn-items` takes the round's
   `:text` — so that text is one block. The wrapping is a shape conversion, not
   a second projection: `agent-graph`'s `prose` walks the *content collection*,
   so a bare string would be read character by character and yield no prose at
   all. Nothing is stripped or trimmed here; the brick's projector stays the only
   one that decides what prose is. A row that already carries blocks is passed
   through, and a row with no content carries no prose."
  [content]
  (cond
    (string? content) [content]
    (sequential? content) content
    :else nil))

(defn- finished?
  "An assistant row the learner actually read to the end: not mid-stream and not
   an error the learner was shown."
  [item]
  (not (or (:receiving-assistant-output? item) (:error item))))

(defn- assistant-slot
  "One finished assistant row's coverage slot, or nil when it is not prose.

   `message-slot` answers nil for a message whose only content is blank, media
   or an error, so no visibility rule is repeated here."
  [item]
  (when (and (= :assistant (:type item)) (string? (:id item)) (finished? item))
    (graph/message-slot (:id item) (content-blocks (:content item)))))

(defn slots
  "The coverage slots of one Thread's transcript rows, in row order."
  [items]
  (into [] (keep assistant-slot) items))

(defn read-source
  "Read one Thread and answer its slots, or the refusal that there are none."
  [{:keys [sources]} {:keys [user-id source]}]
  (let [{:keys [title items]} (sources user-id (:id source))
        slots (slots items)]
    (if (seq slots)
      ;; The title travels into `source` so a renamed or archived Thread still
      ;; renders under the name it had when it was extracted.
      {:source (assoc source :label (or (some-> title str/trim not-empty)
                                        (:label source)))
       :slots slots}
      (contract/refusal :nothing_to_extract
                        "This Thread taught nothing a learner could read."))))

(def cell
  {:id :graph/read-source
   :execution :missionary/task
   :doc "按时间读取已完成的教学回答，忽略工具调用和推理过程。"
   :requires [:sources]
   :impl (fn [resources data]
           (m/sp (read-source resources data)))
   :schema {:input [:map
                    ;; The entry cell is where the workflow input enters the
                    ;; data plane: a key no cell accepts here is not available
                    ;; downstream, so the run id is admitted even though this
                    ;; cell does not read it.
                    [:run-id :string]
                    [:user-id :string]
                    [:source graph/source-schema]]
            :output [:or
                     [:map
                      [:source graph/source-schema]
                      [:slots [:vector contract/slot-schema]]]
                     [:map [:refusal graph/refusal-schema]]]}})
