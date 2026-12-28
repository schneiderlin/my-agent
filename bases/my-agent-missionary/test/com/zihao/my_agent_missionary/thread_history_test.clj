(ns com.zihao.my-agent-missionary.thread-history-test
  (:require [clojure.edn :as edn]
            [clojure.test :refer [deftest is]]
            [com.zihao.agent-session-state.interface :as state]
            [com.zihao.agent-session-state.interface.chat :as chat]
            [com.zihao.my-agent-missionary.thread-history :as history]
            [missionary.core :as m]))

(def turn
  {:status :completed :user-messages [{:text "question"}]
   :rounds {0 {:status :completed :text "answer"
               :result {:text "answer" :tool-calls [{:id "a/b" :name "lookup"}]}}}})

(def sessions
  (atom {:read-thread!
         (fn [account {:keys [id locations?] :as request}]
           (m/sp
             (when-not (= [account id] ["owner" "t"])
               (throw (ex-info "Unavailable" {:code :session_not_found})))
             (state/project-history {:turns {1 turn}}
                                    (assoc request :location-thread-id (when locations? id)))))}))

(deftest saved-locations-address-the-same-rows-as-chat
  (let [{:keys [read-thread resolve-location]} (history/callbacks sessions "owner")
        page (read-thread "t" {:detail :transcript})
        address (edn/read-string (pr-str (get-in page [:turns 0 :rounds 0 :location])))
        {:keys [before message after]} (resolve-location address {:before 1 :after 1})]
    (is (= address (get-in (read-thread "t" {}) [:turns 0 :answer-location])))
    (is (= (mapv :id (chat/turn-items "t" 1 turn))
           (mapv #(get-in % [:location :row-id]) [(first before) message (first after)])))
    (is (= ["question" "answer" "lookup"] [(:text (first before)) (:text message) (:tool (first after))]))
    (is (= {:error :message_not_found} (resolve-location (assoc address :row-id "gone") {})))
    (is (= {:error :invalid_thread_location} (resolve-location (assoc address :user-id "owner") {})))
    (is (= {:error :thread_not_found}
           ((:resolve-location (history/callbacks sessions "other")) address {:user-id "owner"})))))