(ns com.zihao.agent-runner-server.registry
  "In-memory runner-id -> live connection entries. No durable state or loading.")

(defn register!
  "Atomically admit one live connection per runner id; reject duplicates."
  [runners runner-id entry]
  (locking runners
    (when (contains? @runners runner-id)
      (throw (ex-info "Runner is already connected" {:runner-id runner-id})))
    (swap! runners assoc runner-id entry)))

(defn lookup [runners runner-id]
  (get @runners runner-id))

(defn unregister!
  "Remove only the connection owning token, never a replacement connection."
  [runners runner-id token]
  (locking runners
    (swap! runners #(if (identical? token (:token (get % runner-id)))
                      (dissoc % runner-id) %))))
