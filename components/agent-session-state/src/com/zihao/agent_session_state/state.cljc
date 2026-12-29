(ns com.zihao.agent-session-state.state
  "Session state is one sparse map folded from deltas.

   The server and browser share this fold, so every rule below is part of the
   wire contract:

   - `:text` and `:thinking` are append-only. A delta carries one chunk, never
     a replacement, so a delta applied twice appends its chunk twice.
   - `:tool-calls`, `:tools`, `:rounds` and `:turns` merge by map key; a later
     value only replaces the fields it actually carries.
   - Every other field is replaced by the newest delta.
   - Folding a terminal session status (`:failed` or `:cancelled`) also closes
     any in-flight descendant, so a reader never keeps a running round under a
     dead session.

   Each durable event publishes exactly one delta (`com.zihao.agent-session.loop/event->delta`).

   A completed round is therefore described twice: by accumulated deltas while
   it runs, and by `round-attrs-from-result` when it is loaded from storage.
   Both must agree on `:text`, `:tool-calls` and `:tools`. `:thinking` is only
   reconstructible from the final content, so a reloaded round may show more
   reasoning than the streamed deltas accumulated."
  (:require [com.zihao.agent-session-state.model-request :as model]
            [com.zihao.agent-session-state.tool-result :as tool-result]))

(def cancellation-explanations
  {:dispatched "Turn cancelled; no execution result obtained. The tool may still be running."
   :unknown "Turn failed; execution outcome unknown. Verify side effects before retrying."
   :skipped "Turn failed before this tool was dispatched."
   :not-dispatched "Turn cancelled; this tool was not executed."})

;; ---------------------------------------------------------------------------
;; Round shape. Runtime deltas and load-time reconstruction share these so a
;; round node means the same thing whether it was streamed or reloaded.

(defn round-shell
  "Fields a freshly started round carries before any result exists."
  []
  {:status :running :text "" :thinking "" :tool-calls {} :tools {}})

(defn round-attrs-from-result
  "Round fields implied by one committed model result."
  [result]
  {:text (or (:text result) "")
   :thinking (apply str (keep #(get % "summary") (:content result)))
   :tool-calls (into {} (map (juxt :id identity)) (:tool-calls result))})

(defn round-tools
  "Tool nodes implied by a committed result and its durable outputs.

   A tool without an output is cancelled when the cancellation record names it,
   otherwise it inherits the turn's terminal status; a round that is still
   running simply has no node for it yet."
  [result outputs unresolved turn-status]
  (into {}
    (keep (fn [{:keys [id] :as call}]
            (cond
              (contains? outputs id) [id {:status :completed :call call :output (get outputs id)}]
              (contains? unresolved id) [id {:status (if (= :failed turn-status) :failed :cancelled) :call call}]
              (contains? #{:failed :cancelled} turn-status) [id {:status turn-status :call call}])))
    (:tool-calls result)))

;; ---------------------------------------------------------------------------
;; Delta folding.

(defn append-round
  "Append a committed model result and paired real or cancelled tool outputs.

   Use the same tool projection for live execution and replay."
  [journal result outputs unresolved]
  (into (conj journal {:role :assistant :content (:content result) :client-id (:model result)})
    (keep (fn [{:keys [id] :as call}]
            (when (or (contains? outputs id) (contains? unresolved id))
              (tool-result/model-message call
                (get outputs id (get cancellation-explanations (get unresolved id)))))))
    (:tool-calls result)))

(defn- combine-round [a b]
  (let [a (if (:reset? b) nil a)]
    (cond-> (model/combine a b)
    (or (contains? a :tools) (contains? b :tools))
      (assoc :tools (merge-with merge (:tools a) (:tools b))))))

(defn- combine-turn [a b]
  (cond-> (merge a b)
    (or (contains? a :rounds) (contains? b :rounds))
    (assoc :rounds (merge-with combine-round (:rounds a) (:rounds b)))
    (contains? b :external-usage)
    (assoc :external-usage (merge (:external-usage a) (:external-usage b)))
    (contains? b :external-items)
    (assoc :external-items
           (into {} (remove (comp nil? val)) (merge (:external-items a) (:external-items b))))))

(defn- end-running [status node]
  (cond-> node
    (contains? #{:running :paused} (:status node)) (assoc :status status)
    (:turns node) (update :turns #(update-vals % (partial end-running status)))
    (:rounds node) (update :rounds #(update-vals % (partial end-running status)))
    (:tools node) (update :tools #(update-vals % (partial end-running status)))))

(defn combine
  "Fold one delta into the session map. See the namespace docstring for the
   three folding rules; `end-running` is the terminal-status cascade."
  [a b]
  (let [state (cond-> (merge a b)
                (or (contains? a :turns) (contains? b :turns))
                (assoc :turns (merge-with combine-turn (:turns a) (:turns b))))]
    ;; A terminal delta also closes any in-flight descendants at the reader.
    (if (contains? #{:failed :cancelled} (:status state))
      (end-running (:status state) state)
      state)))

(defn last-usage
  "Latest observed model usage in a reconstructed session, or nil.

   Live loops publish :last-usage directly when a usage event or completed
   round arrives. This is the one-time bootstrap for sessions persisted before
   that field existed."
  [session]
  (some (fn [[_ turn]]
          (some (fn [[_ round]]
                  (or (get-in round [:result :usage]) (:usage round)))
                (reverse (sort-by key (:rounds turn)))))
        (reverse (sort-by key (:turns session)))))

(defn ingest [state value]
  (case (:kind value)
    :snapshot (dissoc value :kind)
    :delta (combine state (dissoc value :kind))))
