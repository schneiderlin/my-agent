(ns com.zihao.my-agent-web.rf2.command-event
  "Shared re-frame2 command transport.

  [::execute {:op ... :input ... :on-success? ... :on-failure? ...}]
  POSTs to /api/command. On {:success true}, :on-success receives the parsed
  result appended. Failures append {:code :message} to :on-failure."
  (:require
   [com.zihao.agent-rf2-chat-surface.interface :as chat-surface]
   [re-frame.core :as rf]))

(def execute-id ::execute)
(def command-fx-id ::command)

(defn- command-id
  []
  (if-let [random-uuid (some-> js/globalThis .-crypto .-randomUUID)]
    (.call random-uuid (.-crypto js/globalThis))
    (str "command_" (.now js/Date) "_" (rand-int 1000000))))

(defn- command-payload
  [op input]
  (let [id (command-id)
        input (case op
                "assets/create" (assoc input :id (str "asset-" id))
                "assets/add-reference" (assoc input :reference-id (str "ref-" id))
                input)]
    {:op op :input input :mutation-id id}))

(defn- error-details
  "The `{:code :message}` shape command callbacks append, read from the shared
  transport error."
  [err]
  (let [{:keys [message response-body]} (chat-surface/error->data err)]
    {:code (or (get-in response-body [:error :code]) "request_failed")
     :message message}))

(rf/reg-fx
 command-fx-id
 (fn [_ {:keys [op input on-success on-failure]}]
   ;; The reply runs after this fx returned, so it dispatches through the frame
   ;; captured here; a global dispatch would carry no frame and be dropped.
   (let [{:keys [dispatch]} (rf/capture-frame)]
     (-> (chat-surface/post-json! "/api/command" (command-payload op (or input {})))
         (.then (fn [result]
                  (if (:success result)
                    (when on-success
                      (dispatch (conj on-success result)))
                    (when on-failure
                      (dispatch (conj on-failure
                                      (or (:error result)
                                          {:code "command_failed"
                                           :message "Command failed"})))))))
         (.catch (fn [err]
                   (when on-failure
                     (dispatch (conj on-failure (error-details err))))))))))

(rf/reg-event
 execute-id
 (fn [_cofx [_ command]]
   {:fx [[command-fx-id command]]}))
