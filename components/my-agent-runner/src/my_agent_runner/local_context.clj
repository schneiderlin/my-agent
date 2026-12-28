(ns my-agent-runner.local-context
  "Discover local data; Server owns prompt assembly and skill inclusion policy."
  (:require [babashka.fs :as fs]
            [clojure.string :as str]
            [my-agent-runner.files :as files]))

(defn- read-if-present [path]
  (try (when (fs/regular-file? path) (slurp (str path))) (catch Exception _ nil)))

(defn agents-md [workdir]
  (let [path (files/resolve-path workdir "AGENTS.md")]
    (when-let [content (read-if-present path)]
      {:path path :content content})))

(defn- scalar [text]
  (let [value (str/trim text)]
    (if (and (>= (count value) 2)
             (or (and (str/starts-with? value "\"") (str/ends-with? value "\""))
                 (and (str/starts-with? value "'") (str/ends-with? value "'"))))
      (subs value 1 (dec (count value)))
      value)))

(defn skill [path scope source]
  (when-let [body (read-if-present path)]
    (let [lines (str/split-lines body)]
      (when (= "---" (some-> (first lines) str/trim))
        ;; Match the current backend's simple name/description scalar parser.
        (let [header (take-while #(not= "---" (str/trim %)) (rest lines))
              values (reduce (fn [m line]
                               (if-let [[_ key value] (re-matches #"\s*(name|description):\s*(.*)" line)]
                                 (if (contains? m key) m (assoc m key (scalar value))) m))
                             {} header)]
          (when (and (get values "name") (get values "description"))
            {:name (get values "name") :description (get values "description")
             :path (str path) :scope scope :source source}))))))

(defn available-skills
  "Repo roots precede home roots; first matching name wins, as in the backend.
   home is explicit for deterministic discovery and headless configuration."
  [workdir home query]
  (let [roots (concat [[(fs/path workdir ".agents/skills") :repo :repo-agents-skills]
                       [(fs/path workdir ".codex/skills") :repo :repo-codex-skills]]
                      (when-not (str/blank? home)
                        [[(fs/path home ".agents/skills") :user :user-home-agents-skills]
                         [(fs/path home ".config/agents/skills") :user :user-config-agents-skills]
                         [(fs/path home ".codex/skills") :user :user-codex-home-skills]
                         [(fs/path home ".codex/skills/.system") :system :system-bundled-cache]]))
        discovered (mapcat (fn [[root scope source]]
                             (when (fs/directory? root)
                               (keep #(when (fs/directory? %) (skill (fs/path % "SKILL.md") scope source))
                                     (sort-by str (fs/list-dir root))))) roots)
        q (str/lower-case query)
        matching (filter #(or (str/includes? (str/lower-case (:name %)) q)
                              (str/includes? (str/lower-case (:description %)) q)) discovered)
        unique (vals (reduce (fn [m item]
                               (if (contains? m (:name item)) m (assoc m (:name item) item)))
                             {} matching))]
    (vec (sort-by :name unique))))

(defn read-context-file [workdir path]
  (let [resolved (files/resolve-path workdir path)]
    {:path resolved :content (slurp resolved)}))
