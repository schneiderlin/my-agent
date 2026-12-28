(ns com.zihao.my-agent-web.rf2.ui.trajectory.event
  (:require
   [re-frame.core :as rf]
   [com.zihao.my-agent-web.rf2.ui.trajectory.model :as model]))

(def toggle-id ::toggle)
(def select-segment-id ::select-segment)
(def locate-conversation-item-fx-id ::locate-conversation-item)

(defn- matching-conversation-node
  [{:keys [anchor-id]}]
  (some (fn [node]
          (when (= anchor-id (.getAttribute node "data-item-id"))
            node))
        (array-seq (.querySelectorAll js/document
                                     "[data-module='conversation'] [data-item-id]"))))

(rf/reg-fx
 locate-conversation-item-fx-id
 (fn [_ target]
   (doseq [node (array-seq (.querySelectorAll js/document
                                               "[data-trajectory-target]"))]
     (.removeAttribute node "data-trajectory-target"))
   (when-let [node (matching-conversation-node target)]
     (.setAttribute node "data-trajectory-target" "true")
     (.setAttribute node "tabindex" "-1")
     (.focus node #js {:preventScroll true})
     (.scrollIntoView node #js {:behavior "smooth"
                                :block "center"}))))

(rf/reg-event
 toggle-id
 (fn [{:keys [db]} _event]
   {:db (model/toggle-expanded db)}))

(rf/reg-event
 select-segment-id
 (fn [{:keys [db]} [_ segment]]
   (cond-> {:db (model/select-segment db (:id segment))}
     (:locatable? segment)
     (assoc :fx [[locate-conversation-item-fx-id
                  (select-keys segment [:anchor-id])]]))))
