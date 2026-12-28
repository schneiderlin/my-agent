(ns com.zihao.my-agent-missionary.static
  "Same-origin static assets for the browser app shell.
   The product host owns the browser origin, so it also serves the compiled
   frontend from configurable roots. Reads only inside those roots and never
   answers /api paths; missing files return nil so the JSON boundary stays
   authoritative."
  (:require [clojure.java.io :as io]
            [clojure.string :as str])
  (:import [java.io File FileInputStream InputStream]))

(def ^:private content-types
  {".css" "text/css; charset=utf-8"
   ".js" "text/javascript; charset=utf-8"
   ".mjs" "text/javascript; charset=utf-8"
   ".map" "application/json; charset=utf-8"
   ".json" "application/json; charset=utf-8"
   ".webmanifest" "application/manifest+json"
   ".html" "text/html; charset=utf-8"
   ".xml" "application/xml; charset=utf-8"
   ".txt" "text/plain; charset=utf-8"
   ".svg" "image/svg+xml"
   ".webp" "image/webp"
   ".png" "image/png"
   ".jpg" "image/jpeg"
   ".jpeg" "image/jpeg"
   ".gif" "image/gif"
   ".ico" "image/x-icon"
   ".woff" "font/woff"
   ".woff2" "font/woff2"
   ".ttf" "font/ttf"
   ".wasm" "application/wasm"})

(defn- extension [path]
  (some-> (re-find #"\.[A-Za-z0-9]+$" path) str/lower-case))

(defn- relative-path
  "Request path relative to a root (\"\" for the origin root), or nil for
   anything that could escape it."
  [uri]
  (when (and (string? uri) (str/starts-with? uri "/")
             (not (str/includes? uri ".."))
             (not (str/includes? uri "\\")))
    (let [path (str/replace-first uri #"^/+" "")]
      (when-not (some #(contains? #{"." ".."} %) (str/split path #"/"))
        path))))

(defn- within-root?
  [^File root ^File file]
  (str/starts-with? (.getCanonicalPath file) (str (.getCanonicalPath root) File/separator)))

(defn- resolve-file
  [roots relative]
  (some (fn [root]
          (let [dir (io/file root)
                file (io/file dir relative)]
            (when (and (.isFile file) (within-root? dir file)) file)))
        roots))

(defn- parse-range
  "Byte range from a `Range: bytes=…` header for a resource of `size` bytes.
   Returns nil when the header is absent, malformed, or asks for several ranges
   (the whole file is the honest answer there), :unsatisfiable when it lies
   outside the resource, else `{:start :end}` inclusive. Runners resume an
   interrupted release download by asking for exactly this, so the ranges a
   downloader sends must behave as the HTTP spec says."
  [header size]
  (when (string? header)
    (when-let [[_ from to] (re-matches #"\s*bytes\s*=\s*([0-9]*)-([0-9]*)\s*" header)]
      (let [first-index (str/blank? from)
            last-index (str/blank? to)]
        (when-not (and first-index last-index)
          (cond
            ;; bytes=-N: the last N bytes.
            first-index
            (let [suffix (Long/parseLong to)]
              (if (zero? suffix)
                :unsatisfiable
                {:start (max 0 (- size suffix)) :end (dec size)}))

            ;; bytes=N-: from N to the end.
            last-index
            (let [start (Long/parseLong from)]
              (if (>= start size)
                :unsatisfiable
                {:start start :end (dec size)}))

            :else
            (let [start (Long/parseLong from)
                  requested-end (Long/parseLong to)
                  end (min requested-end (dec size))]
              (if (or (> start end) (zero? size))
                :unsatisfiable
                {:start start :end end}))))))))

(defn- bounded-stream
  "Input stream over `stream` that ends after `length` bytes and closes it, so a
   partial response stops at the range instead of sending the rest of the file."
  ^InputStream [^InputStream stream length]
  (let [remaining (volatile! (long length))]
    (proxy [InputStream] []
      (read
        ([]
         (if (pos? (long @remaining))
           (let [byte-read (.read stream)]
             (when-not (neg? byte-read) (vswap! remaining dec))
             byte-read)
           -1))
        ([buffer] (.read ^InputStream this ^bytes buffer 0 (alength ^bytes buffer)))
        ([buffer offset count]
         (if (pos? (long @remaining))
           (let [read-count (.read stream ^bytes buffer (int offset)
                                   (int (min (long count) (long @remaining))))]
             (when (pos? read-count) (vswap! remaining - read-count))
             read-count)
           -1)))
      (available [] (int (max 0 (min (long @remaining) (long (.available stream))))))
      (close [] (.close stream)))))

(defn- file-response
  [^File file cache-control request]
  (let [size (.length file)
        headers (cond-> {"content-type" (get content-types (extension (.getName file))
                                              "application/octet-stream")
                         "x-content-type-options" "nosniff"
                         "accept-ranges" "bytes"}
                  cache-control (assoc "cache-control" cache-control))
        range-header (get-in request [:headers "range"])
        range (when (and (= :get (:request-method request)) range-header)
                (parse-range range-header size))]
    (cond
      (= :unsatisfiable range)
      {:status 416
       :headers (assoc headers "content-range" (str "bytes */" size))
       :body ""}

      (map? range)
      (let [{:keys [start end]} range
            length (inc (- end start))
            stream (FileInputStream. file)]
        (.skip stream start)
        {:status 206
         :headers (assoc headers
                         "content-range" (str "bytes " start "-" end "/" size)
                         "content-length" (str length))
         :body (bounded-stream stream length)})

      :else
      {:status 200 :headers headers :body file})))

(defn response
  "Ring response for one browser asset request, or nil when no root has it.
   The public article index is the anonymous home when it has been exported.
   Extension-less paths fall back to :index-file so browser routes such as
   /login render the same app shell."
  [{:keys [roots index-file cache-control signed-in?]
    :or {index-file "index.html" cache-control "no-cache"}} request]
  (let [{:keys [uri request-method]} request
        relative (relative-path uri)]
    (when (and (contains? #{:get :head} request-method) (some? relative))
      (let [article-index (when (or (= uri "/") (= relative "articles") (= relative "articles/"))
                            (resolve-file roots "articles/index.html"))]
        (cond
          (and (= uri "/") article-index)
          (when-let [file (if (and signed-in? (signed-in? request))
                            (resolve-file roots index-file)
                            article-index)]
            (assoc-in (file-response file "private, no-store" request) [:headers "vary"] "Cookie"))

          article-index (file-response article-index cache-control request)

          :else
          (or (when-let [file (resolve-file roots relative)]
                (file-response file cache-control request))
              (when (str/starts-with? relative "articles/")
                (or (when (re-matches #"articles/[a-z0-9-]+/?" relative)
                      (when-let [file (resolve-file roots (str (str/replace relative #"/$" "") "/index.html"))]
                        (file-response file cache-control request)))
                    (when-let [file (resolve-file roots "articles/404/index.html")]
                      (assoc (file-response file cache-control request) :status 404))
                    {:status 404}))
              (when (and index-file (nil? (extension relative)) (not= relative "articles"))
                (when-let [file (resolve-file roots index-file)]
                  (file-response file cache-control request)))))))))
