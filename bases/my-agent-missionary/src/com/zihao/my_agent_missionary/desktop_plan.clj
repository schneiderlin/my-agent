(ns com.zihao.my-agent-missionary.desktop-plan
  (:require [com.zihao.my-agent-missionary.chatgpt-auth :as auth])
  (:import [java.nio.charset StandardCharsets]
           [java.util UUID]))

(defn- model [{:keys [id label]} {:keys [slug display_name context_window supports-images effort-options default-effort]}]
  {:id (str (UUID/nameUUIDFromBytes (.getBytes (str id ":" slug) StandardCharsets/UTF_8)))
   :provider-id (str "chatgpt-plan:" id) :provider-label label :provider-source :chatgpt-plan
   :protocol :openai-responses :name display_name :remote-model slug
   ;; A local compaction reserve, never a Responses request parameter.
   :context-window context_window :max-output-tokens (min 16384 (quot context_window 4))
   :supports-images (boolean supports-images) :effort-options (or effort-options []) :default-effort default-effort})

(defn- status [{:keys [service state]}]
  (let [{:keys [working error]} @state
        result (auth/status service)
        accounts (mapv (fn [account]
                         (assoc account :models (mapv (partial model account) (:models account))))
                       (:accounts result))]
    (cond-> (assoc result :accounts accounts)
      working (assoc :pending true)
      error (assoc :error error))))

(defn- available [{:keys [owner] :as plan} user]
  (when (and user (= user @owner))
    (into [] (mapcat :models) (:accounts (status plan)))))

(defn- registration [{:keys [owner] :as plan} user config]
  (when (and user (= user @owner (:user-id config)) (nil? (:collaboration config))
             (= :chatgpt-plan (:provider-source config)))
    (some (fn [{:keys [id models]}]
            (when (some #(and (= (:id %) (:model-id config))
                              (= (:remote-model %) (:remote-model config))
                              (= (:provider-id %) (:provider-id config))) models)
              id))
          (:accounts (status plan)))))

(defn- token! [{:keys [service] :as plan} user config]
  (or (when-let [id (registration plan user config)]
        (let [token (auth/access-token! service id)]
          (when (= id (registration plan user config)) token)))
      (throw (ex-info "ChatGPT account unavailable" {:code :model_not_found}))))

(defn open! [dir & [report!]]
  (let [plan {:service (auth/service dir report!) :owner (atom nil) :state (atom {})}]
    (assoc plan :chatgpt-models (partial available plan) :chatgpt-token! (partial token! plan))))

(defn close! [{:keys [state service owner]}]
  (reset! owner nil)
  (reset! state {})
  (auth/close! service))

;; The private pipe also handles update/quit. Never wait for network IO there.
(defn- background! [state f]
  (let [job (reset! state {:working true})]
    (future
      (let [result (try (f) {} (catch Exception e {:error (or (:error (ex-data e)) :unavailable)}))]
        (compare-and-set! state job result)))))

(defn command! [{:keys [state service] :as plan} {:keys [op id label]}]
  (locking state
    (let [{:keys [pending] :as before} (status plan)]
      (try
        (cond
          (= op "status") before
          (= op "cancel") (do (auth/cancel! service) (status plan))
          pending before
          :else
          (do
            (reset! state {})
            (case op
              "authorize" (let [url (auth/authorize! service id label)] (assoc (status plan) :url url))
              "rename" (do (auth/rename! service id label) (status plan))
              "sign-out" (do (background! state #(auth/sign-out! service id)) (status plan))
              "refresh" (do (background! state #(auth/refresh-catalog! service id)) (status plan))
              (assoc before :error :unsupported))))
        (catch Exception e (assoc (status plan) :error (or (:error (ex-data e)) :unavailable)))))))
