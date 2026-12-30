(ns com.zihao.agent-rf2-chat-surface.ui.composer.sub
  (:require
   [com.zihao.agent-rf2-chat-surface.ui.annotation.model :as annotation]
   [com.zihao.agent-rf2-chat-surface.ui.composer.model :as model]
   [com.zihao.agent-rf2-chat-surface.ui.composer.paths :as paths]
   [com.zihao.agent-rf2-chat-surface.session.model :as session]
   [re-frame.core :as rf]
   [com.zihao.agent-rf2-chat-surface.scope :as scope]))

(def render-model-id ::render-model)
(def draft-id ::draft)  ;; the Thread's draft checkpoint, not the live text
(def last-intent-id ::last-intent)

(rf/reg-sub ::inputs
 (fn [db [_ context]]
   (let [state (scope/state db context)
         id (model/active-thread-id state)]
     [(if (and (:thread-id context) (session/enabled? state))
        (let [key (session/read-key db id)]
          (-> (select-keys state [:active-thread-id :rf2/host :account-preferences
                                  :models :plan-accounts :models-loading? :models-error])
              (paths/assoc-root id (paths/root state id))
              (assoc :resources (select-keys (:resources state) [key session/index-key]))))
        state)
      (annotation/pending db context id)])))

(rf/reg-sub render-model-id
 (fn [[_ context]] [[::inputs context]])
 (fn [[[state pending]] _]
   (merge (model/build-render-model state) pending)))

(rf/reg-sub
 draft-id
 (fn [db [_ context]] (:draft (model/module-state (scope/state db context)))))

(rf/reg-sub
 last-intent-id
 (fn [db [_ context]] (:last-intent (model/module-state (scope/state db context)))))
