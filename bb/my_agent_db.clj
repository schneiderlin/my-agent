(ns my-agent-db
  (:require [babashka.cli :as cli]
            [babashka.process :as process]
            [clojure.java.io :as io]
            [clojure.string :as str]))

(def options {:data-dir {:coerce :string} :name {:coerce :string}
              :turn {:coerce :long} :limit {:coerce :long} :arg-chars {:coerce :long}
              :full {:coerce :boolean} :all {:coerce :boolean} :help {:coerce :boolean}})

(let [{:keys [args opts]} (cli/parse-args *command-line-args*
                                         {:spec options :restrict (set (keys options))})
      [cmd selector] args]
  (cond
    (or (:help opts) (empty? args))
    (println "bb my-agent:db sessions [N] | session THREAD | rounds THREAD | tools THREAD | schema [NAMESPACE]\nOptions: --data-dir DIR --turn N --limit N --all --name TOOL --arg-chars N --full")

    (or (> (count args) 2) (not (#{"schema" "sessions" "session" "rounds" "tools"} cmd))
        (and (#{"session" "rounds" "tools"} cmd) (str/blank? selector))
        (and (= cmd "sessions") selector (not (nat-int? (parse-long selector))))
        (some neg? (keep opts [:turn :limit :arg-chars])))
    (do (binding [*out* *err*] (println "Invalid query. See bb my-agent:db --help"))
        (System/exit 1))

    :else
    (let [dir (.getCanonicalPath (io/file (or (:data-dir opts) ".runtime/my-agent-desktop/data/local/server")))]
      (process/shell {:dir "projects/my-agent-missionary"}
                     "clojure" "-J--add-opens=java.base/java.nio=ALL-UNNAMED" "-M"
                     "-i" "../../bb/my_agent_evidence.clj" "-i" "../../bb/my_agent_dtlv.clj"
                     "-m" "my-agent-dtlv" (pr-str [dir args opts])))))
