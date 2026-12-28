(ns com.zihao.agent-rf2-chat-surface.host.model
  "Host capabilities for one embedded chat surface.

   The transport is fixed (a Missionary session API); the host only declares
   which optional affordances it supports and where uploads/completions live.")

(def host-path [:rf2/host])

(def default-host
  "The Missionary host: a session API, its live attachments, the account's
   knowledge graph read model, and the extraction settings that configure it.
   Running an extraction is a separate capability, because a Server can serve the
   page and accept model slots long before it can extract."
  {:kind :missionary
   :capabilities #{:submit :cancel :rename-thread :attachments
                   :knowledge-graph :knowledge-extraction-settings}})

(defn- normalize-image-upload
  [image-upload]
  (cond-> image-upload
    (:encoding image-upload)
    (update :encoding keyword)))

(defn normalize-host-config
  [config]
  (let [config (or config {})
        capabilities (if (contains? config :capabilities)
                       (set (or (:capabilities config) #{}))
                       (:capabilities default-host))]
    (-> default-host
        (merge config)
        (update :image-upload normalize-image-upload)
        (assoc :capabilities capabilities))))

(defn host-config
  ([db] (host-config db []))
  ([db root-path]
   (normalize-host-config (get-in db (into (vec (or root-path [])) host-path)))))

(defn ensure-host-config
  ([db] (ensure-host-config db []))
  ([db root-path]
   (let [db (or db {})
         path (into (vec (or root-path [])) host-path)]
     (assoc-in db path (host-config db root-path)))))

(defn host-kind
  ([db] (host-kind db []))
  ([db root-path] (:kind (host-config db root-path))))

(defn image-upload
  ([db] (image-upload db []))
  ([db root-path] (:image-upload (host-config db root-path))))

(defn capability?
  ([db capability] (capability? db [] capability))
  ([db root-path capability]
   (contains? (:capabilities (host-config db root-path)) capability)))
