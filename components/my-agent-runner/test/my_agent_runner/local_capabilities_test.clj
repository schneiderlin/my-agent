(ns my-agent-runner.local-capabilities-test
  (:require [babashka.fs :as fs]
            [clojure.string :as str]
            [clojure.test :refer [deftest is run-tests]]
            [jolt.process :as process]
            [my-agent-runner.directories :as directories]
            [my-agent-runner.files :as files]
            [my-agent-runner.local-context :as context]
            [my-agent-runner.processes :as processes]
            [my-agent-runner.tools :as tools]))

(defn- with-dir [f]
  (let [path (fs/create-temp-dir {:prefix "runner-capabilities-"})]
    (try (f (str path)) (finally (fs/delete-tree path)))))

(defn- with-runtime [config f]
  (let [rt (processes/registry config)]
    (try (f rt) (finally (processes/shutdown! rt)))))

(deftest file-operations-and-directory-choices
  (with-dir
    (fn [root]
      (let [workdir (str (fs/create-dirs (fs/path root "repo")))
            path (str (fs/path workdir "data.txt"))
            config-path (str (fs/path root "config/directories.edn"))
            config (directories/open-config config-path)]
        (files/write-file! workdir "data.txt" "alpha\nbbb\nalpha\nlast\n")
        (is (= "bbb\nalpha" (files/read-file workdir "data.txt" {:offset 1 :limit 2})))
        ;; A unique span edits the file and reports counts, never file content.
        (is (= {:status :edited :changed? true :replacements 1}
               (select-keys (files/edit! workdir "data.txt" "bbb" "BBB" false)
                            [:status :changed? :replacements])))
        (is (= "alpha\nBBB\nalpha\nlast\n" (slurp path)))
        ;; A duplicated span fails without writing instead of editing the first match.
        (let [error (try (files/edit! workdir "data.txt" "alpha" "X" false) (catch Exception error error))]
          (is (= :edit-match-count (:code (ex-data error))))
          (is (= 2 (:matches (ex-data error)))))
        (is (= "alpha\nBBB\nalpha\nlast\n" (slurp path)))
        ;; replace_all is the explicit opt-in for every occurrence.
        (is (= {:status :edited :changed? true :replacements 2}
               (select-keys (files/edit! workdir "data.txt" "alpha" "X" true)
                            [:status :changed? :replacements])))
        (is (= "X\nBBB\nX\nlast\n" (slurp path)))
        (is (thrown? Exception (files/edit! workdir "data.txt" "missing" "Y" true)))
        ;; Equal old/new reports no change and does not rewrite the file.
        (is (= {:status :edited :changed? false :replacements 0}
               (select-keys (files/edit! workdir "data.txt" "BBB" "BBB" false)
                            [:status :changed? :replacements])))
        (files/write-file! workdir "../outside" "not sandboxed")
        (is (= "not sandboxed" (files/read-file workdir "../outside" {})))
        (is (= [] (directories/directories config)))
        (directories/add! config workdir)
        (directories/add! config (str workdir "/."))
        (is (= [workdir] (directories/directories (directories/open-config config-path))))
        (directories/remove! config workdir)
        (is (= [] (directories/directories config)))
        (is (fs/exists? path))))))

(deftest context-discovery-and-precedence
  (with-dir
    (fn [root]
      (let [repo (str (fs/create-dirs (fs/path root "repo")))
            home (str (fs/create-dirs (fs/path root "home")))]
        (is (nil? (context/agents-md repo)))
        (spit (str (fs/path repo "AGENTS.md")) "repo instructions")
        (is (= {:path (str (fs/path repo "AGENTS.md")) :content "repo instructions"}
               (context/agents-md repo)))
        (doseq [[base dir body] [[repo ".agents/skills/one" "---\nname: same\ndescription: 'repo choice'\n---\ncontent"]
                                [home ".agents/skills/two" "---\nname: same\ndescription: home choice\n---\ncontent"]
                                [home ".codex/skills/three" "---\nname: another\ndescription: other tool\n---\ncontent"]
                                [repo ".codex/skills/bad" "no frontmatter"]]]
          (fs/create-dirs (fs/path base dir))
          (spit (str (fs/path base dir "SKILL.md")) body))
        (is (= ["another" "same"] (mapv :name (context/available-skills repo home ""))))
        (is (= ["repo choice"] (mapv :description (context/available-skills repo home "CHOICE"))))
        (is (= ["home choice"] (mapv :description (context/available-skills repo home "HOME"))))
        (is (= :repo (:scope (first (context/available-skills repo home "same")))))
        (is (str/includes? (:content (context/read-context-file repo ".agents/skills/one/SKILL.md")) "content"))))))

(deftest shell-cwd-env-stdin-and-concurrent-streams
  (with-dir
    (fn [root]
      (with-runtime {}
        (fn [rt]
          ;; Assert actual cwd, not whether the launcher preserves logical $PWD
          ;; spelling (/var versus /private/var on macOS).
          (let [snapshot (processes/start! rt {:command "printf '%s/%s' \"$(pwd -P)\" \"$RUNNER_TEST\"; cat; printf err >&2; exit 7"
                                                :workdir root :thread-id "t" :env {"RUNNER_TEST" "value"}
                                                :wait-ms 3000})]
            (is (= :failed (:status snapshot)))
            (is (= 7 (:exit-code snapshot)))
            (is (str/includes? (:output snapshot) (str (fs/real-path root) "/value")))
            (is (str/includes? (:output snapshot) "err")))))
      (with-runtime {:running-buffer-bytes 400000 :finished-buffer-bytes 400000}
        (fn [rt]
          (let [snapshot (processes/start! rt
                                          {:command "(head -c 150000 /dev/zero | tr '\\0' A) & head -c 150000 /dev/zero | tr '\\0' B >&2; wait"
                                           :workdir root :thread-id "t" :wait-ms 4000})
                all (processes/read-process rt {:id (:id snapshot) :thread-id "t" :max-bytes 400000 :wait-ms 0})]
            (is (= :completed (:status all)))
            (is (= 150000 (count (filter #{\A} (:output all)))))
            (is (= 150000 (count (filter #{\B} (:output all)))))))))))

(deftest asynchronous-output-is-offset-based-and-owned
  (with-dir
    (fn [root]
      (with-runtime {}
        (fn [rt]
          (let [started (processes/start! rt {:command "printf A; while [ ! -f gate ]; do sleep 0.02; done; printf B; sleep 30"
                                             :workdir root :thread-id "owner" :wait-ms 0})
                read-request {:id (:id started) :thread-id "owner" :offset 0 :wait-ms 1000}
                a (processes/read-process rt read-request)]
            (is (= :running (:status started)))
            (is (= "A" (:output a)))
            (is (= 1 (:next-offset a)))
            (is (= a (processes/read-process rt read-request)))
            (is (thrown? Exception (processes/read-process rt (assoc read-request :thread-id "other"))))
            (is (thrown? Exception (processes/kill! rt {:id (:id started) :thread-id "other"})))
            (spit (str (fs/path root "gate")) "go")
            (let [b (processes/read-process rt (assoc read-request :offset (:next-offset a)))]
              (is (= "B" (:output b)))
              (is (= 2 (:next-offset b))))
            (is (= :killed (:status (processes/kill! rt {:id (:id started) :thread-id "owner" :offset 2}))))))))))

(deftest detached-descendants-and-scoped-shutdown
  (with-dir
    (fn [root]
      (with-runtime {:max-running-per-thread 2}
        (fn [rt]
          (let [a (processes/start! rt {:command "sleep 30 & echo $!; exit 0" :workdir root
                                        :thread-id "t" :turn-id "a" :wait-ms 0})
                output (processes/read-process rt {:id (:id a) :thread-id "t" :wait-ms 1000})
                child (str/trim (:output output))
                b (processes/start! rt {:command "sleep 30" :workdir root :thread-id "t" :turn-id "b" :wait-ms 0})]
            (is (= :running (:status output)))
            (is (re-matches #"[0-9]+" child))
            (is (thrown? Exception (processes/start! rt {:command "true" :workdir root :thread-id "t" :wait-ms 0})))
            (is (= [(:id a)] (mapv :id (processes/stop-work! rt {:thread-id "t" :turn-id "a"}))))
            (let [ps @(process/process ["ps" "-p" child "-o" "stat="] {:out :string :err :string})]
              (is (or (str/blank? (:out ps)) (str/starts-with? (str/trim (:out ps)) "Z"))))
            (is (= :running (:status (processes/read-process rt {:id (:id b) :thread-id "t" :wait-ms 0}))))
            (is (= [(:id b)] (mapv :id (processes/shutdown! rt))))
            (is (thrown? Exception (processes/start! rt {:command "true" :workdir root :thread-id "t"})))))))))

(deftest bounded-utf8-output-and-signal-escalation
  (with-dir
    (fn [root]
      ;; Retention begins inside a 3-byte character, and the read limit also
      ;; lands inside the next character. Neither may return broken UTF-8.
      (with-runtime {:running-buffer-bytes 16 :finished-buffer-bytes 16}
        (fn [rt]
          (let [snapshot (processes/start! rt {:command "printf '一二三四五六七八九十'" :workdir root :thread-id "t" :wait-ms 3000})
                request {:id (:id snapshot) :thread-id "t" :offset 0 :max-bytes 4 :wait-ms 0}
                first-read (processes/read-process rt request)
                next-read (processes/read-process rt (assoc request :offset (:next-offset first-read)))]
            (is (= "六七八九十" (:output snapshot)))
            (is (= 15 (:dropped-before snapshot)))
            (is (= "六" (:output first-read)))
            (is (= "七" (:output next-read)))
            (is (= 18 (:next-offset first-read)))
            (is (= 21 (:next-offset next-read))))))
      (with-runtime {:kill-grace-ms 50}
        (fn [rt]
          (let [snapshot (processes/start! rt {:command "trap '' TERM; printf ready; while :; do sleep 1; done"
                                              :workdir root :thread-id "t" :wait-ms 0})]
            (is (= "ready" (:output (processes/read-process rt {:id (:id snapshot) :thread-id "t" :wait-ms 1000}))))
            (let [killed (processes/kill! rt {:id (:id snapshot) :thread-id "t"})]
              (is (= :killed (:status killed)))
              (is (= :kill (:signal killed))))))))))

(deftest render-media-tool
  (with-dir
    (fn [root]
      (let [workdir (str (fs/create-dirs (fs/path root "poster")))
            execute (fn [tool] (tools/execute! {:workdir workdir :tool tool}))]
        (files/write-file! workdir "poster.html" "<html><body>poster</body></html>")
        (is (= "render_media supports media_kind \"html\" only"
               (:message (execute {:kind :render-media :path "poster.html" :media-kind "image"}))))
        (is (= "render_media requires a .html file path"
               (:message (execute {:kind :render-media :path "poster.png"}))))
        (is (str/includes? (:message (execute {:kind :render-media :path "missing.html"}))
                           "does not exist"))
        (is (= "HTML preview is unavailable on this Runner (requires the desktop host)"
               (:message (execute {:kind :render-media :path "poster.html"}))))
        (try
          (reset! tools/html-snapshot-renderer*
                  (fn [{:keys [png-path]}]
                    (spit png-path "fake-png-bytes")))
          (let [result (execute {:kind :render-media :path "poster.html"
                                 :width 1080 :height 1920 :scale 2.0 :delay-ms 0})]
            (is (= "succeeded" (:kind result)))
            (is (str/includes? (:output result) "1080x1920"))
            (is (str/includes? (:output result) "render-media.png"))
            (is (= "image/png" (get-in result [:image :media_type])))
            (is (= "render-media.png" (get-in result [:image :name])))
            (is (string? (get-in result [:image :data_base64]))))
          (reset! tools/html-snapshot-renderer*
                  (fn [_] (throw (ex-info "native exploded" {}))))
          (let [result (execute {:kind :render-media :path "poster.html"})]
            (is (= "failed" (:kind result)))
            (is (str/includes? (:message result) "native exploded")))
          (finally
            (reset! tools/html-snapshot-renderer* nil)))))))

(defn -main [& _]
  (let [{:keys [fail error]} (run-tests 'my-agent-runner.local-capabilities-test)]
    (shutdown-agents)
    (when (pos? (+ fail error)) (System/exit 1))))
