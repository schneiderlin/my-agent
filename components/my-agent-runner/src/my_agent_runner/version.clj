(ns my-agent-runner.version
  "Single source of the shipped My Agent Runner version.

  Both packaging projects read this literal instead of keeping a copy
  (`projects/my-agent-runner-macos/build-app.sh`,
  `projects/my-agent-runner-windows/build-package.ps1`), and the runtime reports
  the same string in the desktop state and in the transport `hello`. Bump it
  here only, then publish a release-channel manifest entry for the artifacts
  that carry it.")

(def version "0.2.17")
