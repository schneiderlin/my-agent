(ns my-agent-runner.login-flow
  "Native-only single-flight authorization. Verification URLs never enter UI state.")

(defn create [] (atom nil))

(defn start-or-reopen!
  "Run authorize once, or reopen its current URL. authorize receives a URL callback.
   Returns the new future, :starting, or :reopened. open must report its errors to
   the UI without throwing, so a browser failure does not abandon a valid grant."
  [flow authorize open]
  (locking flow
    (cond
      (:url @flow) (do (open (:url @flow)) :reopened)
      @flow :starting
      :else
      (let [gate (promise)
            worker (future
                     (let [owner @gate]
                       (try
                         (authorize
                          (fn [url]
                            (locking flow
                              (when (identical? owner (:worker @flow))
                                (swap! flow assoc :url url)
                                (open url)))))
                         (finally
                           (locking flow
                             (when (identical? owner (:worker @flow))
                               (reset! flow nil)))))))]
        (reset! flow {:worker worker})
        (deliver gate worker)
        worker))))

(defn cancel! [flow]
  (locking flow
    (let [worker (:worker @flow)]
      (reset! flow nil)
      (when worker (future-cancel worker)))))

(defn replace!
  "Cancel the active authorization and start a fresh one instead of reopening it."
  [flow authorize open]
  (cancel! flow)
  (start-or-reopen! flow authorize open))
