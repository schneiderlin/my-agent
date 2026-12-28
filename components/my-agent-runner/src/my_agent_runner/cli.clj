(ns my-agent-runner.cli
  "Runner lifecycle, device login and local directory configuration."
  (:require [babashka.fs :as fs]
            [my-agent-runner.credentials :as credentials]
            [my-agent-runner.directories :as directories]
            [my-agent-runner.locks :as locks]
            [my-agent-runner.logging :as log]
            [my-agent-runner.mcp-bridge :as mcp-bridge]
            [my-agent-runner.platform :as platform]
            [my-agent-runner.runtime :as runtime]
            [my-agent-runner.transport :as transport]))

(defn install-shutdown-hook!
  "Orderly Jolt exit cleanup. Windows console events may bypass this hook."
  ([rt] (install-shutdown-hook! rt nil))
  ([rt connection]
   (let [hook (Thread. (fn []
                         (when connection (transport/stop! connection))
                         (runtime/stop! rt)))]
     (.addShutdownHook (Runtime/getRuntime) hook)
     hook)))

(defn- options [args]
  (loop [args args opts {:data-dir (str (fs/path (platform/home-dir) ".my-agent-runner"))}
         positional []]
    (if-let [arg (first args)]
      (if-let [key ({"--data-dir" :data-dir "--server" :server
                     "--log-level" :log-level} arg)]
        (if-let [value (second args)]
          (recur (nnext args) (assoc opts key value) positional)
          (throw (ex-info "Option requires a value" {:code :option :option arg})))
        (recur (next args) opts (conj positional arg)))
      [opts positional])))

(defn- user-error-message [error]
  (when (contains? #{:usage :option :log-level :invalid-server}
                   (:code (ex-data error)))
    (ex-message error)))

(defn -main [& args]
  (if (= ["--mcp-shim"] args)
    (mcp-bridge/run-stdio!)
    (do
      (try
    (let [[opts command] (options args)
          _ (when-let [level (:log-level opts)] (log/set-level! level))
          config (directories/open-config (str (fs/path (:data-dir opts) "directories.edn")))]
      (cond
        (= ["run"] command)
        ;; Lock before authorization too: a second run must not register a new
        ;; identity or overwrite credentials while the first owns this user.
        (let [lock (locks/acquire! (locks/runner-lock-path) false)
              identity (try (credentials/ensure-login! opts)
                            (catch Throwable error (locks/release! lock) (throw error)))
              rt (runtime/start! (assoc opts
                                        :server (:server identity)
                                        :runner-id (:runner_id identity)
                                        :device-name (platform/device-name)
                                        :process-lock lock))
              connection (transport/start! rt identity)]
          (try (install-shutdown-hook! rt connection)
               (catch Throwable error (runtime/stop! rt) (throw error)))
          @(promise))

        (= ["login"] command)
        (credentials/login! opts)

        (= ["directories" "list"] command)
        (prn (directories/directories config))

        (and (= 3 (count command)) (= "directories" (first command))
             (contains? #{"add" "remove"} (second command)))
        (prn ((if (= "add" (second command)) directories/add! directories/remove!) config (nth command 2)))

        :else (throw (ex-info "Usage: run|login --server URL [--data-dir DIR] [--log-level standard|detailed] | directories list|add PATH|remove PATH [--data-dir DIR]" {:code :usage}))))
    (catch Exception error
      (log/log! :runner-error (assoc (log/error-fields error) :stage :cli))
      (when-let [message (user-error-message error)]
        (binding [*out* *err*]
          (println message)))
      (System/exit 1)))
      (shutdown-agents))))
