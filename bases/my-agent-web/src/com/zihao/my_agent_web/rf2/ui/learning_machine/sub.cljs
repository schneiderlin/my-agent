(ns com.zihao.my-agent-web.rf2.ui.learning-machine.sub
  "The learning surface's read graph.

   Two cheap layer-1 readers slice app-db (explicit or active thread, and the session
   keys learning derives from), and everything expensive — the question
   projection, the merged state, the plan's geometry — hangs off them as derived
   subscriptions. re-frame re-runs a derived sub only when its inputs change by
   `=`, so a streaming message, which lands in the row cache the session slice
   leaves out, does not re-derive the question or the plan."
  (:require
   [com.zihao.agent-rf2-chat-surface.interface :as chat-surface]
   [re-frame.core :as rf]
   [com.zihao.my-agent-web.rf2.ui.learning-machine.model :as model]))

(def active-learning-id ::active-learning)
(def state-id ::state)
(def render-model-id ::render-model)
(def roadmap-id ::roadmap)

(rf/reg-sub
 ::thread-id
 (fn [db [_ id]] (or id (:active-thread-id db))))

(rf/reg-sub
 ::session-data
 (fn [db [_ id]] (model/session-data db (or id (:active-thread-id db)))))

(rf/reg-sub
 active-learning-id
 (fn [[_ id]] [[::thread-id id] [::session-data id]])
 (fn [[thread-id data] _query]
   (model/active-learning thread-id data)))

(rf/reg-sub
 ::local
 (fn [db [_ id]] (get-in db (model/local-path db id))))

(rf/reg-sub
 state-id
 (fn [[_ id]] [[active-learning-id id] [::local id]])
 (fn [[projection local] _query]
   (model/merge-draft projection local)))

(rf/reg-sub
 ::submit-shortcut
 (fn [db _query] (chat-surface/submit-shortcut db)))

(rf/reg-sub
 render-model-id
 (fn [[_ id]] [[state-id id] [::submit-shortcut]])
 (fn [[state submit-shortcut] _query]
   (model/render-model state submit-shortcut)))

(rf/reg-sub
 roadmap-id
 (fn [[_ id]] [[::thread-id id] [::session-data id]])
 (fn [[thread-id data] _query]
   (model/roadmap-render-model thread-id data)))
