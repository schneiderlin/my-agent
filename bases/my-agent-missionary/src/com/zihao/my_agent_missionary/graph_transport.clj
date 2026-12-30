(ns com.zihao.my-agent-missionary.graph-transport
  "The production seams one extraction run touches, built from what the Server
   already owns.

   Each seam is one function because each is one question:

   - `:sources` — a Thread's transcript rows and title, read the way the browser
     reads them (`chat/turn-items` over the durable Turns, oldest first). The
     ownership check happens once, before any history is read.
   - `:graph-tools` — the Auditor's read-only view of the account graph: search the
     folded propositions by text, read one by id. Nothing here writes, and the two
     functions are the whole of what a model may see.
   - `:extractor` / `:auditor` — one model turn each, on the account's own model
     slot, directly for ChatGPT plans or under the relay program identities
     (`:GraphExtractor`, `:GraphAuditor`) so a trace or a token budget can tell a
     graph run from a Thread turn. A slot is resolved to a frozen selection once
     per run and its credential is read at call time, which is why a transport is
     built per run rather than per process.

   The cell-facing shapes are the ones the cells document: a request of
   `{:system :messages :tools}` and an answer of `{:text :model :steps
   :tool-calls}`. The one place the cell's messages and the relay's journal differ
   is a tool round trip — a cell says `{:role :assistant :tool-calls [{:id :name
   :args}]}` while the journal renders an assistant from content blocks — so
   `journal-messages` converts, and nothing else in the pipeline knows."
  (:require [clojure.string :as str]
            [com.zihao.agent-graph.interface :as graph]
            [com.zihao.agent-model.interface :as models]
            [com.zihao.agent-session.interface :as session]
            [com.zihao.agent-session-state.interface.chat :as chat]))

;; ── one Thread's transcript ─────────────────────────────────────────────────

(defn sources
  "`(fn [user-id source-id] -> {:title :items})`, or nil for a Thread this account
   does not own.

   The rows are `chat/turn-items` over this Thread's Turns in Turn order — the same
   projection the browser renders — so extraction and the transcript cannot
   disagree about what the learner read. The title comes from the same ownership
   read rather than a second one."
  [{:keys [db sessions]}]
  (fn [user-id source-id]
    (let [record (try
                   ((:metadata-for sessions) user-id source-id)
                   (catch clojure.lang.ExceptionInfo error
                     (when-not (= :session_not_found (:code (ex-data error)))
                       (throw error))))]
      (when record
        (let [turns (get-in (session/load-session db source-id) [:state :turns])]
          {:title (get-in record [:summary :title])
           :items (into []
                        (mapcat (fn [[turn-id turn]]
                                  (chat/turn-items source-id turn-id turn)))
                        (sort-by key turns))})))))

;; ── the Auditor's read-only graph ───────────────────────────────────────────

(defn- contains-query?
  [query {:keys [name statement aliases]}]
  (or (str/includes? (str/lower-case (str name)) query)
      (str/includes? (str/lower-case (str statement)) query)
      (boolean (some #(str/includes? (str/lower-case (str %)) query) aliases))))

(defn graph-tools
  "`(fn [user-id])` returning the two read-only tools `audit.clj` documents.

   `:titles` is `(fn [user-id] -> {source-id title})`, so a match can name where it
   was born; nothing here reads a Thread's transcript."
  [{:keys [store titles]}]
  (fn [user-id]
    ;; Each batch gets a fresh view, including earlier merges from the same run.
    (let [data (delay (graph/graph-data store user-id))
          label (fn [source-id] (or (get (titles user-id) source-id) source-id))
          describe (fn [{:keys [id name statement provenance]}]
                     {:id id
                      :name name
                      :statement statement
                      :source (label (:chat-id (first provenance)))})]
      {:search-propositions
       (fn [{:keys [query limit]}]
         (let [query (str/lower-case (str query))
               limit (min 20 (max 1 (long (or limit 5))))]
           {:propositions (->> (:nodes @data)
                               (filter #(contains-query? query %))
                               (take limit)
                               (mapv describe))}))
       :read-proposition
       (fn [id]
         (when-let [node (some #(when (= id (:id %)) %) (:nodes @data))]
           (assoc (describe node) :aliases (vec (:aliases node)))))})))

;; ── one model turn ──────────────────────────────────────────────────────────

(defn- run-task
  "Runs one cold task to completion on the calling thread.

   The orchestrator's loop is synchronous by design — a transport is one function —
   so the Missionary task is awaited here instead of being threaded through the
   cells."
  [task]
  (let [done (promise)]
    (task #(deliver done [:ok %]) #(deliver done [:error %]))
    (let [[kind value] @done]
      (if (= :ok kind) value (throw value)))))

(defn- string-keys
  "A tool-argument map as the relay renders it. A cell keeps keyword keys; the
   journal's tool-use block is JSON, so its keys are strings."
  [arguments]
  (when (map? arguments)
    (into {} (map (fn [[k v]] [(if (keyword? k) (name k) (str k)) v])) arguments)))

(defn journal-messages
  "The cell-facing messages as the journal the relay renders.

   `:user` and `:tool` messages carry text and a tool result keeps its call id; an
   assistant that called tools becomes content blocks, because that is the only
   assistant shape the relay's journal reads, and dropping them would make the next
   turn answer a tool call it cannot see. A tool call's arguments travel as a map
   with string keys — the relay's tool-use block holds a map, not JSON text — so a
   cell's keyword keys are converted here and nowhere else."
  [messages]
  (mapv (fn [{:keys [role text tool-calls] :as message}]
          (case role
            :assistant {:role :assistant
                        :content (cond-> []
                                   (not (str/blank? text)) (conj {"text" text})
                                   (seq tool-calls)
                                   (into (map (fn [{:keys [id name args]}]
                                                (hash-map "id" id "name" name
                                                          "args" (string-keys args))))
                                         tool-calls))}
            :tool {:role :tool :id (:id message) :text text}
            {:role role :text text}))
        messages))

(defn- turn-template
  "The relay request one turn adapts, as `models/request-template` builds it.

   The program identity is the whole reason this exists: it is what makes a graph
   run distinguishable in a trace or a token budget from a Thread turn, and it is
   chosen here and nowhere else."
  [catalogue {:keys [user-id config session program]} prompt tools]
  (models/request-template {:catalogue catalogue
                            :user user-id
                            :config config
                            :session-id session
                            :program program
                            :prompt prompt
                            :tools tools}))

(defn- turn
  "One model turn: a cell's request in, `{:text :model :steps :tool-calls}` out.

   `request` is what the cell built — a system prompt, the messages so far and the
   tool declarations the model may call — and the transport adds nothing to it.
   What the turn spent travels in `:steps`, because a stage that fails still cost
   the user model calls."
  [catalogue {:keys [config session] :as turn-config} {:keys [system tools messages]}]
  (let [journal (journal-messages messages)
        emit! (fn [_])
        result (run-task
                (if (= :chatgpt-plan (:provider-source config))
                  (let [options (models/options-for {:catalogue catalogue
                                                     :definition {:prompt system :tools tools}})
                        round (:round-task (options session {:config config}))]
                    (round journal emit!))
                  (let [template (turn-template catalogue turn-config system tools)]
                    (models/round-task (constantly template) journal emit!))))]
    {:text (:text result)
     :model (:remote-model config)
     :steps [(cond-> {:request-id (:request-id result)}
               (:usage result) (assoc :usage (:usage result))
               (:stop-reason result) (assoc :stop-reason (:stop-reason result)))]
     :tool-calls (mapv (fn [{:keys [id name args]}] {:id id :name name :args args})
                       (:tool-calls result))}))

(defn- slot-transport
  "One account's slot resolved to a transport.

   The selection is frozen once per run — the account's catalogue is the only
   authority on what an id means — while the credential is read on every call by
   the model adapter. The session identity the relay threads into provider headers
   is the run's own, named after the slot, because an extraction has no Session."
  [{:keys [catalogue program session-prefix]} user-id model-id]
  (let [config (models/resolve-config catalogue user-id model-id nil)
        ;; Keep the local user ID out of the ChatGPT session header.
        session (if (= :chatgpt-plan (:provider-source config))
                  (str (random-uuid))
                  (str session-prefix ":" user-id ":" model-id))
        turn-config {:user-id user-id :config config :session session :program program}]
    (fn [request] (turn catalogue turn-config request))))

(defn transports
  "`{:extractor .. :auditor ..}` for `graph-extraction/service`.

   Both slots are resolved again for every run, so editing the catalogue changes
   what the next run uses — the opposite of a Thread's frozen selection."
  [{:keys [catalogue]}]
  {:extractor (partial slot-transport {:catalogue catalogue
                                       :program :graph-extractor
                                       :session-prefix "graph-extractor"})
   :auditor (partial slot-transport {:catalogue catalogue
                                     :program :graph-auditor
                                     :session-prefix "graph-auditor"})})
