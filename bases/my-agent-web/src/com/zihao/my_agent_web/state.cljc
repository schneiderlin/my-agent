(ns com.zihao.my-agent-web.state
  (:require
   [com.zihao.agent-rf2-chat-surface.interface :as chat-surface]))

(def default-state
  {:route {:name :pages/home}
   :threads []
   :workdirs []
   :agent-options []
   ;; Account preferences this app edits. The shared chat surface owns the
   ;; defaults and the composer behavior they describe; `settings.model/preferences`
   ;; owns the wire normalization.
   :account-preferences chat-surface/default-account-preferences
   :running-thread-ids #{}
   :active-thread-id nil
   :active-thread nil
   :conversation-items-by-thread-id {}
   :thread-details-by-id {}
   :ui {:layout-mode :desktop
        :mobile {:thread-view? false
                 :details-open? false}
        :thread-filter-title ""
        :thread-filter-workdir-id ""
        :trajectory {:expanded? false
                     :selected-segment-id nil}
        ;; Mirrors `thread-list.model/normalize-new-thread-modal`, the shape the
        ;; modal actually reads.
        :new-thread-modal {:open? false
                           :workflow "agent"
                           :execution-profile nil
                           :model-id nil
                           :reasoning-effort nil
                           :runner-id nil
                           :workdir-id nil
                           :task-enabled? false
                           :task-schema "search-tree"
                           :task-goal ""}
        :add-workdir-modal {:open? false
                            :path ""
                            :name ""
                            :return-to nil
                            :error nil}
        :loading? true
        :submitting? false
        :error nil}})

(defn build-state-fixture
  "Build a stable V1 state fixture by merging partial overrides."
  ([] default-state)
  ([overrides]
   (merge default-state overrides)))
