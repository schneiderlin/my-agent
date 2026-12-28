(ns com.zihao.agent-skill.load
  "The Server-side `load_skill` capability: how a frozen Server skill row turns
   into the payload the model reads as text in its journal.

   A Server skill has no Runner-readable path, so it cannot be loaded the way a
   Runner skill is (the model reads that path with Runner tools). The model
   learns about Server skills from the `[server]` rows in its prompt and loads
   one by name through this tool.

   Resolution is against the Session's frozen rows, not a fresh scan: a package
   renamed or removed after the Session was created fails loudly instead of
   silently resolving to different content. Everything *inside* the package is
   read fresh, so editing `SKILL.md` or adding a `references/` file applies to
   the next load without a new Session."
  (:require [clojure.java.io :as io]
            [clojure.string :as str]
            [com.zihao.agent-skill.catalog :as catalog]
            [missionary.core :as m]))

(def output-byte-limit
  "Tool output is journal text, and the journal becomes the next prompt, so a
   package cannot inject an unbounded body. Byte-based to agree with the
   Session's own `alength .getBytes` token bound."
  50000)

(def truncated-marker "\n[truncated]")

(defn utf8-prefix
  "The longest prefix of `text` whose UTF-8 encoding fits in `limit` bytes, cut
   on a character boundary instead of mid-sequence."
  [text limit]
  (let [bytes (.getBytes (str text) "UTF-8")
        n (alength bytes)
        end (if (<= n limit)
              n
              (loop [i limit]
                (if (and (pos? i) (= 0x80 (bit-and 0xC0 (bit-and 0xFF (aget bytes i)))))
                  (recur (dec i))
                  i)))]
    (String. bytes 0 (int end) "UTF-8")))

(defn- bounded [text]
  (let [cut (utf8-prefix text output-byte-limit)]
    (if (= cut text)
      {:text text :truncated? false}
      {:text (str cut truncated-marker) :truncated? true})))

(defn- with-text [payload key text]
  (let [{:keys [text truncated?]} (bounded text)]
    (cond-> (assoc payload key text)
      truncated? (assoc "truncated" true))))

(defn- fail! [code message]
  (throw (ex-info message {:code code :skill/server-tool true})))

(defn- arg
  "Model adapters that cross JSON keep string keys; Server-authored tool args
   keep keywords. Read both."
  [args key]
  (or (get args key) (get args (keyword key))))

(defn- read-text [file]
  (try (when (.isFile ^java.io.File file) (slurp file)) (catch Exception _ nil)))

(defn- package-files
  "The files this package exposes right now, as `[package-relative-path file]`
   pairs: `SKILL.md` first, then non-recursive `references/` files by name.

   Scanning beats storing the list in the frozen row, so adding a reference file
   needs no new Session. It is also what makes `file` traversal-free: only these
   exact relative strings can be loaded."
  [dir]
  (let [refs (io/file dir catalog/references-dir)
        entries (if (and (.isDirectory ^java.io.File refs) (.listFiles ^java.io.File refs))
                  (sort-by #(.getName ^java.io.File %)
                           (filter #(.isFile ^java.io.File %) (.listFiles ^java.io.File refs)))
                  [])]
    (into [[catalog/skill-file (io/file dir catalog/skill-file)]]
          (map (fn [entry] [(str catalog/references-dir "/" (.getName ^java.io.File entry)) entry]))
          entries)))

(defn- package-dir [root package]
  (when (catalog/valid-package? package)
    (io/file (str root) (str package))))

(defn- server-names [rows]
  (str/join ", " (keep :name (filter #(= catalog/server-scope (:scope %)) rows))))

(defn- payload
  "The structured value this call returns. The Session stores it as the tool
   result's `:value` and renders its model text, so the body stays one JSON
   payload for the model without this tool pre-serializing it."
  [dir row file]
  (let [name (:name row)
        files (package-files dir)]
    (if (str/blank? file)
      (let [body (read-text (io/file dir catalog/skill-file))]
        (if body
          (with-text {"name" name "scope" catalog/server-scope
                      "files" (mapv first files)}
                     "body" body)
          (fail! :skill_not_installed
                 (str "Server skill '" name "' is no longer installed on the server."))))
      (if-let [target (some (fn [[relative path]] (when (= file relative) path)) files)]
        (let [content (read-text target)]
          (if content
            (with-text {"name" name "scope" catalog/server-scope "file" file}
                       "content" content)
            (fail! :skill_file_missing
                   (str "Server skill '" name "' has file '" file "' but it could not be read."))))
        (fail! :skill_file_missing
               (str "Server skill '" name "' has no file '" file "'. Package files: "
                    (str/join ", " (mapv first files))))))))

(defn load-value
  "Resolve one `load_skill` call against this Session's frozen rows and return
   the payload value the Session commits.

   The value is a map, so the browser can read `body`/`content` structurally
   while the model still receives exactly one JSON payload as its tool text.
   Business failures throw `ex-info`; the session loop turns those into
   `Tool failed: <message>` for the model instead of ending the runtime."
  [root rows call]
  (let [args (:args call)
        name (str/trim (str (arg args "name")))
        file (str/trim (str (arg args "file")))
        match (some #(when (= name (:name %)) %) rows)]
    (cond
      (str/blank? name)
      (fail! :invalid_skill_call "load_skill requires a non-blank name.")

      (nil? match)
      (fail! :unknown_skill
             (str "Unknown skill '" name "'. This session's server skills: " (server-names rows)))

      (not= catalog/server-scope (:scope match))
      (fail! :runner_scope_skill
             (str "'" name "' is a Runner skill; read the path listed for it with read_file."))

      :else
      (let [dir (package-dir root (:package match))]
        (if (and dir (.isDirectory ^java.io.File dir))
          (payload dir match file)
          (fail! :skill_not_installed
                 (str "Server skill '" name "' is no longer installed on the server.")))))))

(def tool-definition
  "The tool a Session freezes into its definition when its catalog holds at
   least one Server skill. Model-facing schema, so property names are the wire
   spelling and the description carries the loading contract."
  {:name catalog/load-skill-tool
   :description
   (str "Load a Server skill: its SKILL.md body, or one package reference file "
        "by relative path. Skills marked [server] in the available skills list "
        "have no readable file path, so load them here.")
   :input-schema
   {"type" "object"
    "properties"
    {"name" {"type" "string"
             "description" "Skill name from the available skills list."}
     "file" {"type" "string"
             "description" (str "Optional package-relative file, for example "
                                "references/notes.md. Omit it to load SKILL.md.")}}
    "required" ["name"]}})

(defn tool-tasks
  "`{tool-name tool-task}` for the Session service's `:server-tools`.

   An explicitly selected load tool stays local even with no available rows.
   The task reads the frozen rows out of `config` rather than rescanning."
  [{:keys [root config]}]
  (let [rows (get-in config [:creation-context :skills])]
    (if (or (some #(= catalog/load-skill-tool (:name %)) (get-in config [:agent-definition :tools]))
            (some #(= catalog/server-scope (:scope %)) rows))
      {catalog/load-skill-tool (fn [_context call] (m/sp (load-value root rows call)))}
      {})))
