(ns com.zihao.agent-rf2-chat-surface.interface.conversation-window
  "Plan chat subscriptions from measured axes. The host owns pending requests
   and supplies either scrolling child ranges or its own group pages."
  (:require [com.zihao.agent-session-state.interface.chat :as chat]
            [com.zihao.re-frame-component.interface.virtual-window :as layout]))

(defn child-ranges
  "Spend the shared row budget in display order, skipping offscreen groups."
  [window viewport axes]
  (loop [remaining chat/child-window-budget, axes (seq axes), children {}]
    (if-let [[id axis] (first axes)]
      (let [current (get-in window [:children id])]
        (if-let [span (layout/axis-range current viewport axis 8 (min chat/max-window-limit remaining))]
          (let [limit (min remaining (or (:limit span)
                                         (get-in window [:request :children id :limit])
                                         (max 1 (count (:keys span)))))
                result (assoc children id {:start (:start span) :limit limit})]
            (if (= limit remaining)
              result
              (recur (- remaining limit) (next axes) result)))
          (recur remaining (next axes) children)))
      children)))

(defn request
  [{:keys [top request start total] :as window} following? viewport axis children]
  (let [span (layout/axis-range (assoc window :keys top) viewport axis 24 chat/max-window-limit)
        start (:start span start)
        limit (or (:limit span) (:limit request))
        limit (if following? (max limit (- total start)) limit)]
    (cond-> (assoc (if following? {:anchor :tail} {:start start})
                   :limit (min chat/max-window-limit limit))
      ;; An explicit empty map releases the last child subscription.
      (or (seq children) (contains? request :children) (seq (:children window)))
      (assoc :children children))))

(defn contains-anchor? [anchor-id row-ids]
  (boolean (and anchor-id (some #{anchor-id} row-ids))))

(defn landing-options [{:keys [anchor-row-id prefer-group?] :as opts} groups]
  ;; Keep the call address for matching the response, but present only the
  ;; header to disclosure and scroll code. Never change the reader's expansion.
  (if-let [group (when (and prefer-group? anchor-row-id)
                   (some (fn [[id rows]] (when (contains-anchor? anchor-row-id rows) id)) groups))]
    (assoc opts :requested-row-id anchor-row-id :anchor-row-id group)
    opts))

(defn landing-attempt
  "Wait for the requested chat window. A missing row spends the anchor only
   once loading has explicitly finished."
  [{:keys [session-key window loading? requested-row-id]} anchored-id anchor-id]
  (when (and anchor-id (not= anchor-id anchored-id)
             (or (not= :agent/chat (second session-key))
                 (= (or requested-row-id anchor-id) (get-in window [:request :anchor]))))
    (if (false? loading?) :final :retryable)))
