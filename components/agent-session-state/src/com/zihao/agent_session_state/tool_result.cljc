(ns com.zihao.agent-session-state.tool-result
  "One session-level result envelope for every tool call.

   A Runner tool commits a machine result (`com.zihao.agent-runner-wire.result`)
   and a Server tool commits whatever its task returns. Both are read back as
   this envelope, so an outcome never has to be guessed from a payload's shape:

   - `:kind`    `\"succeeded\"`, `\"failed\"` or `\"cancelled\"`.
   - `:output`  the complete model-facing text. A tool that carries meaning
     in Runner metadata (exit codes, truncation)
     must fold it into `:output` itself.
   - `:value`   optional structured payload for hosts and the browser.
   - `:message` the failure reason for `failed`/`cancelled`.
   - `:annotations` the learner's review annotations a user-authored result
     delivered (a question's answer). They ride here for hosts and the browser;
     their model rendering is already part of `:output`.
   - `:media` identifies stored assets. Inspection exposes images to the model;
     production exposes references. Raw Runner metadata stays out of the journal.

   Nothing here does IO: the Server converts legacy rows and payload values into
   this shape (`com.zihao.agent-session.tool-result`), and both sides classify and
   render it with the predicates below. The readers stay tolerant of pre-envelope
   values so old rows and a rolling upgrade keep working."
  (:require [clojure.string :as str]))

(def kinds #{"succeeded" "failed" "cancelled"})

(def failure-prefix "Tool failed: ")

(def interrupted-prefix "Tool outcome unknown (execution_interrupted): ")

(defn envelope?
  "Whether `value` is already a tool result envelope."
  [value]
  (and (map? value) (contains? kinds (:kind value))))

(defn succeeded [output]
  {:kind "succeeded" :output (str output)})

(defn valued
  "A successful result whose meaning is structured; `:output` carries its model
   rendering and is filled in by the Server, which owns JSON serialization."
  [value]
  {:kind "succeeded" :value value})

(defn failed
  "A business failure. `code` keeps machine reasons such as
   `execution_interrupted` distinguishable from an ordinary tool exception."
  ([message] (failed message nil))
  ([message code]
   (cond-> {:kind "failed" :message (str (or message ""))}
     (some? code) (assoc :code (name code)))))

(defn cancelled
  ([] {:kind "cancelled" :message "Cancelled before tool execution."})
  ([message] {:kind "cancelled" :message (str message)}))

(defn failure-message
  "The reason carried by one committed failure text, or nil for a plain output.
   Durable history before the envelope marked failure by wording only."
  [text]
  (when (string? text)
    (cond
      (str/starts-with? text failure-prefix) (subs text (count failure-prefix))
      (str/starts-with? text interrupted-prefix) (subs text (count interrupted-prefix)))))

(defn success?
  "Whether one committed output reports success: `true`, `false`, or `nil` while
   no output exists. Pre-envelope values keep their meaning: a bare payload was a
   result, and the loop's failure text was a failure."
  [value]
  (cond
    (nil? value) nil
    (envelope? value) (= "succeeded" (:kind value))
    (map? value) true
    (string? value) (nil? (failure-message value))
    :else true))

(defn model-text
  "The model-facing text of one journal tool message.

   Accepts an envelope, the loop's pre-envelope failure text, and the shared
   cancellation explanations, so an in-flight session committed before the
   envelope still projects to the same text."
  [value]
  (cond
    (nil? value) ""
    (string? value) value
    (envelope? value)
    (case (:kind value)
      "succeeded" (str (or (:output value) ""))
      "failed" (str (if (= "execution_interrupted" (:code value))
                      interrupted-prefix failure-prefix)
                    (or (:message value) ""))
      "cancelled" (str (or (:message value) (:output value) ""))
      "")
    :else (pr-str value)))

(defn model-message [{:keys [id name]} output]
  (let [message {:role :tool :id id :text (model-text output)}
        media (when (= "succeeded" (:kind output)) (seq (:media output)))]
    (cond
      (not media) message
      (= "view_media" name) (assoc message :images (mapv #(select-keys % [:id]) media))
      :else (update message :text str "\nInspect with view_media path: "
                    (str/join ", " (map #(str "asset:" (:id %)) media))))))
