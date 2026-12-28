(ns com.zihao.agent-rf2-chat-surface.ui.annotation
  (:require [com.zihao.agent-rf2-chat-surface.http :as http]
            [com.zihao.agent-rf2-chat-surface.session.model :as session]
            [com.zihao.agent-rf2-chat-surface.ui.annotation.model :as annotation-model]
            [re-frame.core :as rf]))

(rf/reg-event ::busy
  (fn [{:keys [db]} [_ context thread-id busy?]]
    {:db (update-in db (annotation-model/busy-path context thread-id) (fnil + 0) (if busy? 1 -1))}))

(rf/reg-sub ::by-reply
  (fn [db [_ session-key]]
    (annotation-model/notes-by-reply (session/data db session-key))))

(rf/reg-sub ::for-reply
  (fn [[_ key _ _]] [[::by-reply key]])
  (fn [[index] [_ _ turn round]] (get index [turn round])))

(defn mutate! [dispatch context thread-id method entry]
  (dispatch [::busy context thread-id true])
  (-> (http/request! {:url (str "/api/sessions/" (js/encodeURIComponent thread-id) "/annotations")
                      :method method :body entry})
      (.finally (fn [] (dispatch [::busy context thread-id false])))))
