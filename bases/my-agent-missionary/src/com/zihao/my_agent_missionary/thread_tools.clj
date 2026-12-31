(ns com.zihao.my-agent-missionary.thread-tools
  "Server tools that let one Thread work with other Threads.

   `spawn_thread` creates a Thread and hands it a task; `send_message` appends a
   message to another Thread's mail; `read_thread` reads another Thread's history
   through the Session's bounded projection. No send waits for the other Thread's
   Turn: the receiving loop decides when a message becomes input, so a sender can
   finish its own Turn and be woken later.

   All three travel with the definition (`attach`), the same way `load_skill`
   does, and their tasks merge into the Session's `:server-tools`. Delivery
   mechanics and the `[from <handle>]` envelope stay in `agent-session`
   (`docs/decisions/thread-messaging.md`); this namespace only decides argument
   shapes and the wording the model reads. Sends are plain text: a tool that
   composed its own sender line could speak as another Thread."
  (:require [clojure.string :as str]
            [com.zihao.agent-collaboration.interface :as collaboration]
            [com.zihao.my-agent-missionary.native-delivery :as delivery]
            [missionary.core :as m]
            [com.zihao.agent-session-state.interface :as session-state]))

(def spawn-tool-name "spawn_thread")
(def send-tool-name "send_message")
(def read-tool-name "read_thread")
(def list-tool-name "list_threads")

(def collab-prompt
  "## Other Threads

You can work with other Threads.

- `spawn_thread(name, task)` creates a Thread with its own conversation and hands
  it that task. It does not see this conversation, so put everything it needs in
  the task. It runs in parallel with you; do not wait for it.
- A message that starts with `[from <name>]` comes from another Thread. Answer it
  with `send_message(name, text)` when it asks something of you or reports
  something you have to act on.
- A courtesy message needs no reply: an acknowledgement, a thanks, or a closing
  note (`收到`, `交接完成`, `无需回复`). Answering one with another only spends the
  other Thread's Turn, and it cannot tell it anything it does not already know.
  Ending an exchange by saying nothing is the normal way to end it.
- Delivery is asynchronous and happens when the receiving Thread can take a new
  Turn. Do not poll, and do not send the same message twice.
- `list_threads()` lists this account's Threads, newest activity first, with how
  each one relates to you. Use it when you need a name you do not have, not to
  explore.
- `read_thread(thread)` reads another Thread without starting it. Use it when
  their message does not already tell you what you need.
- Spawn only when the user asks for it or the work truly belongs in its own
  Thread. Most work does not.")

(defn- tool-definition [name description properties required]
  {:name name :description description
   :input-schema {"type" "object" "properties" properties "required" required}})

(def finish-tool
  (tool-definition "silent_finish"
                   "End this turn without a chat reply after all tools in this batch succeed. Text already sent stays visible."
                   {} []))

(defn finish-options [config]
  (when (some #(and (= (:name finish-tool) (:name %)) (not (:runner-plugin-id %)))
              (get-in config [:agent-definition :tools]))
    {:finish-tool-name (:name finish-tool)
     :server-tools {(:name finish-tool) (fn [_ _] (m/sp "Done"))}}))

(def spawn-tool
  (tool-definition
    spawn-tool-name
    (str "Create a new Thread and hand it a task. The new Thread has its own conversation, "
         "runs in parallel, and can message you back. `creating` reserves its name and queues the task. "
         "It inherits this Thread's working directory and model. Omit each override unless the user "
         "explicitly requests that change. Do not infer either from the task.")
    {"name" {"type" "string"
             "description" "Short name for the new Thread, for example parser_scan. Also its title."}
     "task" {"type" "string"
             "description" "What it should do, including any context it needs. It never sees this conversation."}
     "agent_id" {"type" "string"
                 "description" "An Agent ID from this account, not a display name. Omit to use the spawning Agent's default."}
     "workdir" {"type" "string"
                "description" "A directory registered on this Thread's Runner: its full path or a unique directory name, for example /work/parser or parser."}
     "model_id" {"type" "string"
                 "description" "The account model's catalogue ID, not its display name. A different model uses its default reasoning effort."}}
    ["name" "task"]))

(def send-tool
  (tool-definition
    send-tool-name
    (str "Send a message to another Thread: the name returned by spawn_thread, or the name in a "
         "`[from <name>]` line. `queued` confirms local storage only. You can send while the Thread is creating. "
         "Attachments are optional IDs from this conversation or a Provider reply.")
    {"to" {"type" "string" "description" "The other Thread's name."}
     "text" {"type" "string" "description" "What to say."}
     "attachments" {"type" "array" "items" {"type" "string"}
                    "description" "Optional attachment IDs, at most 8 and 30 MB total."}}
    ["to" "text"]))

(def read-tool
  (tool-definition
    read-tool-name
    (str "Read another Thread's history without starting it. Read the summary first. "
         "Set turn for its round index, or turn and round for that round's tool arguments and results. "
         "In a paged read, pass cursor back as since to continue.")
    {"thread" {"type" "string" "description" "The other Thread's name."}
     "turn" {"type" "integer" "minimum" 0 "description" "Turn number from the summary."}
     "round" {"type" "integer" "minimum" 0 "description" "Round number within turn. Requires turn."}
     "detail" {"type" "string" "enum" ["summary" "transcript" "full"]
               "description" (str "summary (default): requests, answers, highlights and tool counts. "
                                  "transcript: round-by-round with clipped tool output. "
                                  "full: also thinking and larger fields, still within max_chars.")}
     "since" {"type" "integer"
              "description" "First turn, or first round in a turn index. Use the previous cursor."}
     "max_turns" {"type" "integer" "description" "Turns per read; defaults to 10, at most 50."}
     "max_chars" {"type" "integer" "description" "JSON character budget; defaults to 20000, clamped to 1000–50000."}}
    ["thread"]))

(def list-tool
  (tool-definition
    list-tool-name
    (str "List this account's Threads, newest activity first, with how each one "
         "relates to you. Bounded; the reply says whether rows were left out.")
    {"include_archived" {"type" "boolean"
                         "description" "Also list Threads the user archived. Default false."}
     "include_forks" {"type" "boolean"
                      "description" "Also list forks, which the app hides. Default false."}
     "max_rows" {"type" "integer" "description" "Rows to return; defaults to 20, at most 100."}}
    []))

(defn attach
  "Freeze the collaboration tools and their prompt into a definition. Idempotent,
   so a definition that already declares them is left alone."
  [definition]
  (if (some #(= spawn-tool-name (:name %)) (:tools definition))
    definition
    (-> definition
        (update :tools (fnil conj []) spawn-tool send-tool read-tool list-tool)
        (update :prompt str "\n\n" collab-prompt))))

(defn- arg
  "Model adapters that cross JSON keep string keys; Server-authored tool args keep
   keywords. Read both."
  [args key]
  (or (get args key) (get args (keyword key))))

(defn- text [value]
  (when (string? value) (str/trim value)))

(defn- fail! [code message]
  (throw (ex-info message {:code code})))

(defn- spawn-override [args key]
  (when-let [entry (or (find args key) (find args (keyword key)))]
    (let [value (text (val entry))]
      (when (str/blank? value)
        (fail! :thread_tool_invalid (str "spawn_thread " key " must be a non-blank string when supplied.")))
      value)))

(defn- origin
  "Where in this Thread's own conversation the tool is writing.

   The receiving side keeps it so a reader can open this Thread at the call that
   sent the message. Absent while a caller gives no turn/round context."
  [{:keys [turn round]} call]
  (when (and (number? turn) (number? round) (some? (:id call)))
    {:turn turn :round round :tool-call-id (:id call)}))

(defn tool-tasks
  "`{tool-name tool-task}` for the Session service's `:server-tools`.

   `spawn!` is `(spawn! sessions)` returning `(parent request) -> cold task`
   (see `threads/spawn!`), resolved at call time together with `:sessions-ref`:
   the Session service is still being built when its `:server-tools` are
   assembled, and a tool only runs long after that.

   `parent` is this Thread's own identity. It is handed to `spawn!` whole: what a
   child inherits and the parent edge it records are the base's decision, not
   something this namespace enumerates field by field."
  [{:keys [sessions-ref spawn! external-spawn! send-message! parent conn provider-readers]}]
  (let [{:keys [session-id config]} parent
        user-id (:user-id config)
        personal? #(= :personal (:thread/kind %))
        read! (fn [uid request]
                (let [reader (fn [id req] ((:read-thread! @sessions-ref) uid (assoc req :id id)))]
                  (if conn
                    (collaboration/read @conn uid (:thread request) personal?
                                        (merge (zipmap [:native :dsh :agy] (repeat reader))
                                               provider-readers)
                                        request)
                    ((:read-thread! @sessions-ref) uid request))))]
    {spawn-tool-name
     (fn [context call]
       (m/sp
         (let [args (:args call)
               name (text (arg args "name"))
               task (text (arg args "task"))]
           (when (str/blank? name)
             (fail! :thread_tool_invalid "spawn_thread requires a non-blank name."))
           (when (str/blank? task)
             (fail! :thread_tool_invalid
                    "spawn_thread requires a task: the new Thread has no other context."))
           (let [overrides {:title name :handle name :task task
                            :origin (origin context call)
                            :agent_id (spawn-override args "agent_id")
                            :workdir (spawn-override args "workdir")
                            :model_id (spawn-override args "model_id")}
                 created (if external-spawn!
                           (m/? (m/via m/blk
                                        (external-spawn! parent
                                                         (assoc overrides :name name)
                                                         context call)))
                           (let [sessions (cond-> @sessions-ref
                                            conn (assoc :reserve! (partial delivery/spawn! conn (delivery/input user-id session-id context call task))))]
                             (m/? ((spawn! sessions) parent overrides))))]
             (cond-> {:ref (session-state/thread-display
                    (session-state/thread-reference {:id (:thread-id created)
                                                     :handle (:handle created)
                                                     :title name}))}
               (or conn external-spawn!) (assoc :status "creating"))))))

     send-tool-name
     (fn [context call]
       (m/sp
         (let [args (:args call)
               to (text (arg args "to"))
               body (arg args "text")
               attachments (let [xs (arg args "attachments")]
                             (cond
                               (nil? xs) []
                               (and (vector? xs) (every? string? xs) (<= (count xs) 8)) xs
                               :else (fail! :thread_tool_invalid
                                            "send_message attachments must be an array of at most 8 strings.")))]
           (when (str/blank? to)
             (fail! :thread_tool_invalid "send_message requires the other Thread's name."))
           (when-not (and (string? body) (not (str/blank? body)))
             (fail! :thread_tool_invalid "send_message requires non-blank text."))
           (cond
             send-message!
             (let [target (m/? (m/via m/blk
                                       (send-message! {:user-id user-id
                                                       :from-thread session-id
                                                       :to to :text body :attachments attachments
                                                       :context context :call call})))]
               {:status "queued" :ref (session-state/thread-display (session-state/thread-reference target))})

             conn
             (do
               (when (seq attachments)
                 (fail! :thread_unsupported "This Thread does not support message attachments."))
               (let [target (m/? (m/via m/blk (delivery/send! conn (delivery/input user-id session-id context call body) to)))]
               {:status "queued" :ref (session-state/thread-display (session-state/thread-reference target))})
               )

             :else
             (do
               (when (seq attachments)
                 (fail! :thread_unsupported "This Thread does not support message attachments."))
               (let [target (or ((:session-by-handle @sessions-ref) user-id to)
                            (fail! :unknown_thread
                                   (str "Unknown Thread '" to "'. Use the name spawn_thread returned, "
                                        "or the name in a `[from <name>]` line.")))
                   _ (m/? ((:send-message! @sessions-ref)
                           {:kind :agent :user-id user-id :session-id (:id target)
                            :origin (origin context call)
                            :from-thread session-id :text body}))]
               ;; The resolved Thread, never the name the model typed: a handle
               ;; that resolved to nothing has already failed above, and the
               ;; receipt is the one place that says which Thread got the mail.
               {:ref (session-state/thread-display (session-state/thread-reference target))}))))))

     list-tool-name
     (fn [_context call]
       (m/sp
         (let [args (:args call)]
           (if conn
             (session-state/thread-list (collaboration/list @conn user-id personal?)
               {:self-id session-id :include-archived? (arg args "include_archived")
                :include-forks? (arg args "include_forks") :max-rows (arg args "max_rows")})
             (m/? ((:list-threads! @sessions-ref) user-id
                 {:self session-id
                  :include-archived (arg args "include_archived")
                  :include-forks (arg args "include_forks")
                  :max-rows (arg args "max_rows")}))))))

     read-tool-name
     (fn [_context call]
       (m/sp
         (let [args (:args call)
               thread (text (arg args "thread"))]
           (when (str/blank? thread)
             (fail! :thread_tool_invalid "read_thread requires the other Thread's name."))
           ;; The Session service owns the projection, its bounds and the
           ;; reference its page is headed by; this only forwards what the model
           ;; asked for.
           (m/? (read! user-id
                 {:thread thread
                  :detail (arg args "detail")
                  :turn (arg args "turn")
                  :round (arg args "round")
                  :since (arg args "since")
                  :max-turns (arg args "max_turns")
                  :max-chars (arg args "max_chars")})))))}))
