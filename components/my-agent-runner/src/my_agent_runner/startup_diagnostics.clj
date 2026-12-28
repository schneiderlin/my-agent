(ns my-agent-runner.startup-diagnostics
  "Stable, non-secret startup failures that customers can copy to support."
  (:require [clojure.string :as str]
            [my-agent-runner.logging :as log])
  (:import [java.time Instant]
           [java.util UUID]))

(defn- diagnostic-id []
  (let [value (-> (UUID/randomUUID) str (subs 0 8) str/upper-case)]
    (str (subs value 0 4) "-" (subs value 4))))

(defn- error-definition
  [stage error]
  (let [{:keys [code]} (ex-data error)]
    (cond
      (and (= stage :acquire-instance-lock) (= code :locked))
      {:code "RUN-101"
       :kind :instance-active
       :title "Runner is already open"
       :detail "We found another Runner process but could not bring its window forward. Try again, or exit this window and open Runner from the system tray or Dock."}

      (= stage :acquire-instance-lock)
      {:code "RUN-102"
       :kind :lock-access
       :title "Runner could not access its startup lock"
       :detail "The system blocked access to Runner's local startup directory. Try again. If the problem continues, copy the diagnosis for support."}

      (= stage :local-server)
      {:code "RUN-401"
       :kind :local-server
       :title "Local workspace unavailable"
       :detail "Desktop could not keep the local Server connected. Wait for running tools to finish, then retry or copy the diagnosis for support."}

      (= stage :read-credentials)
      {:code "RUN-201"
       :kind :credentials
       :title "Saved sign-in information could not be read"
       :detail "Runner could not safely read its local sign-in information. No account information has been changed."}

      (or (= stage :open-execution-ledger) (= code :execution-storage))
      {:code "RUN-302"
       :kind :execution-storage
       :title "Local Runner data could not be opened"
       :detail "Runner could not open its local execution record. Your folders and files have not been changed."}

      (or (= stage :prepare-runtime-data) (= code :runtime-data))
      {:code "RUN-301"
       :kind :runtime-data
       :title "Runner could not access its local data"
       :detail "Runner could not prepare its local working data. Your folders and files have not been changed."}

      :else
      {:code "RUN-900"
       :kind :unknown
       :title "Runner could not start"
       :detail "An unexpected local startup problem occurred. Try again, or copy the diagnosis for support."})))

(defn failure
  [stage error version]
  (merge (error-definition stage error)
         {:stage (name stage)
          :diagnostic-id (diagnostic-id)
          :timestamp (str (Instant/now))
          :version version
          :platform (str (System/getProperty "os.name") " "
                         (System/getProperty "os.version") " "
                         (System/getProperty "os.arch"))}
         (when-let [win32 (:win32 (ex-data error))]
           {:system-error (str "Win32 " win32)})))

(defn report
  [{:keys [code stage diagnostic-id timestamp version platform system-error]}]
  (str/join
   "\n"
   (cond-> ["My Agent Runner startup diagnosis"
            (str "Error code: " code)
            (str "Startup step: " stage)
            (str "Version: " version)
            (str "System: " platform)
            (str "Time: " timestamp)]
     system-error (conj (str "System error: " system-error))
     true (conj (str "Reference: " diagnostic-id)))))

(defn log!
  "Write bounded diagnostic metadata and stack frames without exception messages,
   paths, tokens, account data, or file contents."
  [diagnostic error]
  (log/log! :startup-failed
            (cond-> (assoc (select-keys diagnostic [:code :kind :stage :diagnostic-id])
                           :exception-class (.getName (class error))
                           :stack (mapv (fn [^StackTraceElement frame]
                                          {:class (.getClassName frame)
                                           :method (.getMethodName frame)
                                           :file (.getFileName frame)
                                           :line (.getLineNumber frame)})
                                        (take 24 (.getStackTrace error))))
              (or (keyword? (:code (ex-data error)))
                  (number? (:code (ex-data error))))
              (assoc :exception-code (:code (ex-data error))))))
