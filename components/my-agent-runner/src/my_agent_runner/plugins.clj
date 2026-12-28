(ns my-agent-runner.plugins
  "Discover installed v1 packages from the Runner's own plugin directory."
  (:require [babashka.fs :as fs]
            [clojure.data.json :as json]
            [clojure.java.io :as io]
            [clojure.string :as str]
            [my-agent-runner.local-context :as context]
            [my-agent-runner.protocol :as protocol]
            [my-agent-runner.tools :as tools]))

(def ^:private nofollow {:nofollow-links true})
(def ^:private manifest-limit 65536)

(defn- local-dir? [dir]
  (and (fs/directory? dir nofollow) (= dir (fs/real-path dir))))

(defn- local-file? [path]
  (and (fs/regular-file? path nofollow) (= path (fs/real-path path))))

(defn- tool? [{:strs [name description input_schema output_mode]}]
  (and (string? name) (re-matches #"[a-z][a-z0-9_]{0,63}" name)
       (not (contains? protocol/tool-kinds name))
       (string? description) (not (str/blank? description))
       (map? input_schema) (= "object" (get input_schema "type"))
       (contains? #{nil "json" "ndjson"} output_mode)))

(defn package-tools [dir]
  (try
    (when (local-dir? dir)
      (let [manifest (fs/path dir "plugin.json")]
        (when (local-file? manifest)
          (with-open [in (io/input-stream (str manifest))]
            (let [bytes (.readNBytes in (inc manifest-limit))]
              (when (<= (alength bytes) manifest-limit)
                (let [{:strs [id version protocol entry tools]} (json/read-str (String. bytes "UTF-8"))]
                  (when (and (= 1 protocol)
                             (string? id) (re-matches #"[a-z0-9][a-z0-9_-]{0,63}" id)
                             (= id (str (fs/file-name dir)))
                             (string? version) (not (str/blank? version))
                             (string? entry) (re-matches #"[A-Za-z0-9][A-Za-z0-9_.-]{0,127}" entry)
                             (vector? tools) (seq tools) (every? tool? tools))
                    (let [executable (fs/path dir entry)]
                      (when (local-file? executable)
                        (mapv (fn [{:strs [name description input_schema output_mode]}]
                                {:plugin_id id :version version :name name :description description
                                 :input_schema input_schema :executable (str executable)
                                 :plugin-output (if (= "ndjson" output_mode) :ndjson :json)})
                              tools)))))))))))
    (catch Exception _ nil)))

(defn installed-tools
  "Return tools by name. Ambiguous names are omitted instead of choosing a package."
  [root]
  (let [root (fs/normalize (fs/absolutize root))]
    (if (local-dir? root)
      (into {} (keep (fn [[name entries]]
                       (when (= 1 (count entries)) [name (first entries)])))
            (group-by :name (mapcat package-tools (fs/list-dir root))))
      {})))

(defn declarations [root]
  (mapv #(dissoc % :version :executable :plugin-output) (sort-by :name (vals (installed-tools root)))))

(defn skill-name [entry]
  (when (<= (count entry) (+ 64 (count "skills//SKILL.md")))
    (second (re-matches #"skills/([a-z0-9]+(?:-[a-z0-9]+)*)/SKILL\.md" entry))))

(defn package-skill [dir id]
  (let [folder (fs/path dir "skills" id)
        path (fs/path folder "SKILL.md")]
    (when (and (local-dir? folder) (local-file? path) (<= (fs/size path) 65536))
      (let [row (context/skill path :plugin :runner-plugin)]
        (when (and (= id (:name row)) (not (str/blank? (:description row))))
          (assoc row :plugin_id (str (fs/file-name dir))))))))

(defn skill-rows [root declarations]
  (for [plugin (sort (set (map :plugin_id declarations)))
        :let [dir (fs/path (fs/normalize (fs/absolutize root)) plugin)
              skills (fs/path dir "skills")]
        :when (local-dir? skills)
        folder (sort-by str (fs/list-dir skills))
        :let [id (skill-name (str "skills/" (fs/file-name folder) "/SKILL.md"))
              row (when id (package-skill dir id))]
        :when row]
    row))

(defn launch-request [root {:keys [name plugin-id args]}]
  (let [{:keys [plugin_id executable plugin-output]} (when root (get (installed-tools root) name))]
    (when-not (= plugin-id plugin_id)
      (throw (ex-info (str "Runner plugin tool is unavailable: " name) {})))
    {:plugin-output plugin-output :executable executable
     :input (json/write-str {"tool" name "args" args}
                            :key-fn #(if (keyword? %) (subs (str %) 1) %))}))

(defn- parse-output [text]
  (try (let [value (get (json/read-str text :extra-data-fn json/on-extra-throw) "output")]
         (when (string? value) value))
       (catch Exception _ nil)))

(defn- receipt [snapshot text output]
  (assoc (tools/succeeded text) :shell
         (assoc (dissoc snapshot :plugin-output :output-end :incomplete-line?) :output output)))

(defn- stream-result [{:keys [id status output dropped-before next-offset output-end incomplete-line?] :as snapshot}]
  (let [events (when (seq output) (mapv parse-output (pop (str/split output #"\n" -1))))
        running? (= :running status)
        follow? (or running? (< next-offset output-end))]
    (if (or incomplete-line? (and (not running?) (zero? output-end)) (some nil? events))
      (tools/failed (str "Invalid JSON line in execution " id ". Each line must contain a string output and end with a newline within 50000 bytes."))
      (let [progress (str/join "\n" events)
            text (str/join "\n" (cond-> []
                                  follow? (conj (str "[Execution " (name status) ". Call execution_status with execution_id="
                                                     id " and offset=" next-offset " for more output.]"))
                                  (not follow?) (conj "[Execution completed.]")
                                  (pos? dropped-before) (conj (str "[Skipped " dropped-before " bytes before the first readable event.]"))
                                  (seq progress) (conj progress)))]
        (receipt snapshot text progress)))))

(defn result [{:keys [id status output exit-code dropped-before next-offset output-end plugin-output] :as snapshot}]
  (case status
    :killed (receipt (assoc snapshot :next-offset 0) "Execution cancelled." "")
    :failed (tools/failed (if (and exit-code (not (zero? exit-code)))
                            (str "Runner plugin exited with code " exit-code ".")
                            "Runner could not collect plugin output."))
    (:running :completed)
    (cond
      (= :ndjson plugin-output) (stream-result snapshot)
      (= :running status) (receipt (assoc snapshot :next-offset 0)
                            (str "[Execution still running. Call execution_status with execution_id=" id ".]") "")
      (or (pos? dropped-before) (not= next-offset output-end))
      (tools/failed "Runner plugin output exceeded the result limit.")
      :else (if-let [value (parse-output output)]
              (tools/succeeded value)
              (tools/failed "Runner plugin must return a JSON object with a string output.")))))
