(ns com.zihao.my-agent-web.rf2.surface-integration-test
  (:require [cljs.test :refer [deftest is use-fixtures]]
            [com.zihao.agent-rf2-chat-surface.session.model :as session]
            [com.zihao.agent-rf2-chat-surface.markdown :as markdown]
            [com.zihao.my-agent-web.rf2.ui.thread-list.event :as thread-event]
            [com.zihao.my-agent-web.rf2.ui.thread-list.model :as thread-model]
            [com.zihao.my-agent-web.rf2.ui.thread-list.paths :as thread-paths]
            [com.zihao.my-agent-web.rf2.ui.thread-list.sub :as thread-sub]
            [com.zihao.my-agent-web.rf2.ui.spaces.live :as spaces]
            [re-frame.registrar :as registrar]
            [re-frame.core :as rf]
            [re-frame.test-support :as ts]))

(use-fixtures :each (ts/make-reset-runtime-fixture {}))

(defn- handle [db [id :as event]]
  ((registrar/handler :event id) {:db db} event))

(deftest round-preview-restarts-on-retry
  (let [key (session/session-key "s")
        patch #(hash-map :kind :delta :turns {1 {:rounds {0 %}}})
        snapshot (assoc (patch {:text "old" :thinking "old thought" :tool-calls {"stale" {}}}) :kind :snapshot)
        state (reduce (partial session/ingest key) nil
                      [snapshot (patch {:reset? true :status :running :text "new"}) (patch {:text " text"})])]
    (is (= {:status :running :text "new text"} (get-in state [:turns 1 :rounds 0])))))

(deftest markdown-renders-data-not-raw-html
  (let [item (markdown/project {:type :assistant :content "**bold** <script>bad</script> [unsafe](javascript:alert%281%29)"})
        nodes (tree-seq vector? seq (:content-hiccup item))]
    (is (some #(and (vector? %) (= :strong (first %))) nodes))
    (is (not-any? #(and (vector? %) (#{:script :a} (first %))) nodes))))

(deftest contextual-session-create-retains-binding-after-model-load
  (let [db {:rf2/host {:kind :missionary}
            :split-server? true
            :rf2/native-host {:runner-id "native"}
            :ui {:new-thread-modal {:runner-id "other" :workdir-id "/first"}}
            :resources {session/runners-key
                        {:data {:runners {"native" {:id "native" :online? true :directories ["/shared"]}
                                          "other" {:id "other" :online? true :directories ["/first" "/shared"]}}}}}}
        opened (:db (handle db [thread-event/open-new-thread-modal-id
                               {:workdir-id (pr-str ["other" "/shared"])}]))
        loaded (:db (handle opened [thread-event/models-loaded-id
                                    {:models [{:id "model" :name "Model"
                                               :effort-options ["low" "high"] :default-effort "high"}]}]))]
    (is (= ["other" "/shared"]
           (mapv (get-in opened thread-paths/new-thread-modal-path) [:runner-id :workdir-id])))
    (is (= {:model-id "model" :runner-id "other" :workdir "/shared" :effort "high"}
           (get-in (thread-model/create-thread-command-intent loaded) [:request :body])))))

(deftest thread-list-render-model-reads-spaces-from-its-own-resource
  ;; The session presentation intentionally retains only the session index. A
  ;; bot name must nevertheless reach the new-thread model from the separate
  ;; Spaces resource; putting it only in the raw db would hide this regression.
  (let [db {:rf2/host {:kind :missionary}
            :active-thread-id "s"
            :models []
            :resources {session/index-key {:data {:sessions {}}}
                        spaces/directory-key {:status :success
                                              :data {:user-id "u"
                                                     :bots [{:id "bot-1" :name "Before"}]
                                                     :spaces [] :threads [] :definitions [] :tools []}}}}
        render (rf/compute-sub [thread-sub/render-model-id] db)]
    (is (= "Before" (-> render :space-directory :bots (get "bot-1") :name)))))
