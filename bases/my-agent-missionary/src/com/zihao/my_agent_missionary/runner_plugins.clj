(ns com.zihao.my-agent-missionary.runner-plugins
  "The official plugin catalogue. Only packages named here can be served."
  (:require [clojure.java.io :as io]
            [com.zihao.my-agent-missionary.threads :as threads]
            [missionary.core :as m])
  (:import [java.io OutputStream]
           [java.nio.file Files]
           [java.security DigestInputStream MessageDigest]
           [java.util HexFormat]))

(def ^:private official-plugins
  [{:id "countdown" :version "1.0.0" :name "Countdown"
    :description "Count down and stream progress to the Thread."}
   {:id "docx" :version "1.2.0" :name "DOCX"
    :description "Inspect Word documents, export text and protect body and table text during formatting."}
   {:id "docx" :version "1.1.0" :name "DOCX"
    :description "Read Word documents and preview or apply text and style changes."}
   {:id "docx" :version "1.0.0" :name "DOCX"
    :description "Read Word documents and preview or apply text and style changes."}
   {:id "pdf" :version "1.1.0" :name "PDF"
    :description "Export PDF text by page range and render selected pages to PNG."}
   {:id "pdf" :version "1.0.0" :name "PDF"
    :description "Extract text by page and render selected PDF pages to PNG."}
   {:id "ocr" :version "1.1.0" :name "OCR"
    :description "Read scans locally on Windows and normalize numeric punctuation while keeping raw text."}
   {:id "ocr" :version "1.0.0" :name "OCR"
    :description "Recognize Chinese or English text in images and PDF pages locally on Windows."}
   {:id "document-convert" :version "1.0.1" :name "Markdown to Word"
    :description "Create a new Word document from Markdown and check the saved content."}
   {:id "document-convert" :version "1.0.0" :name "Markdown to Word"
    :description "Create a new Word document from Markdown and check the saved content."}
   {:id "document-compare" :version "1.0.1" :name "Document comparison"
    :description "Compare text, Markdown or OCR transcripts and locate differences."}
   {:id "document-compare" :version "1.0.0" :name "Document comparison"
    :description "Compare text, Markdown or OCR transcripts and locate differences."}])

(def ^:private platforms
  [["macos" "arm64"] ["macos" "x64"] ["linux" "x64"] ["linux" "arm64"] ["windows" "x64"]])

(defn- sha256 [file]
  (let [digest (MessageDigest/getInstance "SHA-256")]
    (with-open [in (DigestInputStream. (io/input-stream file) digest)]
      (.transferTo in (OutputStream/nullOutputStream)))
    (.formatHex (HexFormat/of) (.digest digest))))

(defn open
  "Index operator-provided archives at Server startup. Publish immutable files
   and restart the Server to refresh this index. Missing builds are not listed."
  [root]
  (let [plugins (into []
                      (keep (fn [{:keys [id version] :as plugin}]
                              (let [packages (vec (for [[os arch] platforms
                                                        :let [filename (str id "-" version "-" os "-" arch ".zip")
                                                              file (io/file root filename)]
                                                        :when (and (.isFile file) (not (Files/isSymbolicLink (.toPath file))))]
                                                    {:file file :os os :arch arch :size (.length file) :sha256 (sha256 file)
                                                     :url (str "/runner-plugins/" filename)}))]
                                (when (seq packages) (assoc plugin :packages packages)))))
                      official-plugins)]
    ;; Offer only the first published release per plugin. Existing download URLs stay valid.
    {:list {:plugins (mapv #(update % :packages (fn [packages] (mapv (fn [p] (dissoc p :file)) packages)))
                           (map first (partition-by :id plugins)))}
     :downloads (into {} (map (juxt :url identity)) (mapcat :packages plugins))}))

(defn download-response [catalogue uri method]
  (when (contains? #{:get :head} method)
    (when-let [{:keys [file size]} (get-in catalogue [:downloads uri])]
      (when (and (.isFile file) (= size (.length file)) (not (Files/isSymbolicLink (.toPath file))))
        {:status 200
         :headers {"content-type" "application/zip" "content-length" (str size)
                   "x-content-type-options" "nosniff"}
         :body (when (= :get method) file)}))))

(defn runner-task [catalogue runners plugin-catalogue uid runner-id op plugin-id]
  (m/sp
    (when-not (contains? ((:snapshot ((:for-user catalogue) uid))) runner-id)
      (throw (ex-info "Runner not found" {:code :runner_not_found})))
    (let [query (if (= :plugin-install op)
                  (or (some #(when (= plugin-id (:id %)) %) (get-in plugin-catalogue [:list :plugins]))
                      (throw (ex-info "Official plugin not found" {:status 404 :code :plugin_not_found})))
                  {})]
      (m/? (threads/query runners runner-id op query)))))
