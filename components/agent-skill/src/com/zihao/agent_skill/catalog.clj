(ns com.zihao.agent-skill.catalog
  "Server-owned skill packages: `<root>/<package>/SKILL.md` plus an optional
   non-recursive `references/` directory of text files.

   These packages belong to the Server. They never ship to a Runner and no
   Runner filesystem tool can read them, so the only way their content reaches
   the model is the Server-side `load_skill` capability in
   `com.zihao.agent-skill.load`.

   `catalog` is a fresh filesystem scan; the host decides when to freeze the
   rows for an execution (see `docs/decisions/my-agent-server-skills.md`)."
  (:require [clojure.java.io :as io]
            [clojure.string :as str]
            [com.zihao.cell.interface :as cell :refer [hint]]))

(def load-skill-tool "load_skill")

(def server-scope "server")
(def server-source "server-skills")

(def skill-file "SKILL.md")
(def references-dir "references")

(defn valid-package?
  "Package names come from a directory listing, so a value with a separator can
   only come from tampered persisted config. Loading rejects those instead of
   resolving a path outside the catalog root."
  [package]
  (and (string? package)
       (not (str/blank? package))
       (not (contains? #{"." ".."} package))
       (not (str/includes? package "/"))
       (not (str/includes? package "\\"))))

(defn- scalar [text]
  (let [value (str/trim (str text))]
    (if (and (>= (count value) 2)
             (or (and (str/starts-with? value "\"") (str/ends-with? value "\""))
                 (and (str/starts-with? value "'") (str/ends-with? value "'"))))
      (subs value 1 (dec (count value)))
      value)))

(defn header
  "The `name`/`description` scalars a SKILL.md declares, or nil when the text
   does not open with frontmatter.

   This is deliberately the same scalar subset the Runner's discovery reads
   (`my-agent-runner.local-context`): the first `name:`/`description:` wins,
   surrounding quotes are stripped, and everything after the closing fence is
   body. One package has to describe itself identically on both sides. The one
   addition is that a blank `name` is not a usable catalog row, because the
   model addresses a Server skill by that name."
  [body]
  (when (string? body)
    (let [lines (str/split-lines body)]
      (when (= "---" (some-> (first lines) str/trim))
        (let [fields (reduce (fn [m line]
                               (if-let [[_ key value] (re-matches #"\s*(name|description):\s*(.*)" line)]
                                 (if (contains? m key) m (assoc m key (scalar value)))
                                 m))
                             {}
                             (take-while #(not= "---" (str/trim %)) (rest lines)))
              name (get fields "name")]
          (when (and (not (str/blank? (str name))) (contains? fields "description"))
            {:name name :description (get fields "description")}))))))

(defn- read-text [file]
  (try (when (.isFile file) (slurp file)) (catch Exception _ nil)))

(def server-row
  [:map [:name :string] [:description :string] [:package :string]
   [:scope [:= server-scope]] [:source [:= server-source]]])

(def inspect-package
  {:id :inspect-package
   :doc "只返回可供模型发现的服务端技能元数据。包名无效、文件不可读或头部不完整时返回 nil。"
   :schema {:input :string :output [:maybe server-row]}
   :requires [:read-skill]
   :impl (fn [{:keys [read-skill]} package]
           (when (valid-package? package)
             (when-let [metadata (header (read-skill package))]
               (assoc metadata :package package :scope server-scope :source server-source))))})

(defn- first-per-name [rows]
  (loop [[row & more] rows seen #{} result []]
    (cond
      (nil? row) result
      (contains? seen (:name row)) (recur more seen result)
      :else (recur more (conj seen (:name row)) (conj result row)))))

(def server-catalog
  {:id :server-catalog
   :doc "从候选包名生成服务端技能目录，按包名排序，每个技能名只对应一个可加载的包。"
   :schema {:input [:vector :string] :output [:vector server-row]}
   :impl (fn [{:keys [call]} packages]
           (let [rows (hint "按包名顺序检查，跳过不可用的包。"
                        (into [] (keep #(call % inspect-package %)) (sort packages)))]
             (hint "技能同名时保留第一个可用的包。"
               (first-per-name rows))))})

(defn- root-dir
  "The root may arrive as a string path (the product host) or a `java.io.File`
   (tests, callers that already resolved it); anything blank is no root at all,
   never the process working directory."
  [root]
  (cond
    (instance? java.io.File root) root
    (and (string? root) (not (str/blank? root))) (io/file root)
    :else nil))

(defn catalog
  "Rows for every readable package under `root`, ordered by package directory
   name. Duplicate frontmatter names keep the first package in that order.

   The root is administrator-managed filesystem content, so a package that
   cannot be read, has no `SKILL.md`, or lacks a usable header is skipped and
   never fatal. An absent, blank, or empty root is exactly the feature being
   absent."
  [root]
  (let [^java.io.File dir (root-dir root)
        packages (vec (for [^java.io.File entry (some-> dir .listFiles)
                            :when (.isDirectory entry)]
                        (.getName entry)))]
    (cell/invoke server-catalog {:read-skill #(read-text (io/file dir % skill-file))} packages)))

(defn merge-catalog
  "Runner rows in their reported order, then Server rows.

   A Server row whose frontmatter name collides with any Runner row is dropped
   whole. One name has to resolve to one loading path, and the Runner row is the
   one whose package the model can read through Runner tools."
  [runner-rows server-rows]
  (let [runner (vec (or runner-rows []))
        taken (into #{} (keep :name) runner)]
    (into runner (remove #(contains? taken (:name %))) (or server-rows []))))

(defn server-rows
  "The frozen Server rows of one Session config."
  [config]
  (filterv #(= server-scope (:scope %)) (get-in config [:creation-context :skills])))
