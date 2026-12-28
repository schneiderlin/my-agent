(ns com.zihao.agent-rf2-chat-surface.ui.tool-result.model
  "Per-tool render registry and compact summary model for tool call items.

   Durable semantics: docs/decisions/tool-call-compact-rendering.md.
   Arg block IR: docs/decisions/web-tool-arg-display.md.

   The registry is keyed by tool name and shared by both backends. Registry
   arg readers accept the codex camelCase/snake_case key shape and the BAML
   JSON kebab-case shape explicitly; there is no key-shape conversion layer."
  (:require
   [clojure.string :as str]
   [com.zihao.agent-session-state.interface.chat :as chat]))

(defn- fixed-1
  [n]
  #?(:clj (format "%.1f" (double n))
     :cljs (.toFixed (js/Number. n) 1)))

(defn format-duration-ms
  [duration-ms]
  (cond
    (nil? duration-ms) nil
    (< duration-ms 1000) (str (long (Math/round (double duration-ms))) " ms")
    (< duration-ms 60000) (str (fixed-1 (/ duration-ms 1000.0)) " s")
    (< duration-ms 3600000)
    (let [total-seconds (long (Math/floor (/ duration-ms 1000.0)))
          minutes (quot total-seconds 60)
          seconds (mod total-seconds 60)]
      (str minutes "m " seconds "s"))
    :else
    (let [total-minutes (long (Math/floor (/ duration-ms 60000.0)))
          hours (quot total-minutes 60)
          minutes (mod total-minutes 60)]
      (str hours "h " minutes "m"))))

(defn result-preview-one-line
  [result max-len]
  (when (string? result)
    (let [s (str/trim result)
          n (count s)]
      (cond
        (str/blank? s) nil
        (<= n max-len)
        (if (str/includes? s "\n")
          (str (str/join " " (take 2 (str/split-lines s))) " ...")
          s)

        :else
        (str (subs s 0 (min (dec max-len) n)) "... (" n " chars)")))))

;; ---------------------------------------------------------------------------
;; Summary helpers

(def ^:private summary-max-chars 60)

(defn- one-line
  "Collapse whitespace and truncate to a single visual line. Returns nil for
   blank input."
  [s]
  (when (string? s)
    (let [s (-> s str/trim (str/replace #"\s+" " "))]
      (when-not (str/blank? s)
        (if (<= (count s) summary-max-chars)
          s
          (str (subs s 0 (- summary-max-chars 3)) "..."))))))

(defn- arg-value
  "Read one arg field, accepting every shipped key shape explicitly."
  [arg & ks]
  (when (map? arg)
    (some (fn [k] (get arg k)) ks)))

(defn- file-arg
  [arg]
  (arg-value arg :filePath :file-path :path "filePath" "file-path" "path"))

(defn- dir-arg
  [arg]
  (arg-value arg :dirPath :dir-path :path "dirPath" "dir-path" "path"))

(defn- command-arg
  [arg]
  (if (string? arg)
    arg
    (arg-value arg :command :cmd "command" "cmd")))

(defn- code-arg
  [arg]
  (if (string? arg)
    arg
    (arg-value arg :code :raw_input :raw-input "code" "raw_input" "raw-input")))

(defn- grep-summary
  [{:keys [arg]}]
  (str (or (arg-value arg :pattern "pattern") "?")
       " in "
       (or (arg-value arg :path "path") "?")))

(defn- web-search-summary
  [{:keys [arg]}]
  (one-line (arg-value arg :search_query :search-query :query
                       "search_query" "search-query" "query")))

(defn- view-media-summary
  [{:keys [arg]}]
  (let [path (arg-value arg :path "path")
        objective (one-line (arg-value arg :objective "objective"))]
    (or (when (and path objective) (str path " — " objective))
        path
        objective)))

(defn- spawn-thread-summary
  "What the new Thread is handed. The Thread itself is the row's reference chip,
   so naming it again here would say the same thing twice."
  [{:keys [arg]}]
  (one-line (arg-value arg :task "task")))

(defn- send-message-summary
  "What the message says. Same rule: the Thread it went to is the chip."
  [{:keys [arg]}]
  (one-line (arg-value arg :text "text")))

(defn- ref-value
  "A Thread handle as a row reads it: a non-blank string, or nil."
  [value]
  (when (string? value)
    (let [value* (str/trim value)]
      (when-not (str/blank? value*) value*))))

(defn- legacy-thread-ref
  "The reference a row committed before collaboration tools wrote `:ref`.
   `spawn_thread` wrote the handle under `:thread` and `send_message` under
   `:to`; both are still read, because a transcript is never rewritten."
  [tool-item]
  (let [handle (or (ref-value (:thread tool-item))
                   (ref-value (:to tool-item)))]
    (when handle {:thread handle :title (:title tool-item)})))

(defn tool-thread-ref
  "The Thread a row names, as the one reference every reader draws.

   Read from `:ref`, the key every collaboration tool commits, so a new tool that
   names a Thread needs no entry here. Rows committed before that key existed are
   read through their old fields. A requested target is not a resolved Thread."
  [tool-item]
  (or (when (map? (:ref tool-item)) (:ref tool-item))
      (legacy-thread-ref tool-item)))

(defn- apply-patch-summary
  [{:keys [arg]}]
  (let [patch (arg-value arg :patch "patch")]
    (some->> (str/split-lines (or patch ""))
             (some (fn [line]
                     (when (and (str/starts-with? line "*** ")
                                (not (str/starts-with? line "*** Begin Patch"))
                                (not (str/starts-with? line "*** End Patch")))
                       (one-line (str/replace line #"^\*\*\*\s*" ""))))))))

(def ^:private fallback-noise-keys
  "Arg keys that are envelope noise, not call content; they must never
   pollute the fallback summary line. BAML tool args carry :kind/:id and
   paging fields like :offset/:limit."
  #{:kind :id :offset :limit
    "kind" "id" "offset" "limit"})

(defn- fallback-summary
  [{:keys [arg]}]
  (let [display (if (map? arg)
                  (apply dissoc arg fallback-noise-keys)
                  arg)]
    (or (one-line (if (string? display) display (pr-str display)))
        "?")))

;; ---------------------------------------------------------------------------
;; Arg block IR (re-homed from the deleted JVM tool render view)

(defn make-arg-block
  [label kind text & {:keys [lang]}]
  (cond-> {:label label
           :kind kind
           :text text}
    lang (assoc :lang lang)))

(defn- field-arg-blocks
  [arg]
  (mapv (fn [[k v]]
          (make-arg-block (if (keyword? k) (subs (str k) 1) (str k))
                          :data (if (string? v) v (pr-str v))))
        arg))

(defn raw-arg-blocks
  "Display map fields separately; keep unstructured input in one Args block."
  [arg]
  (if (and (map? arg) (seq arg))
    (field-arg-blocks arg)
    [(make-arg-block "Args" :data (if (string? arg) arg (pr-str arg)))]))

(defn- eval-clojure-arg-blocks
  [arg]
  (let [code (cond
               (string? (:raw_input arg)) (:raw_input arg)
               (string? (:raw-input arg)) (:raw-input arg)
               (string? (:code arg)) (:code arg)
               :else nil)
        code-keys (cond-> #{}
                    (string? (:raw_input arg)) (conj :raw_input)
                    (string? (:raw-input arg)) (conj :raw-input)
                    (string? (:code arg)) (conj :code))
        args-block (when (contains? arg :args)
                     (make-arg-block "Args" :data (pr-str (:args arg))))
        blocks (vec (concat
                     (when code
                       [(make-arg-block "Code" :code code :lang "clojure")])
                     (when args-block [args-block])
                     (field-arg-blocks (apply dissoc arg (conj (vec code-keys) :args)))))]
    (when (seq blocks)
      blocks)))

(defn- bash-arg-blocks
  [arg]
  (when-let [command-key (some #(when (string? (get arg %)) %)
                               [:command :cmd "command" "cmd"])]
    (into [(make-arg-block "Command" :code (get arg command-key) :lang "bash")]
          (field-arg-blocks (dissoc arg command-key)))))

(defn- prose-arg-blocks
  "A call whose payload is prose — the task a Thread is handed, the text a
   message says. Give the prose its own block and show the remaining fields."
  [arg label payload-keys payload]
  (when-not (str/blank? (str payload))
    (into [(make-arg-block label :text payload)]
          (field-arg-blocks (apply dissoc arg payload-keys)))))

(defn- spawn-thread-arg-blocks
  [arg]
  (prose-arg-blocks arg "Task" [:task "task"] (arg-value arg :task "task")))

(defn- send-message-arg-blocks
  [arg]
  (prose-arg-blocks arg "Message" [:text "text"] (arg-value arg :text "text")))

;; ---------------------------------------------------------------------------
;; Registry
;;
;; Entry contract:
;; - :summary (required): (fn [tool-item]) -> string|nil. May return nil to
;;   fall back to the generic summary.
;; - :arg-blocks (optional): (fn [arg]) -> arg block IR for the expanded
;;   detail body. Tools without an entry get one raw Args block.
;; - :event (optional): the kind of event this row reports, from the closed set
;;   :spawned / :sent / :viewed / :rendered. It gives the row the event voice —
;;   a glyph and a verb instead of "Tool <name>" — so only a call that really is
;;   an event in the conversation may ask for it. Consumed by
;;   ui.conversation.render.
;; - Neither the row's Thread reference nor its title is a registry concern: every
;;   collaboration tool commits `:ref` and `tool-thread-ref` reads that one key,
;;   so a new tool that names a Thread needs no entry here.

(def tool-render-registry
  {"read" {:summary (fn [{:keys [arg]}] (or (file-arg arg) "?"))}
   "ls" {:summary (fn [{:keys [arg]}] (or (dir-arg arg) "."))}
   "grep" {:summary grep-summary}
   "ripgrep" {:summary grep-summary}
   "bash" {:summary (fn [{:keys [arg]}] (one-line (command-arg arg)))
           :arg-blocks bash-arg-blocks}
   "command" {:summary (fn [{:keys [arg]}] (one-line (command-arg arg)))
              :arg-blocks bash-arg-blocks}
   "write" {:summary (fn [{:keys [arg]}] (or (file-arg arg) "?"))}
   "edit" {:summary (fn [{:keys [arg]}] (or (file-arg arg) "?"))}
   "clojure_edit" {:summary (fn [{:keys [arg]}] (or (file-arg arg) "?"))}
   "clojure_edit_replace_sexp" {:summary (fn [{:keys [arg]}] (or (file-arg arg) "?"))}
   "apply_patch" {:summary apply-patch-summary}
   "file_change" {:summary (fn [{:keys [arg]}] (or (file-arg arg) "?"))}
   "render_media" {:summary (fn [{:keys [arg]}] (or (file-arg arg) "?"))
                   ;; Rendered media is the call's whole output: the row stands
                   ;; alone so the artifact stays visible, and stays standing when
                   ;; the render failed, which is the case a reader must notice.
                   :event :rendered}
   "clojure_eval" {:summary (fn [{:keys [arg]}] (one-line (code-arg arg)))
                   :arg-blocks eval-clojure-arg-blocks}
   "eval-clojure" {:summary (fn [{:keys [arg]}] (one-line (code-arg arg)))
                   :arg-blocks eval-clojure-arg-blocks}
   "eval-clojure-raw" {:summary (fn [{:keys [arg]}] (one-line (code-arg arg)))
                       :arg-blocks eval-clojure-arg-blocks}
   "Code Mode" {:summary (fn [{:keys [arg]}] (one-line (code-arg arg)))}
   "web_search" {:summary web-search-summary}
   "view_media" {:summary view-media-summary
                 :event :viewed}
   ;; Working with another Thread is an event in this conversation, not log
   ;; noise: the row names the Thread it made or wrote to, and that reference is
   ;; the thing a reader follows.
   "spawn_thread" {:summary spawn-thread-summary
                   :event :spawned
                   ;; The task is the payload, not the reference: the row names the
                   ;; Thread, and what it was told to do reads in Details.
                   :arg-blocks spawn-thread-arg-blocks}
   "send_message" {:summary send-message-summary
                   :event :sent
                   :arg-blocks send-message-arg-blocks}
   "image_generation" {:summary (fn [{:keys [arg]}]
                                  (one-line (arg-value arg :prompt :file-path
                                                       "prompt" "file-path")))}})

(def ^:private fallback-entry
  {:summary fallback-summary})

(defn registry-entry
  "Registry entry for a tool name; the fallback entry for unknown tools. The
   tool set is open-ended (skill-injected dynamic tools, codex dynamic
   tools), so unknown tools must never break rendering."
  [tool]
  (get tool-render-registry tool fallback-entry))

(defn tool-summary
  "One-line summary for a tool item via the render registry."
  [{:keys [tool] :as tool-item}]
  (let [entry (registry-entry tool)]
    (or ((:summary entry) tool-item)
        (fallback-summary tool-item))))

(defn standalone-tool?
  "Whether this tool can stand alone. Actual placement depends on the item."
  [tool]
  (chat/standalone-tool-name? tool))

(defn tool-event
  "The event kind declared for a tool name. Use item-event to render a row."
  [tool]
  (some-> (:event (registry-entry tool)) name keyword))

(defn item-event [item]
  (when (chat/standalone-tool? item)
    (tool-event (:tool item))))

(defn tool-arg-blocks
  "Arg block IR for the expanded detail body: a list of
   {:label :kind :text :lang?} blocks. Kinds are :code, :data, :text."
  [tool arg]
  (or (when (map? arg)
        (when-let [arg-blocks (:arg-blocks (registry-entry tool))]
          (arg-blocks arg)))
      (raw-arg-blocks arg)))

;; ---------------------------------------------------------------------------
;; Compact row model

(defn compact-summary
  [{:keys [display-summary result status duration-ms] :as tool-item}]
  (let [error? (chat/tool-error? tool-item)]
    {:arg-summary (or display-summary (tool-summary tool-item))
     :result-preview (when (and (nil? display-summary) (not error?) result)
                       (result-preview-one-line result 72))
     :error? error?
     :pending? (contains? #{:pending "pending" :queued "queued"} status)
     :running? (or (= :running status) (= "running" status))
     :duration-label (format-duration-ms duration-ms)}))
