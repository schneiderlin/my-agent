(ns com.zihao.my-agent-web.rf2.notification-model
  "Pure decisions for browser-level turn-end notifications.

   A Turn end reaches the browser as one online server event after its terminal
   state commits. Only :completed and :failed
   outcomes notify, and only while the page is hidden — interrupted/cancelled/
   steered turns were user-initiated or immediately superseded, and a visible
   page needs no operating-system notification."
  (:require [com.zihao.agent-rf2-chat-surface.interface :as chat-surface]))

(def notify-outcomes
  #{:completed :failed})

(def notify-fallback-body
  {:completed "Turn completed"
   :failed "Turn failed"})

(defn normalize-outcome
  "Sente delivers keywords; the SSE/JSON adapter delivers strings."
  [value]
  (cond
    (keyword? value) value
    (string? value) (keyword value)
    :else nil))

(defn notification-decision
  "Pure policy. Returns:
   - :notify              — show an OS notification now
   - :request-permission  — worth notifying, but permission is still \"default\"
                            (fallback arming; this turn does not notify)
   - nil                  — stay silent

   Native hosts own permission prompting and foreground detection. Browsers use
   the Web Notification permission and document visibility state."
  [{:keys [permission hidden? outcome native? native-enabled? native-permission]}]
  (cond
    (not (contains? notify-outcomes outcome)) nil
    native? (when (and native-enabled? (= :granted native-permission))
              :notify-native)
    (= permission "denied") nil
    (= permission "granted") (if hidden? :notify nil)
    :else :request-permission))

(defn turn-ended-payload
  "Maps a server Turn-end event onto the payload `turn-ended` accepts.

   Turn ids are the numerically ordered Turn sequence, so they are also the
   delivery identity; a Turn without a numeric id still notifies, it just has no
   stable identity to replace an earlier notification with."
  [{:keys [session-id turn-id status summary error-message]}]
  (cond-> {:thread-id session-id
           :outcome status}
    (integer? turn-id) (assoc :event-seq turn-id)
    (seq summary) (assoc :summary summary)
    (seq error-message) (assoc :error-message error-message)))

(defn thread-title
  "Title of one Thread: the live flow index row, else a presentation-shaped
   `:threads` row (fixtures and playbooks)."
  [state thread-id]
  (or (some (fn [[id row]] (when (= thread-id id) (:title row)))
            (:sessions (chat-surface/session-data state chat-surface/session-index-key)))
      (some (fn [thread]
              (when (= thread-id (:id thread))
                (:title thread)))
            (:threads state))))

(defn notification-content
  "Builds {:thread-id :title :body} for the notification fx."
  [state {:keys [thread-id event-seq outcome summary error-message]}]
  (let [title (or (thread-title state thread-id) "My Agent")]
    (cond-> {:thread-id thread-id
             :title (if (= :failed outcome)
                      (str title " — turn failed")
                      title)
             :body (or (when (= :failed outcome) error-message)
                       summary
                       (get notify-fallback-body outcome "Turn ended"))}
      (some? event-seq) (assoc :event-seq event-seq))))
