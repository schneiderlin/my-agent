(ns my-agent-runner.shell
  "Shell selection is local configuration, not command-language translation."
  (:require [babashka.fs :as fs]
            [clojure.string :as str]))

(defn select-windows
  "Explicit selection fails closed; automatic selection prefers PowerShell 7.
   which is injectable so fallback can be checked without altering host PATH."
  [requested which]
  (when (and requested (not (contains? #{"pwsh" "powershell" "cmd"} requested)))
    (throw (ex-info "MY_AGENT_RUNNER_SHELL must be pwsh, powershell, or cmd" {})))
  (or (some (fn [family]
              (when-let [path (which family)] {:family family :path (str path)}))
            (if requested [requested] ["pwsh" "powershell" "cmd"]))
      (throw (ex-info (str "Windows shell not installed: " (or requested "pwsh, powershell, cmd"))
                      {:code :missing-tool}))))

(defn windows-shell [requested]
  (select-windows requested
                  (fn [family]
                    (or (fs/which (str family ".exe"))
                        ;; Windows PowerShell/cmd need not be on a reduced PATH.
                        (let [root (System/getenv "SystemRoot")
                              path (when root (fs/path root "System32"
                                                       (if (= family "powershell")
                                                         "WindowsPowerShell/v1.0/powershell.exe"
                                                         (str family ".exe"))))]
                          (when (and path (fs/regular-file? path)) path))))))

(defn windows-command-line [{:keys [family path]} command]
  (when (or (str/includes? path "\"") (str/includes? command "\u0000"))
    (throw (ex-info "Invalid shell path or command" {})))
  (if (= family "cmd")
    ;; cmd's /s quoting is not CRT argv quoting. The outer pair is removed by cmd.
    (str "\"" path "\" /d /s /c \"chcp 65001>nul & " command "\"")
    (let [script (str "$ErrorActionPreference='Stop'; $ProgressPreference='SilentlyContinue'; "
                      "[Console]::OutputEncoding=[System.Text.UTF8Encoding]::new($false); "
                      "$OutputEncoding=[Console]::OutputEncoding; $global:LASTEXITCODE=0; try { & {\n"
                      command "\n}; if (-not $?) { exit 1 }; exit $LASTEXITCODE "
                      "} catch { [Console]::Error.WriteLine($_.ToString()); exit 1 }")
          encoded (.encodeToString (java.util.Base64/getEncoder) (.getBytes script "UTF-16LE"))]
      (str "\"" path "\" -NoLogo -NoProfile -NonInteractive -ExecutionPolicy Bypass -EncodedCommand " encoded))))

(defn windows-instructions [selected]
  (str "Runner OS: Windows. The bash tool runs the selected Windows shell, not Bash. "
       "Commands execute in " (:family selected) " (" (:path selected) "). "
       (if (= "cmd" (:family selected))
         "Use cmd.exe syntax (%VAR%, &, &&); code page 65001, AutoRun disabled. No PowerShell or POSIX syntax translation."
         "Use PowerShell syntax ($env:VAR, ;); no profile, noninteractive, UTF-8 output, terminating errors fail the call. " )
       " Stdin is closed. Each call starts a fresh shell. Waiting/status does not kill work; explicit kill forcibly terminates the whole Windows Job Object."))
