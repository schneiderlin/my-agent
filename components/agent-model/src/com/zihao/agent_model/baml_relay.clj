(ns com.zihao.agent-model.baml-relay
  "Typed Java relay calls as cancellable Missionary tasks."
  (:require [com.zihao.agent-async.interface :as async])
  (:import [baml_sdk Fns RelayRequest RelayResult RelayStreamEvent RelayUsage RelayError
            RelayFixture RelayFixtureMode RelayModel RelayModelKind RelayProgram RelayAgentTurnInput]
           [baml_sdk.ai Journal]
           [java.util.function Consumer BiConsumer]
           [java.util.concurrent CancellationException]
           [missionary Cancelled]))

(defn- args->clj [value]
  ;; Generated `unknown` values contain Java maps/lists, including nested ones.
  (cond
    (instance? java.util.Map value)
    (into {} (map (fn [[k v]] [k (args->clj v)])) value)
    (instance? java.util.List value) (mapv args->clj value)
    :else value))

(defn- usage->clj [^RelayUsage usage]
  (when usage
    {:input-tokens (.input_tokens usage) :output-tokens (.output_tokens usage)
     :cached-input-tokens (.cached_input_tokens usage)
     :cache-write-input-tokens (.cache_write_input_tokens usage)
     :uncached-input-tokens (.uncached_input_tokens usage)
     :reasoning-tokens (.reasoning_tokens usage)}))

(defn- error->clj [^RelayError error]
  (when error
    {:category (keyword (.name (.category error)))
     :stage (keyword (.name (.stage error))) :model (.model error)
     :provider (.provider error) :status-code (.status_code error)
     :message (.message error) :retryable? (.retryable error)
     :diagnostic (.diagnostic error)}))

(defn- event->clj [^RelayStreamEvent event]
  (case (.name (.kind event))
    "TextDelta" {:kind :text-delta :text (.text event)}
    "ReasoningDelta" {:kind :reasoning-delta :thinking (.reasoning event)}
    "ToolUseDone" (let [tool (.tool_use event)]
                    {:kind :tool-use-done
                     :tool-call {:id (.id tool) :name (.name tool)
                                 :args (args->clj (.args tool))}})
    "Usage" {:kind :usage :usage (usage->clj (.usage event))
             :stop-reason (.stop_reason event)}
    "Done" {:kind :done :usage (usage->clj (.usage event))
            :stop-reason (.stop_reason event)}
    "Error" {:kind :error :error (error->clj (.error event))}))

(defn- result->clj [^RelayResult result]
  {:ok? (.ok result) :program (keyword (.name (.program result)))
   :model (.model result) :turn-json (.turn_json result)
   :output-json (.output_json result) :usage (usage->clj (.usage result))
   :stop-reason (.stop_reason result) :error (error->clj (.error result))})

(defn invoke-task
  "Cold task: one Java request per execution. emit! receives ordered event maps
   and must return promptly without throwing. The task returns the authoritative
   RelayResult map; a model failure is {:ok? false}, not a task exception."
  [^RelayRequest request emit!]
  (fn [success failure]
    (try
      (let [bindings (dissoc (get-thread-bindings) clojure.lang.Compiler/LOADER)
            callback (fn [f] (async/call #(with-bindings bindings (f))))
            call (Fns/relay_invoke_stream_async request
                   (reify Consumer
                     (accept [_ event]
                       (callback #(emit! (event->clj event))))))]
        (.whenComplete call
          (reify BiConsumer
            (accept [_ result error]
              (callback #(if error
                           (failure (if (instance? CancellationException error)
                                      (Cancelled. "Model request cancelled") error))
                           (success (result->clj result)))))))
        ;; Keep the original future: derived stages do not cancel the engine.
        #(when-not (.isDone call) (.cancel call true)))
      (catch Exception error
        (failure error)
        (fn [])))))

(defn fixture-request
  "A generated Java request for the real BAML fixture (no provider/network).

   `program` selects the relay program identity, which is what traces record; a
   knowledge-graph caller passes `:GraphExtractor` or `:GraphAuditor`."
  [{:keys [request-id text thinking chunk-size tool-name tool-args-json failures program]
    :or {request-id (str (random-uuid)) text "Fixture response"
         thinking "Check the dependencies, then answer." chunk-size 3
         program :AgentTurn}}]
  (let [fixture (RelayFixture. RelayFixtureMode/Fixed text thinking nil nil
                  11 nil 7 tool-name tool-args-json (long chunk-size) failures nil)
        model (RelayModel. "missionary-fixture" RelayModelKind/Fixture
                nil nil nil nil nil nil nil nil nil nil nil fixture)]
    (RelayRequest. "local-playground" request-id
      (RelayProgram/valueOf (name program)) model
      (RelayAgentTurnInput. "Answer the user's request." (Journal. []) []) nil nil)))
