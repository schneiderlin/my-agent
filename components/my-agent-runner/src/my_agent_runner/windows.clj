(ns my-agent-runner.windows
  "Win32 x64 handles. Shells are suspended until assigned to a kill-on-close job."
  (:require [clojure.string :as str]
            [jolt.ffi :as ffi]
            [my-agent-runner.platform :as platform]
            [my-agent-runner.shell :as shell]
            [my-agent-runner.tool-env :as tool-env]))

(when platform/windows?
  (ffi/load-library "kernel32.dll")
  (ffi/load-library "advapi32.dll"))

(ffi/defcfn create-file "CreateFileW" [:pointer :uint32 :uint32 :pointer :uint32 :uint32 :pointer] :pointer {:capture-native-error true})
(ffi/defcfn close-handle "CloseHandle" [:pointer] :int)
(ffi/defcfn lock-file "LockFileEx" [:pointer :uint32 :uint32 :uint32 :uint32 :pointer] :int {:blocking true :capture-native-error true})
(ffi/defcfn create-job "CreateJobObjectW" [:pointer :pointer] :pointer {:capture-native-error true})
(ffi/defcfn set-job "SetInformationJobObject" [:pointer :int :pointer :uint32] :int {:capture-native-error true})
(ffi/defcfn query-job "QueryInformationJobObject" [:pointer :int :pointer :uint32 :pointer] :int {:capture-native-error true})
(ffi/defcfn assign-job "AssignProcessToJobObject" [:pointer :pointer] :int {:capture-native-error true})
(ffi/defcfn open-process "OpenProcess" [:uint32 :int :uint32] :pointer {:capture-native-error true})
(ffi/defcfn terminate-job "TerminateJobObject" [:pointer :uint32] :int {:capture-native-error true})
(ffi/defcfn terminate-process "TerminateProcess" [:pointer :uint32] :int)
(ffi/defcfn resume-thread "ResumeThread" [:pointer] :uint32 {:capture-native-error true})
(ffi/defcfn create-process "CreateProcessW" [:pointer :pointer :pointer :pointer :int :uint32 :pointer :pointer :pointer :pointer] :int {:capture-native-error true})
(ffi/defcfn create-pipe "CreatePipe" [:pointer :pointer :pointer :uint32] :int {:capture-native-error true})
(ffi/defcfn handle-info "SetHandleInformation" [:pointer :uint32 :uint32] :int {:capture-native-error true})
(ffi/defcfn read-file "ReadFile" [:pointer :pointer :uint32 :pointer :pointer] :int {:blocking true :capture-native-error true})
(ffi/defcfn write-file "WriteFile" [:pointer :pointer :uint32 :pointer :pointer] :int {:blocking true :capture-native-error true})
(ffi/defcfn wait-handle "WaitForSingleObject" [:pointer :uint32] :uint32 {:blocking true :capture-native-error true})
(ffi/defcfn wait-any "WaitForMultipleObjects" [:uint32 :pointer :int :uint32] :uint32 {:blocking true :capture-native-error true})
(ffi/defcfn create-event "CreateEventW" [:pointer :int :int :pointer] :pointer {:capture-native-error true})
(ffi/defcfn open-event "OpenEventW" [:uint32 :int :pointer] :pointer {:capture-native-error true})
(ffi/defcfn set-event "SetEvent" [:pointer] :int {:capture-native-error true})
(ffi/defcfn exit-code "GetExitCodeProcess" [:pointer :pointer] :int {:capture-native-error true})
(ffi/defcfn init-attributes "InitializeProcThreadAttributeList" [:pointer :uint32 :uint32 :pointer] :int {:capture-native-error true})
(ffi/defcfn update-attributes "UpdateProcThreadAttribute" [:pointer :uint32 :uptr :pointer :size_t :pointer :pointer] :int {:capture-native-error true})
(ffi/defcfn delete-attributes "DeleteProcThreadAttributeList" [:pointer] :void)
(ffi/defcfn parse-security "ConvertStringSecurityDescriptorToSecurityDescriptorW" [:pointer :uint32 :pointer :pointer] :int {:capture-native-error true})
(ffi/defcfn set-security "SetFileSecurityW" [:pointer :uint32 :pointer] :int {:capture-native-error true})
(ffi/defcfn local-free "LocalFree" [:pointer] :pointer)
(ffi/defcfn immediate-exit! "ExitProcess" [:uint32] :void)
(ffi/defcfn current-process-id "GetCurrentProcessId" [] :uint32)

(defn- checked [[value error] operation]
  (when (or (zero? value) (= -1 value) (= 4294967295 value) (= 18446744073709551615N value))
    (throw (ex-info (str operation " failed (Win32 " error ")") {:win32 error})))
  value)

(defn- wide [arena s]
  (let [bytes (.getBytes (str s "\u0000") "UTF-16LE")
        p (ffi/alloc arena (alength bytes))]
    (ffi/write-array p bytes)
    p))

(ffi/defcfn file-attributes "GetFileAttributesW" [:pointer] :uint32 {:capture-native-error true})

(defn reparse-point? [path]
  (with-open [a (ffi/confined-arena)]
    (let [[attrs error] (file-attributes (wide a path))]
      (when (or (= -1 attrs) (= 4294967295 attrs))
        (throw (ex-info "Cannot inspect workspace entry" {:win32 error})))
      (bit-test attrs 10))))

(defn- signal-update! [id suffix]
  (with-open [a (ffi/confined-arena)]
    (let [event (checked (open-event 2 0 (wide a (str "Local\\MyAgent-" id suffix))) "Open update event")]
      (try (checked (set-event event) "Signal update event")
           (finally (close-handle event))))))

(defn update-started! []
  (when-let [id (System/getenv "MY_AGENT_UPDATE_START")]
    ;; The helper may have timed out. Never turn a late startup into a failure.
    (when (re-matches #"[a-f0-9]{32}" id)
      (try (signal-update! id "-started") (catch Exception _ nil)))))

(defn start-update-helper! [powershell script directory payload workdir]
  (with-open [a (ffi/confined-arena)]
    (let [id (str (random-uuid)) si (ffi/alloc a 112) pi (ffi/alloc a 24)
          handles (ffi/alloc a 16)
          command (str "\"" powershell "\" -NoProfile -NonInteractive -ExecutionPolicy Bypass -File "
                       (str/join " " (map #(str "\"" % "\"") [script (current-process-id) directory payload]))
                       " -Handoff " id)
          ready (checked (create-event 0 1 0 (wide a (str "Local\\MyAgent-" id "-ready"))) "Create update event")]
      (try
        (ffi/write si :uint32 112)
        ;; CREATE_NO_WINDOW, no inherited handles, and no Runner-owned job.
        (checked (create-process (wide a powershell) (wide a command) 0 0 0 0x08000000
                                 0 (wide a workdir) si pi) "Start update helper")
        (close-handle (ffi/read pi :pointer 8))
        (let [helper (ffi/read pi :pointer)]
          (try
            (ffi/write handles :pointer helper)
            (ffi/write handles :pointer ready 8)
            ;; Prefer helper exit over simultaneous readiness. Without commit a
            ;; late helper cannot install when the user eventually closes us.
            (case (first (wait-any 2 handles 0 30000))
              1 (signal-update! id "-commit")
              258 (throw (ex-info "Update helper timed out" {:code :handoff-timeout}))
              (throw (ex-info "Update helper did not prepare" {:code :handoff-failed})))
            (finally (close-handle helper))))
        (finally (close-handle ready))))))

(defn acquire-lock! [path blocking?]
  (with-open [a (ffi/confined-arena)]
    (let [h (checked (create-file (wide a path) 0xC0000000 3 0 4 0 0) "Open lock")]
      (try
        ;; NULL SECURITY_ATTRIBUTES: non-inheritable; no FILE_SHARE_DELETE.
        (let [[ok error] (lock-file h (if blocking? 2 3) 0 1 0 (ffi/alloc a 32))]
          (when (zero? ok)
            (throw (ex-info (if (= error 33) "Runner is already running" "Cannot acquire Runner lock")
                            {:code (if (= error 33) :locked :lock-error) :win32 error}))))
        h
        (catch Throwable error (close-handle h) (throw error))))))

(defn secure-path!
  "Protected owner-only DACL, inherited by newly created children. Not encryption."
  [path directory?]
  (with-open [a (ffi/confined-arena)]
    (let [descriptor (ffi/alloc a 8)
          sddl (str "D:P(A;" (when directory? "OICI") ";FA;;;OW)")]
      (checked (parse-security (wide a sddl) 1 descriptor 0) "Create credential DACL")
      (let [p (ffi/read descriptor :pointer)]
        (try (checked (set-security (wide a (str path)) 0x80000004 p) "Protect credential path")
             (finally (local-free p)))))))

(defn active-count [{:keys [job]}]
  (with-open [a (ffi/confined-arena)]
    (let [info (ffi/alloc a 48)]
      (checked (query-job job 1 info 48 0) "Query job")
      (ffi/read info :uint32 40))))

(defn kill! [{:keys [job]}]
  (checked (terminate-job job 1) "Terminate job"))

(defn wait! [{:keys [process]}]
  (let [[result error] (wait-handle process 0xFFFFFFFF)]
    (when-not (zero? result) (throw (ex-info "Wait for shell failed" {:win32 error}))))
  (with-open [a (ffi/confined-arena)]
    (let [code (ffi/alloc a 4)]
      (checked (exit-code process code) "Read shell exit code")
      (ffi/read code :uint32))))

(defn pump! [{:keys [output]} append]
  (try
    (with-open [a (ffi/confined-arena)]
      (let [buffer (ffi/alloc a 8192) count-ptr (ffi/alloc a 4)]
        (loop []
          (let [[ok error] (read-file output buffer 8192 count-ptr 0)]
            (cond
              (not (zero? ok)) (let [n (ffi/read count-ptr :uint32)]
                                (when (pos? n) (append (ffi/read-array buffer n) n) (recur)))
              (= error 109) nil ; ERROR_BROKEN_PIPE: all job writers closed
              :else (throw (ex-info "Read shell output failed" {:win32 error})))))))
    (finally (close-handle output))))

(defn close! [{:keys [job process]}]
  (close-handle process)
  (close-handle job))

(defn send-input! [{:keys [input-writer]} text]
  (try
    (with-open [a (ffi/confined-arena)]
      (let [bytes (.getBytes text "UTF-8")
            n (alength bytes)
            data (ffi/alloc a (max 1 n))
            written (ffi/alloc a 4)]
        (when (pos? n)
          (ffi/write-array data bytes)
          (checked (write-file input-writer data n written 0) "Write process input")
          (when-not (= n (ffi/read written :uint32))
            (throw (ex-info "Incomplete process input" {}))))))
    (finally (close-handle input-writer))))

(defn- environment [env]
  ;; The shell receives an already effective environment; do not merge host
  ;; values a second time and resurrect values deliberately replaced by mise.
  (let [entries (tool-env/merge-env true env)]
    (str (str/join "\u0000" (map (fn [[k v]] (str k "=" v)) entries)) "\u0000")))

(defn- kill-on-close-job! []
  (let [job (checked (create-job 0 0) "Create job")]
    (try
      (with-open [arena (ffi/confined-arena)]
        (let [limits (ffi/alloc arena 144)]
          (ffi/write limits :uint32 0x2000 16)
          (checked (set-job job 9 limits 144) "Set kill-on-close")))
      job
      (catch Throwable error (close-handle job) (throw error)))))

(defn own-server! [child]
  ;; The Server waits for `start` on stdin before opening the data directory.
  ;; Assign only that process, never Desktop or its unrelated Runner tools.
  (let [job (kill-on-close-job!)]
    (try
      (let [handle (checked (open-process 0x101 0 (.pid child)) "Open Server process")]
        (try
          (when-not (.isAlive child) (throw (ex-info "Server already stopped" {})))
          (checked (assign-job job handle) "Assign Server to job")
          (finally (close-handle handle))))
      job
      (catch Throwable error (close-handle job) (throw error)))))

(defn- launch-owned! [{:keys [command executable workdir env shell-family]}]
  (when-not (= "amd64" (System/getProperty "os.arch"))
    (throw (ex-info "Windows Runner currently requires x64" {})))
  (let [selected (when-not executable
                   (shell/windows-shell (or shell-family (System/getenv "MY_AGENT_RUNNER_SHELL"))))
        owned (atom [])
        keep! (fn [h] (swap! owned conj h) h)]
    (try
      (with-open [a (ffi/confined-arena)]
        (let [job (keep! (kill-on-close-job!))
              security (ffi/alloc a 24)
              read-ptr (ffi/alloc a 8) write-ptr (ffi/alloc a 8)
              si (ffi/alloc a 112) pi (ffi/alloc a 24)
              attr-size (ffi/alloc a 8)]
          (ffi/write security :uint32 24)
          (ffi/write security :int 1 16)
          (checked (create-pipe read-ptr write-ptr security 0) "Create output pipe")
          (let [output (keep! (ffi/read read-ptr :pointer))
                writer (keep! (ffi/read write-ptr :pointer))
                [input input-writer] (if executable
                                       (do (checked (create-pipe read-ptr write-ptr security 0) "Create input pipe")
                                           [(keep! (ffi/read read-ptr :pointer)) (keep! (ffi/read write-ptr :pointer))])
                                       [(keep! (checked (create-file (wide a "NUL") 0x80000000 3 security 3 0 0) "Open stdin"))])
                stderr (when executable
                         (keep! (checked (create-file (wide a "NUL") 0x40000000 3 security 3 0 0) "Open stderr")))
                child-handles (cond-> [input writer] stderr (conj stderr))
                handle-bytes (* 8 (count child-handles))]
            (checked (handle-info output 1 0) "Prevent pipe inheritance")
            (when input-writer (checked (handle-info input-writer 1 0) "Prevent input writer inheritance"))
            (init-attributes 0 1 0 attr-size)
            (let [attributes (ffi/alloc a (ffi/read attr-size :size_t))
                  handles (ffi/alloc a handle-bytes)]
              (checked (init-attributes attributes 1 0 attr-size) "Initialize handle list")
              (try
                (doseq [[i handle] (map-indexed vector child-handles)]
                  (ffi/write handles :pointer handle (* i 8)))
                (checked (update-attributes attributes 0 0x20002 handles handle-bytes 0 0) "Set child handle list")
                (ffi/write si :uint32 112)
                (ffi/write si :uint32 0x100 60)
                (ffi/write si :pointer input 80)
                (ffi/write si :pointer writer 88)
                (ffi/write si :pointer (or stderr writer) 96)
                (ffi/write si :pointer attributes 104)
                ;; EXTENDED_STARTUPINFO_PRESENT | CREATE_UNICODE_ENVIRONMENT |
                ;; CREATE_NO_WINDOW | CREATE_SUSPENDED. No breakaway permission.
                (checked (create-process (wide a (or executable (:path selected)))
                                         (wide a (if executable (str "\"" executable "\"")
                                                     (shell/windows-command-line selected command)))
                                         0 0 1 0x08080404 (wide a (environment env))
                                         (wide a workdir) si pi) "Create suspended shell")
                (let [p (keep! (ffi/read pi :pointer))
                      thread (keep! (ffi/read pi :pointer 8))]
                  (try
                    (checked (assign-job job p) "Assign shell to job")
                    ;; ResumeThread succeeds with a previous suspend count of 1.
                    (checked (resume-thread thread) "Resume shell")
                    (catch Throwable error (terminate-process p 1) (throw error)))
                  (doseq [h (conj child-handles thread)] (close-handle h))
                  (reset! owned [])
                  {:job job :process p :output output :input-writer input-writer :pid (ffi/read pi :uint32 16)
                   :shell selected})
                (finally (delete-attributes attributes)))))))
      (catch Throwable error
        (doseq [h (reverse @owned)] (close-handle h))
        (throw error)))))

(defn launch! [request]
  (locking platform/process-launch-lock (launch-owned! request)))
