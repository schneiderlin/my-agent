(ns com.zihao.agent-rf2-chat-surface.scope
  (:require [com.zihao.agent-rf2-chat-surface.ui.composer.paths :as composer]
            [com.zihao.agent-rf2-chat-surface.ui.conversation.paths :as conversation]
            [com.zihao.agent-rf2-chat-surface.ui.thread-title.paths :as title]))

(def default-root-path [])

(defn root-path [value]
  (vec (or (if (map? value) (:root-path value) value) default-root-path)))

(defn context
  ([] {:root-path default-root-path})
  ([value] (cond-> {:root-path (root-path value)}
             (:thread-id value) (assoc :thread-id (:thread-id value)))))

(defn state [db value]
  (let [surface (get-in db (root-path value) {})]
    (if-let [id (:thread-id value)]
      (-> surface
          (assoc :active-thread-id id)
          (title/assoc-root (get-in (title/root surface) [:threads id]))
          (conversation/assoc-root (get-in surface (conversation/thread-root-path id))))
      surface)))

(defn assoc-state [db value scoped-state]
  (let [path (root-path value)]
    (if-let [id (:thread-id value)]
      ;; The binding is a read projection, never a selection change. Commit only
      ;; the writable modules, not the projected surface or resource cache.
      (let [composer-path (into path (composer/thread-root-path id))
            title-path (into path (conj title/root-path :threads id))
            title-state (title/root scoped-state)
            conversation-path (into path (conversation/thread-root-path id))
            draft (composer/root scoped-state id)
            local (conversation/root scoped-state)]
        (cond-> db
          (not (identical? title-state (get-in db title-path))) (assoc-in title-path title-state)
          (not (identical? draft (get-in db composer-path))) (assoc-in composer-path draft)
          (not (identical? local (get-in db conversation-path))) (assoc-in conversation-path local)))
      (if (seq path) (assoc-in db path scoped-state) scoped-state))))

(defn update-state [db value f & args]
  (assoc-state db value (apply f (state db value) args)))

(defn event-context
  "Returns [context payload]. New event calls put {:root-path [...]} first;
  legacy calls omit it and continue to address the root instance."
  [event]
  (let [candidate (second event)]
    (if (and (map? candidate) (contains? candidate :root-path))
      [(context candidate) (nnext event)]
      [(context) (next event)])))

(defn event [id root & args]
  (into [id (context root)] args))
