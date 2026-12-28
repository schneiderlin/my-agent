(ns com.zihao.my-agent-minimal-ui.composer.scenes
  (:require [com.zihao.agent-rf2-chat-surface.interface :as chat]
            [com.zihao.re-frame-playbook.interface :as pb]
            [re-frame.core :as rf]))

(defn fixture [variant]
  (let [id "composer-preview"
        session (cond-> {:metadata {:config {:supports-images true}}}
                  (= variant :running) (assoc :turns {1 {:status :running}})
                  (= variant :annotation) (assoc :annotation-drafts
                                                 [{:id "note" :quote "A draft belongs to one thread."
                                                   :comment "What happens when I switch threads?"}]))
        local (case variant
                :attachment {:attachments [{:upload-id "image" :name "sky.svg"
                                            :preview-url "data:image/svg+xml,%3Csvg xmlns='http://www.w3.org/2000/svg' width='80' height='60'%3E%3Crect width='80' height='60' fill='skyblue'/%3E%3C/svg%3E"}]}
                :failure {:draft ["Try this message again"] :error "Connection lost"}
                {})]
    {:active-thread-id id
     :rf2/host {:kind :missionary :capabilities #{:completions}}
     :resources (cond-> {(chat/session-key id) {:status :success :data session}}
                  (= variant :thread-reference)
                  (assoc chat/session-index-key
                         {:status :success
                          :data {:sessions {"child-1" {:id "child-1" :title "解析器测试" :handle "parser-scan"}
                                            "child-2" {:id "child-2" :title "前端回归测试" :handle "ui-check"}}}}))
     :ui {:composer {:threads {id local}}}}))

(rf/reg-event ::init (fn [_ [_ variant]] {:db (fixture variant)}))

(defn scenes [component]
  (pb/module-scenes
   {:app-ns "my-agent-web" :module-id :minimal-composer :title "Minimal Composer" :component component
    :states (mapv (fn [variant] [variant {:design-system :minimal} {:initial-events [[::init variant]]}])
                  [:idle :thread-reference :running :attachment :annotation :failure])}))
