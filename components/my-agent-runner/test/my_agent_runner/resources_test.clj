(ns my-agent-runner.resources-test
  (:require [babashka.fs :as fs]
            [clojure.test :refer [deftest is run-tests]]
            [my-agent-runner.inbound :as inbound]
            [my-agent-runner.platform :as platform]
            [my-agent-runner.resources :as resources]))

(defn- put! [root path text]
  (let [file (fs/path root path)]
    (fs/create-dirs (fs/parent file))
    (spit (str file) text)))

(deftest runner-snapshot-only-reads-requested-catalog-skill-bodies
  (let [root (fs/create-temp-dir {:prefix "runner-resources-"})
        repo (str (fs/create-dirs (fs/path root "repo")))
        home (str (fs/create-dirs (fs/path root "home")))]
    (try
      (put! repo ".agents/skills/example/SKILL.md" "---\nname: example\ndescription: repo\n---\nRepo instruction")
      (put! home ".agents/skills/example/SKILL.md" "---\nname: example\ndescription: home\n---\nHome instruction")
      (put! repo ".agents/skills/unused/SKILL.md" "---\nname: unused\ndescription: unused\n---\nUnused secret")
      (is (= [] (:skill_files (resources/snapshot repo home {}))))
      (is (= [] (:skill_files (resources/snapshot repo home {:content "/do"}))))
      (is (= [] (:skill_files (resources/snapshot repo home {:content "$example"}))))
      (is (thrown? Exception (resources/snapshot repo home {:paths ["/etc/passwd"]})))
      (let [snapshot (resources/snapshot repo home {:paths [(str (fs/path repo ".agents/skills/example/SKILL.md"))]})]
        (is (= "repo" (:description (first (:skills snapshot)))))
        (is (= [{:path (str (fs/path repo ".agents/skills/example/SKILL.md"))
                 :content "---\nname: example\ndescription: repo\n---\nRepo instruction"}]
               (:skill_files snapshot)))
        (is (= #{:skills :skill_files} (set (keys snapshot)))))
      (let [sent (atom nil)]
        (with-redefs [platform/home-dir (constantly home)]
          (inbound/dispatch! nil #(reset! sent %) {:op :resources :request-id "request" :query {:workdir repo}}))
        (is (= :reply (:op @sent)))
        (is (= "request" (:request-id @sent)))
        (is (= "example" (get-in @sent [:response :skills 0 :display_name])))
        (is (= "repo" (get-in @sent [:response :skills 0 :scope]))))
      (finally (fs/delete-tree root)))))

(defn -main [& _]
  (let [{:keys [fail error]} (run-tests 'my-agent-runner.resources-test)]
    (shutdown-agents)
    (when (pos? (+ fail error)) (System/exit 1))))
