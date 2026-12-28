(ns agent.kernel (:require [my-agent-runner.kernel.bridge :as bridge]))
(defn info [] (select-keys @bridge/config [:kernel-id :generation :workdir :jolt-version :interface-version]))
(defn request-restart! [] (bridge/restart!))
(defn api []
  {:files '{agent.files/edit! {:path "file" :old-str "exact unique text" :new-str "replacement"}}
   :process '{agent.process/start! {:command "command" :dir "optional directory" :env {"NAME" "value"}}
              agent.process/status {:id "process id"}
              agent.process/read-output {:id "process id" :offset 0 :max-bytes 4096}
              agent.process/wait! {:id "process id" :timeout-ms 10000}
              agent.process/kill! {:id "process id"}}
   :media '{agent.media/show-image! {:path "image path"}
            agent.media/render! {:path "html path" :media-kind "html" :width 1200 :height 800}}
   :web '{agent.web/search {:query "query" :count 5}
          agent.web/fetch {:url "https://example.com"}}
   :skills '{agent.skills/load {:name "skill-name" :file "optional reference path"}}
   :compact '{agent.compact/status []
              agent.compact/request! {:instructions "optional summary guidance; takes effect after this Turn"}}
   :rlm '{agent.rlm/spawn! {:name "child-name" :task "explicit task" :context "explicit context"}
          agent.rlm/send! {:agent_id "recipient agent id" :message "result or blocker"}
          agent.rlm/peers {:limit 10}
          agent.rlm/list {:limit 10}
          agent.rlm/status {:agent_id "agent id"}
          agent.rlm/history {:agent_id "agent id" :limit 10}
          agent.rlm/receipt {:message_id "message id"}
          agent.rlm/stop! {:agent_id "direct child id"}
          agent.rlm/close! {:agent_id "direct child id"}
          agent.rlm/continue! {:agent_id "direct child id"}
          agent.rlm/retry! {:agent_id "direct child id"}}
   :rlm-guidance "Retain the child handle returned by spawn!; use its :agent_id for later calls. Pass only explicit task/context: no history fork or shared kernel variables. After delegation end the Turn to yield work capacity; do not loop or wait for a child. Children must explicitly send! results/blockers to the parent from peers; completion alone does not wake the parent. Discovery/history use bounded pages with :limit and optional :cursor. Spawn/send return durable admission, not task completion/read receipt. Query status/history/receipt as snapshots, without waking. Continue unblocks pending work without retrying failure; Retry explicitly retries the failed Turn and may repeat side effects. On a catchable unknown transport outcome, retain :operation_id from (ex-data error), then query (agent.rlm/receipt {:operation_id id}) in a later cell. Receipt absence is not proof of non-execution; do not rerun spawn/send or mint a fresh request to find out."
   :kernel '(agent.kernel/info agent.kernel/api agent.kernel/request-restart!)
   :bundled '(clojure.edn clojure.string clojure.set clojure.java.io clojure.walk clojure.pprint babashka.fs)
   :state "Use let for temporary data; def only for cross-cell values. Inspect names with (keys (ns-interns 'agent.user)); replace roots or ns-unmap unneeded names after saving summaries or ordinary files. Other references can retain data; unbinding does not promise lower RSS. Restart discards this process, not Runner commands/files."})
