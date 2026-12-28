(ns com.zihao.my-agent-missionary.desktop-plan
  "A registration is durable. Consent to spend its quota lasts one Desktop run."
  (:require [clojure.string :as str]
            [com.zihao.my-agent-missionary.chatgpt-auth :as auth])
  (:import [java.nio.charset StandardCharsets]
           [java.util UUID]))

(defn- model [registration {:keys [slug display_name context_window visibility]}]
  (when (and (= "list" visibility) (string? slug) (not (str/blank? slug)))
    (let [window (if (and (pos-int? context_window) (> context_window 4096)) context_window 128000)]
      {:id (str (UUID/nameUUIDFromBytes (.getBytes (str registration ":" slug) StandardCharsets/UTF_8)))
       :provider-id "chatgpt-plan" :protocol :openai-responses
       :name (str "ChatGPT · " (or (not-empty display_name) slug)) :remote-model slug
       ;; A local compaction reserve, never a Responses request parameter.
       :context-window window :max-output-tokens (min 16384 (quot window 4))
       :supports-images false :effort-options []})))

(defn- active? [status id]
  (and id (= id (:active status)) (some #(and (= id (:id %)) (:connected %)) (:accounts status))))

(defn- available [{:keys [service owner state]} user]
  (let [{:keys [registration enabled models]} @state]
    (when (and user (= user @owner) enabled (active? (auth/status service) registration))
      models)))

(defn- token! [{:keys [service state] :as plan} user config]
  (let [snapshot @state
        valid? #(and (identical? snapshot @state) (= user (:user-id config))
                     (nil? (:collaboration config))
                     (= :chatgpt-plan (:provider-source config))
                     (some (fn [m] (and (= (:id m) (:model-id config))
                                        (= (:remote-model m) (:remote-model config))
                                        (= (:provider-id m) (:provider-id config))))
                           (available plan user)))]
    (or (when (valid?)
          (let [token (auth/access-token! service (:registration snapshot))]
            (when (valid?) token)))
        (throw (ex-info "ChatGPT account unavailable" {:code :model_not_found})))))

(defn open! [dir]
  (let [plan {:service (auth/service dir) :owner (atom nil) :state (atom {})}]
    (assoc plan :chatgpt-models (partial available plan) :chatgpt-token! (partial token! plan))))

(defn close! [{:keys [state service]}]
  (reset! state {})
  (auth/close! service))

(defn- status [{:keys [service state]}]
  (let [{:keys [working error registration enabled models]} @state
        result (auth/status service)
        current? (active? result registration)]
    (cond-> (assoc result :enabled (boolean (and current? enabled))
                          :model-count (if current? (count models) 0)
                          :pending (boolean (or working (:pending result))))
      error (assoc :error error))))

;; The private pipe also handles update/quit. Never wait for network IO there.
(defn- background! [state f]
  (let [job (assoc {} :working true)]
    (reset! state job)
    (future
      (let [result (try (f) (catch Exception e {:error (or (:error (ex-data e)) :unavailable)}))]
        (compare-and-set! state job result)))))

(defn command! [{:keys [state service] :as plan} {:keys [op id]}]
  (let [{:keys [pending enabled] :as before} (status plan)]
    (try
      (cond
        (= op "status") before
        (= op "disable") (do (reset! state {}) (status plan))
        pending before
        (and enabled (#{"authorize" "select"} op)) (assoc before :error :disable-first)
        (= op "authorize") (do (reset! state {})
                               (let [url (auth/authorize! service id)] (assoc (status plan) :url url)))
        :else
        (do
          (case op
            "select" (do (reset! state {}) (auth/select! service id))
            "sign-out" (background! state #(do (auth/sign-out! service id) {}))
            ("enable" "refresh")
            (if (active? before id)
              (background! state #(let [models (into [] (keep (partial model id)) (auth/models! service id))]
                                       (if (seq models)
                                         {:registration id :models models :enabled (or enabled (= op "enable"))}
                                         {:error :no-models})))
              (throw (ex-info "Account changed" {:error :not-active})))
            (throw (ex-info "Unsupported command" {:error :unsupported})))
          (status plan)))
      (catch Exception e (assoc (status plan) :error (or (:error (ex-data e)) :unavailable))))))
