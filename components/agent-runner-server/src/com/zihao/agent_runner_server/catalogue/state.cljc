(ns com.zihao.agent-runner-server.catalogue.state
  "Browser-side reconstruction of catalogue snapshots and field patches.

   The folding rule is the shared row algebra, not a catalogue-specific copy:
   the catalogue publishes the same `{:kind :snapshot|:delta :runners {...}}`
   payload shape the session index publishes under `:sessions`."
  (:require [com.zihao.agent-session-state.interface :as rows]))

(defn ingest
  "Fold one catalogue payload: a snapshot replaces the rows, a delta patches
   them. A nil row is a tombstone and never reaches the folded map."
  [runners payload]
  (rows/ingest-rows runners :runners payload))
