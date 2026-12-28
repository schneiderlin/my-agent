(ns com.zihao.agent-session.external
  "One external execution per Thread. Runner owns execution; this runtime owns the view."
  (:require [com.zihao.agent-session.loop.display :as display]
            [com.zihao.agent-async.interface :as async]
            [com.zihao.agent-session-state.interface :as state]
            [clojure.string :as str]
            [missionary.core :as m]))

(def ^:private uncertain-starts #{:runner_disconnected :runner_timeout :execution_exists})

(defn- start-runtime! [{:keys [initial-state resume commit!]} dispatch! recoverable?]
  (let [gate (Object.)
        view (atom initial-state)
        ended? (atom false)
        recovered (when (and recoverable? (:active? resume) (:external-execution resume))
                    (let [turn (:turn resume)
                          items (vals (get-in initial-state [:turns turn :external-items]))]
                      {:execution (:external-execution resume) :turn turn
                       :sequence (or (:external-sequence resume) 0)
                       :ordinal (inc (reduce max -1 (keep :ordinal items))) :discarded #{}}))
        active (atom recovered)
        conversation-id (atom (:external-conversation-id resume))
        polling (atom nil)
        latest-execution (atom (:execution recovered))
        next-turn (atom (:turn resume))
        {:keys [signal publish!]} (display/runtime {:gate gate :view view :ended? ended?})
        publish (fn [event delta]
                  (when event (commit! event delta))
                  (swap! view state/combine-session delta)
                  (publish! delta))
        end (fn [turn status]
              (let [items (get-in @view [:turns turn :external-items])]
                (publish {:kind :external/ended :turn turn :status status}
                         {:status :waiting :turns {turn {:status status :external-items
                           (into {} (keep (fn [[id item]] (when-not (:final? item) [id nil]))) items)}}})
                (reset! active nil)
                (reset! next-turn (inc turn))))
        receive (fn [{:keys [execution_id item sequence]}]
                 (locking gate
                   (let [{:keys [execution turn discarded ordinal]} @active
                         {:keys [kind item_id text offset]} item]
                     (when (and (not @ended?) execution (= execution execution_id)
                                (if sequence
                                  (and (pos-int? sequence) (= sequence (inc (:sequence @active))))
                                  (or (not recoverable?)
                                      (contains? #{"item.delta" "item.open" "item.discard"} kind))))
                       (let [applied? (volatile! false)
                             publish (fn [event delta]
                                       (publish (cond-> event (and event sequence) (assoc :sequence sequence)) delta)
                                       (when event (vreset! applied? true)))]
                         (case kind
                           "execution.ended"
                           (end turn (case (:status item) "completed" :completed "cancelled" :cancelled :failed))

                           "session.bound"
                           (let [cid (:conversation_id item)]
                             (when (and (string? cid) (seq cid))
                               (reset! conversation-id cid)
                               (publish {:kind :external/conversation :conversation-id cid} {})))

                           "request.usage"
                           (let [{:keys [input_tokens output_tokens cached_input_tokens]} item]
                             (when (and (string? item_id) (seq item_id)
                                        (every? nat-int? [input_tokens output_tokens cached_input_tokens])
                                        (<= cached_input_tokens input_tokens)
                                        (not (contains? (get-in @view [:turns turn :external-usage]) item_id)))
                               (let [usage {:input-tokens input_tokens :output-tokens output_tokens
                                            :cached-input-tokens cached_input_tokens}]
                                 (publish {:kind :external/usage :turn turn :id item_id :result usage}
                                          {:last-usage usage :turns {turn {:external-usage {item_id usage}}}}))))

                           (when (and (string? item_id) (seq item_id) (not (contains? discarded item_id)))
                             (let [old (get-in @view [:turns turn :external-items item_id])
                                   previous (or (:text old) "")
                                   pos (if (and sequence (= "item.final" kind))
                                         ordinal (or (:ordinal old) ordinal))
                                   tool (when (and (= "tool" (:role item))
                                                   (every? string? ((juxt :call_id :name :arguments) item)))
                                          {:role :tool :call-id (:call_id item) :name (:name item)
                                           :arguments (:arguments item)})
                                   patch (fn [event value]
                                           (publish event {:turns {turn {:external-items {item_id value}}}})
                                           (when (or (nil? old) (and sequence event)) (swap! active update :ordinal inc)))]
                               (when-not (:final? old)
                                 (case kind
                                   "item.delta"
                                   (when (and (string? text) (seq text) (= offset (count previous)))
                                     (patch nil (cond-> {:ordinal pos :text (str previous text)}
                                                  (= "thinking" (:role item)) (assoc :role :thinking))))
                                   "item.open"
                                   (when (and tool (nil? old))
                                     (patch nil (assoc tool :ordinal pos)))
                                   "item.final"
                                   (when (and (string? text)
                                              (or (not= "tool" (:role item)) (and tool (boolean? (:success item)))))
                                     (let [final (cond-> {:ordinal pos :text text :final? true}
                                                   (= "user" (:role item)) (assoc :role :user :time (System/currentTimeMillis))
                                                   (= "thinking" (:role item)) (assoc :role :thinking)
                                                   tool (merge tool {:success (:success item)}))]
                                       (patch {:kind :external/item :turn turn :id item_id :result final} final)))
                                   "item.discard" (do (swap! active update :discarded conj item_id)
                                                      (when old (patch nil nil)))
                                   nil)))))
                         (when (and sequence @active)
                           (when-not @applied?
                             (commit! {:kind :external/cursor :sequence sequence} {}))
                           (swap! active assoc :sequence sequence)))))))
        current-run (fn [execution]
                      (locking gate
                        (when (and (not @ended?) (= execution (:execution @active))) @active)))
        finish-missing! (fn [execution]
                          (locking gate
                            (when-let [run (current-run execution)]
                              (end (:turn run) :interrupted))))
        poll (fn [execution]
               (m/sp
                 (loop []
                   (when-let [run (current-run execution)]
                     (let [reply (try
                                   (m/? (dispatch! :agent-execution-poll
                                                   {:execution_id execution :after (:sequence run)}))
                                   (catch clojure.lang.ExceptionInfo error
                                     (when (contains? #{:runner_upgrade_required :account_disabled}
                                                      (:code (ex-data error)))
                                       {:execution_state "missing"})))
                           events (:events reply)]
                       (doseq [event events]
                         (receive (assoc event :execution_id execution)))
                       (when (and (empty? events)
                                  (contains? #{"missing" "interrupted" "finished"} (:execution_state reply)))
                         (finish-missing! execution))
                       (when-let [next-run (current-run execution)]
                         (when (= (:sequence run) (:sequence next-run))
                           (m/? (async/task (m/sleep (if reply 250 2000)))))
                         (recur)))))))
        poll! (fn [execution]
                (locking gate
                  (when (and (not @ended?) (= execution (:execution @active)))
                    (when-let [cancel @polling] (cancel))
                    (reset! polling ((poll execution) (fn [_]) (fn [_]))))))]
    ;; A new Server process must never replay an unknown external execution.
    (when (and (:active? resume) (nil? recovered)) (end (:turn resume) :interrupted))
    (when recovered (poll! (:execution recovered)))
    (let [admit (fn [message]
                  (locking gate
                             (when (or @ended? @active)
                               (throw (ex-info "External execution is not available" {:code :execution_held})))
                             (let [run {:execution (str (random-uuid)) :turn @next-turn :ordinal 0 :sequence 0 :discarded #{}}
                                   turn (:turn run)]
                               (publish (cond-> {:kind :external/started :turn turn :messages [message]}
                                          recoverable? (assoc :execution (:execution run)))
                                        {:status :running :turns {turn {:status :running :user-messages [message]
                                                                      :external-items {}}}})
                               (reset! active run)
                               (reset! latest-execution (:execution run))
                               run)))
          interrupt (fn [run turn]
                      (locking gate (when (identical? run @active) (end turn :interrupted))))
          submit (fn [message]
                   (m/sp
                     (let [{:keys [execution turn] :as run} (admit message)]
                       (try
                         (m/? (dispatch! (if recoverable? :agent-start-recoverable :agent-start)
                                         (cond-> {:execution_id execution :message (dissoc message :time)}
                                           @conversation-id (assoc :external_conversation_id @conversation-id))))
                         (when recoverable? (poll! execution))
                         {:turn-id turn}
                         (catch Exception error
                           (if (and recoverable? (uncertain-starts (:code (ex-data error))))
                             (poll! execution)
                             (interrupt run turn))
                           (throw error))))))]
      {:signal signal :external-report! #(receive (dissoc % :sequence)) :submit-user-input! submit :submit-message! submit
       :external-title! (fn [execution title rename!]
                          (locking gate
                            (when (and (not @ended?) (string? execution) (= execution @latest-execution)
                                       (string? title) (<= (count title) 1024) (not (str/blank? title)))
                              (rename! title))))
       :shutdown! (fn []
                    (locking gate
                      (publish!)
                      (when-let [cancel @polling] (cancel))))
       :steer-turn! (fn [turn text]
                      (m/sp
                        (let [run @active]
                          (when-not (= turn (:turn run))
                            (throw (ex-info "External turn is no longer running" {:code :steer_unavailable})))
                          (m/? (dispatch! :agent-steer {:execution_id (:execution run) :text text}))
                          {:accepted true})))
       :cancel-turn! (fn [turn]
                       (m/sp
                         (let [run @active]
                           (when (= turn (:turn run))
                             (m/? (dispatch! :agent-cancel {:execution_id (:execution run)}))))))})))

(defn start!
  ([persistence dispatch!] (start-runtime! persistence dispatch! false))
  ([persistence dispatch! recoverable?] (start-runtime! persistence dispatch! recoverable?)))
