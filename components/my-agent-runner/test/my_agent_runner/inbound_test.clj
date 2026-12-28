(ns my-agent-runner.inbound-test
  (:require [babashka.fs :as fs]
            [clojure.data.json :as json]
            [clojure.java.io :as io]
            [clojure.test :refer [deftest is run-tests]]
            [jolt.http-client :as http]
            [my-agent-runner.inbound :as inbound]
            [my-agent-runner.plugin-install :as install]
            [my-agent-runner.plugins :as plugins]
            [my-agent-runner.runtime :as runtime]
            [my-agent-runner.runtime-test :as fixture]
            [my-agent-runner.update-download :as download]
            [com.zihao.agent-runner-wire.wire :as wire])
  (:import [java.util.zip ZipEntry ZipOutputStream]))

(deftest query-lifetime-and-lost-reply-do-not-own-execution
  (fixture/with-runner
    (fn [root rt]
      (spit (str root "/AGENTS.md") "frozen root")
      (let [replies (atom []) send! #(swap! replies conj (wire/decode (wire/encode %)))
            message (assoc (fixture/call root ["s" 1 1 "tool"] "write_file" {:path "a" :content "once"}) :request-id "execute")]
        (inbound/dispatch! rt send! {:op :context :request-id "context" :query {:workdir root}})
        (is (= "context" (:request-id (first @replies))))
        (is (= "frozen root" (get-in (first @replies) [:response :agents_md :content])))
        (is (empty? (runtime/pending-results rt)))
        (is (thrown? Exception (inbound/dispatch! rt #(throw (ex-info "Disconnected" {:message %})) message)))
        (fixture/completed rt (:key message))
        (spit (str root "/a") "changed")
        (inbound/dispatch! rt send! (assoc message :request-id "new-attempt"))
        (is (= :completed (get-in (last @replies) [:response :state])))
        (is (= "changed" (slurp (str root "/a"))))
        (is (thrown? Exception
                     (inbound/dispatch! rt #(throw (ex-info "ACK reply lost" {:message %}))
                                        {:op :ack :request-id "ack" :key (:key message)})))
        (inbound/dispatch! rt send! {:op :ack :request-id "ack-again" :key (:key message)})
        (is (= {:state :delivered} (:response (last @replies))))
        (is (empty? (runtime/pending-results rt)))
        (inbound/dispatch! rt send! {:op :file-completion :request-id "unsupported" :query {:workdir root}})
        (is (= :rejected (get-in (last @replies) [:response :state])))
        (is (thrown? Exception (inbound/dispatch! rt send! {:kind "execute" :sequence "1"})))))))

(deftest creation-context-reports-only-unambiguous-local-plugin-tools
  (fixture/with-runner
    (fn [root rt]
      (let [ask (fn []
                  (let [reply (atom nil)]
                    (inbound/dispatch! rt #(reset! reply (wire/decode (wire/encode %)))
                                       {:op :context :request-id "context" :query {:workdir root}})
                    (:response @reply)))
            schema {:type "object" :properties {:seconds {:type "integer"}} :required ["seconds"]}
            install (fn [id name entry]
                      (let [dir (fs/path root "plugins" id)]
                        (fs/create-dirs dir)
                        (spit (str (fs/path dir "program")) "not launched by discovery")
                        (spit (str (fs/path dir "plugin.json"))
                              (json/write-str {:id id :version "1.0" :protocol 1 :entry entry
                                               :tools [{:name name :description "Count down" :input_schema schema}]}))))]
        (is (= [] (:plugin_tools (ask))))
        (install "example" "countdown" "program")
        (install "reserved" "bash" "program")
        (install "escape" "escape" "../example/program")
        (is (= [{:plugin_id "example" :name "countdown" :description "Count down" :input_schema schema}]
               (:plugin_tools (ask))))
        (install "duplicate" "countdown" "program")
        (is (= {:state :ok :plugin_tools []} (select-keys (ask) [:state :plugin_tools])))))))

(deftest local-plugin-requires-consent-and-revokes-existing-tool-access
  (fs/with-temp-dir [tmp {}]
    (let [profile (fs/real-path tmp)
          root (fs/path profile "plugins")
          archive (str (fs/path profile "demo.zip"))
          request {:name "hello" :plugin-id "demo" :args {}}
          current #(first (install/local-packages profile))
          approve #(= ["hello"] (:tools %))]
      (with-open [zip (ZipOutputStream. (io/output-stream archive))]
        (doseq [[name text] [["plugin.json" (json/write-str {:id "demo" :protocol 1 :version "1.0.0" :entry "demo.exe"
                                                              :tools [{:name "hello" :description "Hello" :input_schema {:type "object"}}]})]
                             ["demo.exe" "not executed"]]]
          (.putNextEntry zip (ZipEntry. name))
          (.write zip (.getBytes text "UTF-8"))
          (.closeEntry zip)))
      (install/install-local! profile archive (constantly false))
      (is (empty? (plugins/declarations root)))
      (install/install-local! profile archive approve)
      (is (:executable (plugins/launch-request root request)))
      (is (thrown? Exception (install/install-local! profile archive approve)))
      (install/change-local! profile (current) :toggle approve)
      (is (thrown? Exception (plugins/launch-request root request)))
      (install/change-local! profile (current) :toggle (constantly false))
      (is (empty? (plugins/declarations root)))
      (install/change-local! profile (current) :toggle approve)
      (is (:executable (plugins/launch-request root request)))
      (install/change-local! profile (current) :remove approve)
      (is (nil? (current)))
      (is (empty? (plugins/declarations root))))))

(deftest official-install-verifies-before-making-tools-discoverable
  (fixture/with-runner
    (fn [root rt]
      (let [archive (str (fs/path root "package.zip"))
            rt (assoc rt :server "https://official.example")
            rpc (fn [op query]
                  (let [reply (atom nil)]
                    (inbound/dispatch! rt #(reset! reply (:response (wire/decode (wire/encode %))))
                                       {:op op :request-id "rpc" :query query})
                    @reply))
            {:keys [os arch]} (rpc :plugin-status {})
            url (str "/runner-plugins/example-1.0.0-" os "-" arch ".zip")
            executable (if (= "windows" os) "example.exe" "example")
            manifest {:id "example" :version "1.0.0" :protocol 1 :entry executable
                      :tools [{:name "demo_install" :description "Say hello." :input_schema {:type "object"}}]}
            skill "---\nname: testing-example\ndescription: Checks the example.\n---\n仅按需加载"
            pack! (fn [path body]
                    (with-open [zip (ZipOutputStream. (io/output-stream archive))]
                      (doseq [[name text] [["plugin.json" (json/write-str manifest)]
                                           [executable "do not run during install"] [path body]]]
                        (.putNextEntry zip (ZipEntry. name))
                        (.write zip (.getBytes text "UTF-8"))
                        (.closeEntry zip)))
                    {:id "example" :version "1.0.0"
                     :packages [{:os os :arch arch :url url :size (fs/size archive) :sha256 (download/sha256-file archive)}]})
            downloaded (atom [])]
        (with-redefs [http/get (fn [& _] {:status 200 :body (io/input-stream archive)})]
          (doseq [[path body] [["skills/../SKILL.md" skill] ["skills/wrong/SKILL.md" skill]
                               ["skills/testing-example/SKILL.md" (str skill (apply str (repeat 65536 "a")))]]]
            (is (= "plugin_package_invalid" (get-in (rpc :plugin-install (pack! path body)) [:error :code])))))
        (let [release (pack! "skills/testing-example/SKILL.md" skill)]
          (with-redefs [http/get (fn [url opts]
                                   (swap! downloaded conj [url (:follow-redirects opts)])
                                   {:status 200 :body (io/input-stream archive)})]
            (is (= "plugin_package_invalid"
                   (get-in (rpc :plugin-install (assoc-in release [:packages 0 :sha256] (apply str (repeat 64 "0")))) [:error :code])))
            (is (empty? (:installed (rpc :plugin-status {}))))
            (is (empty? (:plugin_tools (rpc :context {:workdir root}))))
            (is (= {:state :ok :plugin {:id "example" :version "1.0.0"}} (rpc :plugin-install release)))
            (is (= ["demo_install"] (mapv :name (:plugin_tools (rpc :context {:workdir root})))))
            (let [query {:workdir root}
                  row #(some (fn [s] (when (= "testing-example" (:name s)) s)) (:skills (rpc % query)))
                  path (:path (row :context))
                  read! #(rpc :resources (assoc query :paths [path]))]
              (is (= "example" (:plugin_id (row :context))))
              (is (= path (:path (row :resources))))
              (is (empty? (:skill_files (rpc :resources query))))
              (is (= [{:path path :content skill}] (:skill_files (read!))))
              (let [dir (fs/create-dirs (fs/path root ".agents/skills/testing-example"))]
                (spit (str (fs/path dir "SKILL.md")) skill)
                (is (= "repo" (:scope (row :context))))
                (is (= "unknown_skill" (get-in (read!) [:error :code])))))
            (is (= [{:id "example" :version "1.0.0"}] (:installed (rpc :plugin-status {}))))
            (is (= :ok (:state (rpc :plugin-install release))))
            (is (= (repeat 2 [(str "https://official.example" url) false]) @downloaded))))))))

(defn -main [& _]
  (let [{:keys [fail error]} (run-tests 'my-agent-runner.inbound-test)]
    (shutdown-agents) (when (pos? (+ fail error)) (System/exit 1))))
