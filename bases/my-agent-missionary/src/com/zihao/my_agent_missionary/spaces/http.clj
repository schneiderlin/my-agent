(ns com.zihao.my-agent-missionary.spaces.http
  (:require [clojure.string :as str]
            [com.zihao.my-agent-missionary.spaces.avatar :as avatar]
            [com.zihao.my-agent-missionary.spaces.store :as store]
            [com.zihao.my-agent-missionary.spaces.work :as work]
            [com.zihao.my-agent-missionary.spaces.workspace :as workspace]))

(defn directory [{:keys [spaces catalogue] :as host} uid]
  (merge ((:workspace spaces) uid) (workspace/options host uid)
         {:directories (work/directories catalogue uid)}))

(def ^:private fields
  {"create-space" [:title] "post" [:space :body]
   "set-avatar" [:kind :target]
   "add-member" [:space :member] "remove-member" [:space :member]
   "invite-bot" [:space :bot] "remove-bot" [:space :bot]
   "attach" [:space :thread] "detach" [:space :thread] "save-bot" []})

(defn- settings [{:keys [trigger memory] :as values}]
  (store/require! (and (map? values) (#{"all" "mentions" "off"} trigger)) :invalid_bot_settings)
  (let [base (assoc (select-keys values [:name :model-id :soul :skills]) :trigger (keyword trigger))]
    (if (or (contains? values :prompt) (contains? values :tool-ids))
      (assoc base :prompt (:prompt values) :tool-ids (:tool-ids values))
      (do (store/require! (boolean? memory) :invalid_bot_settings)
          (assoc base :definition (:definition values) :memory? memory)))))

(defn command! [spaces uid {:keys [op bot share-history] :as data}]
  ;; Only these human commands cross the browser boundary. Never forward actor,
  ;; provider, assignment or Session identity supplied by a client.
  (let [required (fields op)]
    (store/require! (and required (every? #(and (string? (data %)) (not (str/blank? (data %)))) required)
                         (or (nil? bot) (string? bot))) :invalid_request)
    (when (= op "set-avatar")
      (store/require! (or (string? (:avatar data)) (true? (:remove data))) :invalid_avatar))
    (let [request (cond-> (assoc (select-keys data required) :op (keyword op))
                    (and (#{"create-space" "save-bot" "set-avatar"} op) (some? (:avatar data)))
                    (assoc :image (avatar/encode (:avatar data)))
                    (= op "save-bot") (assoc :bot bot :settings (settings (:settings data)))
                    (= op "attach") (assoc :share-history? (true? share-history)))
          result ((:command! spaces) uid request)]
      (case op
        "create-space" {:space result}
        "save-bot" {:bot (:id result)}
        "post" result
        {:ok true}))))
