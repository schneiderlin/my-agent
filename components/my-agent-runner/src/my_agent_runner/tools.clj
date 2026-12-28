(ns my-agent-runner.tools
  "Machine-call interpretation, not agent orchestration or a transport protocol.

   Only file, media and text tools live here. This namespace has no idea whether
   the caller is a shell, a code cell or an RLM step, and no idea that processes
   exist: process tools live in `my-agent-runner.tools.execution`, and the caller picks
   between them."
  (:require [babashka.fs :as fs]
            [my-agent-runner.apply-patch :as patch]
            [my-agent-runner.files :as files]
            [my-agent-runner.memory :as memory]
            [my-agent-runner.search :as search]
            [my-agent-runner.bounded-text :as bounded]))

(defn succeeded
  "A `my-agent-runner.schema/tool-result` carrying text."
  [output]
  {:kind "succeeded" :output output :truncated false})

(defn failed
  "A `my-agent-runner.schema/tool-result` with no output, only what went wrong."
  [message]
  {:kind "failed" :message message :retryable false})

(defn cancelled []
  {:kind "cancelled" :message "Cancelled before tool execution."})

(defonce html-snapshot-renderer*
  ;; Desktop host registers the native hidden-WebView HTML snapshot capability
  ;; (fn [{:keys [html-path png-path width height scale delay-ms]}]) here.
  ;; nil in headless hosts where the desktop shell is unavailable.
  (atom nil))

(defn- render-media
  [workdir {:keys [path media-kind width height scale delay-ms]}]
  (let [width (long (or width 1080))
        height (long (or height 1080))
        scale (double (or scale 2.0))
        delay-ms (long (or delay-ms 0))]
    (cond
      (and (some? media-kind) (not= "html" media-kind))
      (failed "render_media supports media_kind \"html\" only")

      (not (and (string? path) (re-find #"(?i)\.html?$" path)))
      (failed "render_media requires a .html file path")

      (not (<= 1 width 8192))
      (failed "render_media width must be within 1..8192")

      (not (<= 1 height 8192))
      (failed "render_media height must be within 1..8192")

      (not (<= 0.0 scale 4.0))
      (failed "render_media scale must be within 0..4")

      (not (<= 0 delay-ms 60000))
      (failed "render_media delay_ms must be within 0..60000")

      :else
      (let [resolved (files/resolve-path workdir path)]
        (cond
          (not (fs/exists? resolved))
          (failed (str "HTML file does not exist: " path))

          (nil? @html-snapshot-renderer*)
          (failed "HTML preview is unavailable on this Runner (requires the desktop host)")

          :else
          (try
            (let [dir (str (fs/create-temp-dir {:prefix "my-agent-render-media-"}))
                  png-path (str (fs/path dir "render-media.png"))]
              (@html-snapshot-renderer* {:html-path resolved
                                         :png-path png-path
                                         :width width
                                         :height height
                                         :scale scale
                                         :delay-ms delay-ms})
              (let [image (files/read-image workdir png-path)]
                (assoc (succeeded (str "Rendered HTML preview (" width "x" height " @ " scale "x): " png-path
                                       "\nThe preview is shown in chat, not sent to the model. "
                                       "To inspect the original image, call view_media with path asset:<id> using the returned asset ID."))
                       :image image)))
            (catch Exception error
              (failed (str "HTML render failed: " (ex-message error))))))))))

(defn- bounded
  "Bound one tool return. The marker is part of `:output` because that string is
   the only thing the model reads; `:truncated` and `:dropped-bytes` stay for the
   UI and the wire."
  [text]
  (let [{:keys [text truncated dropped-bytes]} (bounded/bound bounded/tool-return-bytes text)]
    (assoc (succeeded text) :truncated truncated :dropped-bytes dropped-bytes)))

(defn execute!
  "Interpret an admitted machine call outside the runtime admission gate."
  [{:keys [workdir tool thread-id memory-store]}]
  (let [{:keys [kind path offset limit content old-string new-string replace-all patch]} tool]
    (case kind
      :read (bounded (files/read-file workdir path {:offset (or offset 0) :limit (or limit 2000)}))
      (:grep :glob) (merge (succeeded "") (search/run workdir tool))
      :write (do (files/write-file! workdir path content) (succeeded "written"))
      :edit (let [{:keys [changed?]} (files/edit! workdir path old-string new-string replace-all)]
              ;; A no-op edit writes nothing, so it must not claim an edit happened.
              (succeeded (if changed? "edited" "no change")))
      :apply-patch (if (= #{:kind :patch} (set (keys tool)))
                     (succeeded (str "Patch applied: " (patch/apply-patch! workdir patch) " file operation(s)."))
                     (failed "apply_patch accepts only a patch string"))
      :read-memory (bounded (memory/read-memory memory-store thread-id (dissoc tool :kind)))
      :edit-memory (succeeded (if (memory/edit-memory! memory-store thread-id (dissoc tool :kind)) "edited" "no change"))
      :view-media (let [image (files/read-image workdir path tool)]
                    (assoc (succeeded (str "Loaded image " (:name image))) :image image))
      :render-media (render-media workdir tool)
      (failed "Unsupported machine tool"))))
