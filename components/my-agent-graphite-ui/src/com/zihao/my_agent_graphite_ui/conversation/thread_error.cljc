(ns com.zihao.my-agent-graphite-ui.conversation.thread-error
  "Localized presentation of one failed Round.

   The Server classifies a failure once (`com.zihao.agent-session-state.failure`)
   and this view chooses which message a failure gets, whether it says
   where it happened, and the reader-safe technical line under it.

   Two inputs, deliberately separate:

   - `:error-code` and `:error-facts` are the classification the session
     projection attached to the item (`agent-rf2-chat-surface.session.model`).
   - `:error` is the public round error, read as a fallback for items projected
     before the classification existed, and as the carrier of a failure's own
     structured facts. An image budget failure arrives as `:image/budget`, the
     Server's deterministic accounting, and this namespace turns it into lines a
     person can act on.

   The trusted diagnostics are never here: `state/public-error` already removed
   them on the Server and again in the browser projection."
  (:require [com.zihao.agent-session-state.interface :as state]))

(def ^:private listed-images
  "How many images one failure spells out before it summarizes the rest."
  5)

(def fallback-key
  "Message for a failure nothing could classify, and the last candidate in every
   key chain."
  :thread-error/model_failed)

(defn key-chain
  "Candidate messages for one failed item, most specific first.

  A Server-raised code with its own copy (a learning rule, a refused retry) wins
  over the classification, because it says exactly what was refused. The
  classification is next, and `fallback-key` ends the chain.

  Parameters:
  - `item` — assistant conversation item carrying `:error-code` and optionally
    the public `:error`.

  Returns: vector of message keys; the caller picks the first one the active
  locale actually has."
  [item]
  (let [code (some-> (:error item) :code name)
        kind (:error-code item)]
    (cond-> []
      ;; The loop's transport code says nothing a classification does not.
      (and (string? code) (seq code) (not= code "model_call_failed"))
      (conj (keyword "thread-error" code))
      (and (string? kind) (seq kind))
      (conj (keyword "thread-error" kind))
      true
      (conj fallback-key))))

(defn- facts
  [item]
  (merge (:facts (state/classify-failure (:error item)))
         (:error-facts item)))

(defn- image-budget-lines
  "The accounting lines of an image budget failure, or nil.

  The Server decided these numbers (`com.zihao.agent-model.image/summarize`): how
  many image slots each stored image costs and what the model accepts. This only
  says it in the reader's language, so a person learns which of their images
  spends what without reading a provider error."
  [t budget]
  (when (map? budget)
    (let [{:keys [limits images totals conflicts]} budget
          causing (if (seq conflicts)
                    (take listed-images conflicts)
                    (take listed-images (sort-by (juxt (comp - :parts) :name) images)))
          more (- (if (seq conflicts) (count conflicts) (count images)) (count causing))]
      (cond-> [(t :thread-error-image-budget/totals
                  (get totals :images 0) (get totals :parts 0) (:max-parts limits))]
        true
        (conj (t :thread-error-image-budget/limit
                 (:max-side limits) (:crowded-from limits) (:crowded-max-side limits)))
        (seq causing)
        (into (mapv (fn [{:keys [name width height parts]}]
                      (t :thread-error-image-budget/image name width height parts))
                    causing))
        (pos? more)
        (conj (t :thread-error-image-budget/more more))))))

(defn presentation
  "Builds the conversation surface's error presentation for one failed item.

  Parameters:
  - `t` — translator, called as `(t key)` or `(t key arg)`.
  - `known?` — predicate telling whether a message key exists in the active
    locale, so a code with no copy falls through instead of rendering a key.
  - `item` — assistant conversation item for a failed Round.

  Returns: `{:text … :detail-lines [ … ]}`. The last line is the reader-safe
  technical fact (an upstream status, a provider name); before it come the image
  budget lines, which are the numbers a person can act on."
  [t known? item]
  (let [facts (facts item)
        key (or (first (filter known? (key-chain item))) fallback-key)
        text (t key)
        detail (state/failure-detail-line facts)
        budget (image-budget-lines t (:image/budget (:error item)))]
    (cond-> {:text (if (:compaction? facts)
                     (t :thread-error/compaction text)
                     text)}
      (seq budget) (assoc :detail-lines (cond-> budget detail (conj detail)))
      (and (not (seq budget)) detail) (assoc :detail-lines [detail]))))
