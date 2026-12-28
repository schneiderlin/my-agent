(ns com.zihao.my-agent-web.rf2.ui.thread-attention.runtime
  "Page-visibility tracking for Thread attention.

   A hidden page is not reading anything, so the visibility transition is the
   moment a Thread's read position stops or resumes advancing. The listener is
   frame-owned: `shell` installs it with the other app-shell runtimes and removes
   it on teardown."
  (:require
   [com.zihao.my-agent-web.rf2.ui.thread-attention.event :as event]))

(defn- visibility-listener
  [dispatch]
  (fn [_]
    (dispatch [event/set-hidden-id (boolean (.-hidden js/document))])))

(defn start!
  "Installs the listener and returns the handle `stop!` removes. The initial
   visibility is seeded by `main/initial-events`, because nothing may dispatch
   back into the frame while `:initial-events` are still draining."
  [dispatch]
  (let [listener (visibility-listener dispatch)]
    (.addEventListener js/document "visibilitychange" listener)
    listener))

(defn stop!
  [listener]
  (when listener
    (.removeEventListener js/document "visibilitychange" listener)))
