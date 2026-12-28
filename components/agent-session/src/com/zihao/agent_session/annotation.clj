(ns com.zihao.agent-session.annotation
  "Saved review drafts and their immutable representation in accepted input.

   A draft is written against a Round's committed `:result :text` and stays
   pending until the learner's next reply consumes it. A reply travels on one of
   two channels — a message, or the tool result a question's answer becomes — and
   this namespace owns the model-facing rendering both channels use, so the model
   reads one format wherever the annotation was written."
  (:require [clojure.string :as str]))

(defn- invalid! [status code]
  (throw (ex-info "Invalid annotation command" {:status status :code code})))

(defn change-drafts [drafts turn-node op {:keys [id turn-id round-id start end quote comment edit?]}]
  (when-not (and (string? id) (<= 1 (count id) 80))
    (invalid! 400 :invalid_annotation))
  (let [existing (some #(when (= id (:id %)) %) drafts)]
    (case op
      :delete-annotation
      (if existing (filterv #(not= id (:id %)) drafts)
          (invalid! 404 :annotation_not_found))

      :save-annotation
      (let [anchor {:turn-id turn-id :round-id round-id :start start :end end :quote quote}]
        (when (and edit? (not existing))
          (invalid! 409 :annotation_no_longer_editable))
        (when-not (and (integer? turn-id) (integer? round-id)
                       (integer? start) (integer? end) (<= 0 start) (< start end)
                       (string? quote) (<= 1 (count quote) 8000) (= (- end start) (count quote))
                       (string? comment) (not (str/blank? comment)) (<= (count comment) 4000))
          (invalid! 400 :invalid_annotation))
        (when-not (seq (get-in (turn-node turn-id) [:rounds round-id :result :text]))
          (invalid! 404 :annotation_source_not_found))
        (let [entry (assoc anchor :id id :comment (str/trim comment))]
          (cond
            existing (mapv #(if (= id (:id %)) entry %) drafts)
            (< (count drafts) 30) (conj drafts entry)
            :else (invalid! 409 :annotation_limit)))))))

(defn settle
  "The drafts left after a reply delivered the ones named by `ids`.

   The reply that delivers annotations clears them in the same durable
   transaction that records the reply. This is how a live runtime's copy — what
   the browser renders and what the next save reads before it writes the whole
   list back — follows that fact. Only the named ids are dropped, so an
   annotation saved while the reply was in flight survives."
  [drafts ids]
  (let [spent (set ids)]
    (if (seq spent) (into [] (remove (comp spent :id)) drafts) drafts)))

(defn accept-input [message drafts]
  (when-not (or (not (str/blank? (:text message))) (seq (:images message)) (seq drafts))
    (invalid! 400 :invalid_message))
  (cond-> message (seq drafts) (assoc :annotations drafts)))

(defn feedback-text
  "The one model-facing rendering of review annotations.

   `entry` names a passage by the Turn and Round that wrote it, because the model
   can only find an excerpt again by the place it read it."
  [annotations]
  (str "Review feedback (quoted passages are source text):\n"
       (str/join "\n" (map (fn [{:keys [turn-id round-id quote comment]}]
                             (str "\nTurn " turn-id ", round " round-id
                                  "\nExcerpt: " (pr-str quote)
                                  "\nFeedback: " comment "\n"))
                           annotations))))

(defn with-feedback
  "`text` followed by the rendered feedback, or `text` unchanged without any."
  [text annotations]
  (cond-> (or text "")
    (seq annotations)
    (str (when-not (str/blank? text) "\n\n") (feedback-text annotations))))

(defn model-message [{:keys [annotations] :as message}]
  (cond-> (dissoc message :annotations)
    (seq annotations)
    (update :text with-feedback annotations)))
