(ns com.zihao.my-agent-graphite-ui.conversation.render-test
  (:require
   [clojure.string :as str]
   [clojure.test :refer [deftest is testing]]
   [com.zihao.agent-rf2-chat-surface.interface :as chat-surface]
   [com.zihao.agent-rf2-chat-surface.session.model :as session]
   [com.zihao.agent-rf2-chat-surface.session.row :as row]
   [com.zihao.agent-rf2-chat-surface.ui.conversation.model :as model]
   [com.zihao.my-agent-graphite-ui.conversation.render :as render]
   [com.zihao.agent-rf2-chat-surface.ui.tool-result.model :as tool-model]))

(defn- nodes
  [node]
  (tree-seq coll? seq node))

(defn- attr-values
  [node attr]
  (keep #(when (map? %) (get % attr)) (nodes node)))

(defn- tool-row-disclosure?
  "The disclosure of one tool row — the row itself, not the group around it."
  [node]
  (some (fn [candidate]
          (and (vector? candidate)
               (= :ui-collapsible (first candidate))
               (str/includes? (str (:class (second candidate))) "tool-compact")))
        (nodes node)))

(defn- disclosure-parts
  "The root attrs and the panel attrs of one rendered disclosure."
  [candidate]
  {:root (second candidate)
   :panel (some (fn [child]
                  (when (and (vector? child)
                             (= :ui-collapsible-panel (first child)))
                    (second child)))
                (drop 2 candidate))})

(defn- tool-row-panel
  "The panel of one tool row, whether or not it holds anything yet."
  [node]
  (some (fn [candidate]
          (when (and (vector? candidate)
                     (= :ui-collapsible (first candidate))
                     (str/includes? (str (:class (second candidate))) "tool-compact"))
            (some #(when (and (vector? %)
                              (= :ui-collapsible-panel (first %)))
                     %)
                  (drop 2 candidate))))
        (nodes node)))

(defn- group-panels
  "The panels of the tool-group disclosures in one render."
  [node]
  (->> (nodes node)
       (filter #(and (vector? %)
                     (= :ui-collapsible (first %))
                     (= "tool-group" (:data-item-type (second %)))))
       (map disclosure-parts)
       (map :panel)))

(defn- link-node-with-text
  "The rendered element whose label is `text`. Link affordances are read from
   the element itself, because the destination's kind is client-classified and
   never travels as an attribute."
  [node text]
  (some (fn [candidate]
          (when (and (vector? candidate)
                     (contains? #{:a :button :span} (first candidate))
                     (= text (last candidate)))
            candidate))
        (nodes node)))

(def diff-item
  {:type :tool
   :tool "edit"
   :step-id "tool-1"
   :arg {:filePath "src/example.clj"}
   :ui-diff {:available? true :old "before" :new "after"}})

(def ^:private diff-item-details-key
  "Toggling this section key expands the compact row's Details body."
  "tool-1::details")

(defn- diff-render-model [enhancement]
  (let [base-state {:active-thread-id "t-1"
                    :collapsed-tool-sections #{diff-item-details-key}
                    :conversation-items-by-thread-id {"t-1" [diff-item]}}
        request-key (model/diff-request-key "t-1" diff-item)]
    (cond-> (model/build-render-model base-state)
      enhancement (assoc :diff-enhancements {request-key enhancement}))))

(deftest clj-render-supports-empty-and-populated-render-models
  (testing "empty state renders static Hiccup without browser callbacks"
    (let [node (render/render (model/build-render-model {}))]
      (is (= "empty"
             (some #(when (and (map? %)
                               (= "conversation" (:data-module %)))
                      (:data-state %))
                   (nodes node))))
      (is (not-any? fn? (nodes node)))))

  (testing "fixture state renders through the same JVM leaf"
    (let [state {:active-thread-id "t-1"
                 :conversation-items-by-thread-id
                 {"t-1" [{:type :user
                           :step-id "u-1"
                           :content "Hello"}
                          {:type :assistant
                           :step-id "a-1"
                           :content "World"}]}}
          node (render/render (model/build-render-model state))]
      (is (= "ready" (first (attr-values node :data-state))))
      (is (= #{"user" "assistant"}
             (set (attr-values node :data-item-type))))
      (is (not-any? fn? (nodes node))))))

(deftest user-fork-action-uses-progressive-disclosure
  (let [state {:active-thread-id "t-1"
               :conversation-items-by-thread-id
               {"t-1" [{:type :user
                        :step-id "u-1"
                        :content "Hello"}]}}
        node (render/render (model/build-render-model state))]
    (is (some #{:details} (nodes node)))
    (is (some #{:summary} (nodes node)))
    (is (some #{model/fork-action} (attr-values node :data-action)))))

(deftest consecutive-tool-rows-render-in-a-default-closed-group
  (let [state {:active-thread-id "t-1"
               :conversation-items-by-thread-id
               {"t-1" [{:type :tool :step-id "tool-1" :tool "read" :status "completed"}
                        {:type :tool :step-id "tool-2" :tool "grep" :status "running"}
                        {:type :assistant :step-id "assistant-1" :content "Progress"}
                        {:type :tool :step-id "tool-3" :tool "read" :status "completed"}]}}
        render-model (model/build-render-model state)
        node (render/render render-model)
        tool-groups (filter #(and (map? %) (= "tool-group" (:data-item-type %)))
                            (nodes node))]
    (is (= 2 (count tool-groups)))
    (is (= "running" (:data-state (first tool-groups))))
    (testing "a group nobody opened stays closed"
      (is (= 2 (count (group-panels node))))
      (is (every? :hidden (group-panels node))))
    (testing "a group the landing names opens"
      (is (every? (comp not :hidden)
                  (group-panels (render/render (assoc render-model
                                                      :tool-groups-expanded? true))))))
    (is (= 3 (count (filter #{"tool"} (attr-values node :data-item-type)))))))

(deftest thinking-previews-the-first-line-and-keeps-the-full-text-collapsed
  (let [text "\nFirst line. Still here.\r\nSecond line"
        [tag _ trigger panel] (render/default-render-item
                               {:item {:type :thinking :id "a/thinking" :thinking text}})]
    (is (= :ui-collapsible tag))
    (is (some #{"First line. Still here."} (nodes trigger)))
    (is (not-any? #{text} (nodes trigger)))
    (is (:hidden (second panel)))
    (is (some #{text} (nodes panel)))))

(deftest user-item-with-a-markdown-projection-renders-markdown
  (testing "user item with a projection renders the projected tree"
    (let [state {:active-thread-id "t-1"
                 :conversation-items-by-thread-id
                 {"t-1" [{:type :user
                          :step-id "u-1"
                          :content "**bold**"
                          :content-hiccup [:div [:p [:strong "bold"]]]}]}}
          node (render/render (model/build-render-model state))]
      (is (some #{"markdown"} (attr-values node :data-markdown)))
      (is (some #(and (vector? %) (= :strong (first %))) (nodes node)))
      (is (some #{"bold"} (nodes node)))))
  (testing "user item without a projection keeps plain-text rendering"
    (let [state {:active-thread-id "t-1"
                 :conversation-items-by-thread-id
                 {"t-1" [{:type :user
                          :step-id "u-1"
                          :content "**bold**"}]}}
          node (render/render (model/build-render-model state))]
      (is (not-any? #{"markdown"} (attr-values node :data-markdown)))
      (is (some #{"**bold**"} (nodes node))))))

(deftest sent-annotations-use-the-hosts-dock-and-keep-a-pure-fallback
  (let [state {:active-thread-id "t-1"
               :conversation-items-by-thread-id
               {"t-1" [{:type :user
                        :step-id "u-1"
                        :content "review this"
                        :annotations [{:id "n-1" :quote "review" :comment "say more"}]}]}}
        render-model (model/build-render-model state)
        plain (render/render render-model)
        docked (render/render
                (assoc render-model
                       :render-annotations
                       (fn [notes] [:button {:data-annotation-dock (count notes)}
                                    "annotations"])))]
    (testing "the pure leaf keeps its own disclosure and no callbacks"
      (is (some #{"Sent annotations · 1"} (nodes plain)))
      (is (not-any? fn? (nodes plain))))
    (testing "a host's dock component replaces that disclosure"
      (is (= [1] (attr-values docked :data-annotation-dock)))
      (is (not-any? #{"Sent annotations · 1"} (nodes docked))))))

(deftest semantic-markdown-links-only-enable-actions-the-host-can-handle
  (let [content-hiccup
        [:div
         [:p
          [:a {:href "https://example.com"} "web"]
          [:a {:href "/settings/agent"} "settings"]
          [:a {:href "result.zip"} "result"]
          [:a {:href "file:///Users/demo/report.md"} "machine file"]
          [:a {:href "http://localhost:3000/preview"} "local"]
          [:a {:href "#result"} "anchor"]
          [:a {:href "mailto:someone@example.com"} "mail"]
          [:a {:href "vscode://file/tmp/x.clj"} "editor"]
          [:a {:href "//example.com/x"} "protocol relative"]]]
        state {:active-thread-id "t-1"
               :conversation-items-by-thread-id
               {"t-1" [{:type :assistant
                         :step-id "a-1"
                         :content "links"
                         :content-hiccup content-hiccup}]}}
        render-model (model/build-render-model state)
        disabled (render/render render-model)
        enabled (render/render
                 (assoc render-model
                        :resolve-link-action
                        (fn [{:keys [kind]}]
                          (when (contains? #{:external :app-route :workspace-file
                                             :local-service}
                                           kind)
                            identity))))
        web (link-node-with-text disabled "web")
        web-with-action (link-node-with-text enabled "web")
        route (link-node-with-text disabled "settings")
        route-with-action (link-node-with-text enabled "settings")
        file (link-node-with-text disabled "result")
        file-with-action (link-node-with-text enabled "result")
        machine-file (link-node-with-text disabled "machine file")
        machine-file-with-action (link-node-with-text enabled "machine file")
        local (link-node-with-text disabled "local")
        local-with-action (link-node-with-text enabled "local")]
    (testing "an external destination stays a browser link"
      (is (= :a (first web)))
      (is (= "https://example.com" (get-in web [1 :href])))
      (is (= "_blank" (get-in web [1 :target])))
      (is (= "noopener noreferrer" (get-in web [1 :rel])))
      (is (nil? (get-in web [1 :on-click])))
      (is (fn? (get-in web-with-action [1 :on-click]))
          "a native host intercepts the click instead of opening a page"))
    (testing "an application route needs a host that owns the path"
      (is (= :span (first route)))
      (is (= "true" (get-in route [1 :aria-disabled])))
      (is (nil? (get-in route [1 :href])))
      (is (= :a (first route-with-action)))
      (is (= "/settings/agent" (get-in route-with-action [1 :href])))
      (is (fn? (get-in route-with-action [1 :on-click]))))
    (testing "a workspace file is a machine-local action, never a relative href"
      (is (= :span (first file)))
      (is (= "true" (get-in file [1 :aria-disabled])))
      (is (nil? (get-in file [1 :href])))
      (is (= :button (first file-with-action)))
      (is (= "button" (get-in file-with-action [1 :type])))
      (is (fn? (get-in file-with-action [1 :on-click]))))
    (testing "a `file:` destination is the same machine-local action"
      (is (= :span (first machine-file)))
      (is (nil? (get-in machine-file [1 :href])))
      (is (= :button (first machine-file-with-action)))
      (is (fn? (get-in machine-file-with-action [1 :on-click]))))
    (testing "a loopback service is a machine-local action, never a browser link"
      (is (= :span (first local)))
      (is (nil? (get-in local [1 :href])))
      (is (= :button (first local-with-action)))
      (is (fn? (get-in local-with-action [1 :on-click]))))
    (testing "document anchors and mail addresses stay browser links"
      (doseq [[text href] [["anchor" "#result"]
                           ["mail" "mailto:someone@example.com"]]]
        (let [node (link-node-with-text disabled text)]
          (is (= :a (first node)))
          (is (= href (get-in node [1 :href]))))))
    (testing "an unclassified destination renders inert text"
      (doseq [text ["editor" "protocol relative"]]
        (let [node (link-node-with-text disabled text)]
          (is (= :span (first node)) text)
          (is (= "true" (get-in node [1 :aria-disabled])) text)
          (is (nil? (get-in node [1 :href])) text))))))

(deftest pending-syntax-enhancement-keeps-the-plain-diff-visible
  (let [node (render/render (diff-render-model {:status :pending}))]
    (is (some #{"pending"} (attr-values node :data-syntax-status)))
    (is (some #{"before"} (nodes node)))
    (is (some #{"after"} (nodes node)))
    (is (some #{"Enhancing with Difftastic…"} (nodes node)))
    (is (not-any? #(and (map? %) (= "difftastic" (:data-diff-render %)))
                  (nodes node)))))

(deftest completed-review-enhancement-folds-unchanged-lines
  (let [review-diff {:version 2
                     :renderer "difftastic"
                     :rows [{:kind "gap" :id "gap-1-10"
                             :left-start 1 :right-start 1
                             :left-count 10 :right-count 10}
                            {:kind "line" :changed? true
                             :left [{:text "before" :role "remove"}]
                             :right [{:text "after" :role "add"}]}]}
        node (render/render (diff-render-model {:status :ready
                                                :review-diff review-diff}))]
    (is (some #{"difftastic"} (attr-values node :data-diff-render)))
    (is (= #{"remove" "add"} (set (attr-values node :data-diff-role))))
    (is (some #{"gap"} (attr-values node :data-diff-row)))
    (is (some #{model/expand-diff-gap-action} (attr-values node :data-action)))
    (is (some #{model/toggle-all-diff-context-action} (attr-values node :data-action)))
    (is (not-any? #{"Enhancing with Difftastic…"} (nodes node)))))

(deftest tool-media-renders-as-an-openable-image
  (let [state {:active-thread-id "t-1"
               :conversation-items-by-thread-id
               {"t-1" [{:type :tool
                        :tool "view_media"
                        :step-id "tool-media-call-1"
                        :arg {:path "diagram.png"}
                        :result "Loaded image diagram.png"
                        :images [{:asset-id "tool-media-1" :alt "diagram.png"}]}]}}
        node (render/render (model/build-render-model state))]
    (is (some #{"/api/assets/tool-media-1/raw"} (attr-values node :href)))
    (is (some #{"/api/assets/tool-media-1/raw"} (attr-values node :src)))))

(defn- tool-render-node
  [item & {:keys [state-overrides]}]
  (let [state (merge {:active-thread-id "t-1"
                      :conversation-items-by-thread-id {"t-1" [item]}}
                     state-overrides)]
    (render/render (model/build-render-model state))))

(deftest every-tool-like-item-type-renders-the-compact-row
  (doseq [item [{:type :tool
                 :tool "read"
                 :step-id "tool-1"
                 :arg {:filePath "src/a.clj"}
                 :status :completed}
                {:type :codex-dynamic-tool
                 :tool "read"
                 :codex-item-id "dyn-1"
                 :arguments {:filePath "src/a.clj"}
                 :status :completed
                 :success true}
                {:type :codex-command
                 :codex-item-id "cmd-1"
                 :command "pwd"
                 :output "/workspace"
                 :status :completed
                 :exit-code 0}
                {:type :codex-code-mode
                 :codex-item-id "cm-1"
                 :source "text(1)"
                 :output "1"
                 :status :completed}
                {:type :codex-file-change
                 :codex-item-id "fc-1"
                 :file-path "src/a.clj"
                 :patch "@@ -1 +1 @@"
                 :status :completed}]]
    (let [node (tool-render-node item)]
      (is (some #(and (map? %)
                      (str/includes? (str (:class %)) "tool-compact"))
                (nodes node))
          (str "compact row for " (:type item)))
      (is (tool-row-disclosure? node)
          (str "row is a disclosure for " (:type item))))))

(deftest round-actions-render-as-copy-labelled-icon-buttons
  ;; Session rounds declare action kinds; the surface renders the icon and takes
  ;; the label from the host copy, so the button carries no visible text.
  (let [action (fn [kind id] {:id id :kind kind
                              :event [:command/execute {:intent {:op id}}]})
        node (render/render
              {:active-thread-id "t-1"
               :copy {:regenerate "重新生成" :fork "从这里分支"}
               :items [{:type :assistant
                        :id "round-1"
                        :content "done"
                        :actions [(action :regenerate "session/regenerate")
                                  (action :branch "session/branch")]}]})
        buttons (filter #(and (vector? %) (= :button (first %)))
                        (nodes node))
        round-buttons (filter #(str/starts-with? (str (get-in % [1 :data-action])) "session/")
                              buttons)]
    (is (= ["重新生成" "从这里分支"] (mapv #(get-in % [1 :title]) round-buttons)))
    (is (= ["重新生成" "从这里分支"] (mapv #(get-in % [1 :aria-label]) round-buttons)))
    (is (every? #(str/includes? (str (get-in % [1 :class])) "graphite-chat__action-button")
                round-buttons))
    (is (every? #(= :svg (first (nth % 2))) round-buttons)
        "each round action renders an icon, not a text label")
    (is (not-any? #(contains? #{:重新生成 "重新生成" "从这里分支"} %)
                  (mapcat #(drop 2 %) round-buttons))
        "the action label never becomes button content")))

(deftest tool-items-regenerate-from-their-stable-identity
  (doseq [[item expected-id]
          [[{:type :tool
             :tool "read"
             :step-id "tool-1"
             :status :completed}
            "tool-1"]
           [{:type :codex-command
             :codex-item-id "command-1"
             :command "pwd"
             :status :completed}
            "command-1"]]]
    (let [node (tool-render-node item)
          actions (filter #(= model/regenerate-action (:data-action %))
                          (filter map? (nodes node)))]
      (is (= [expected-id] (mapv :data-step-id actions))))))

(deftest errored-tool-shows-error-inline-with-details-open
  (let [item {:type :tool
              :tool "bash"
              :step-id "tool-err-1"
              :arg {:command "false"}
              :status :failed
              :tool-result-error {:error :exit-error
                                  :message "Process exited 1"}}
        node (tool-render-node item)]
    (is (some #{" - error"} (nodes node)))
    (is (some #{"Process exited 1"} (nodes node)))))

(deftest failed-tools-stay-inside-groups-with-error-marker
  (let [state {:active-thread-id "t-1"
               :conversation-items-by-thread-id
               {"t-1" [{:type :tool :step-id "tool-ok-1" :tool "read" :status "completed"}
                        {:type :tool :step-id "tool-bad-1" :tool "bash" :status "failed"
                         :tool-result-error {:error :exit-error :message "exit 1"}}]}}
        node (render/render (model/build-render-model state))
        tool-groups (filter #(and (map? %) (= "tool-group" (:data-item-type %)))
                            (nodes node))]
    (is (= 1 (count tool-groups))
        "a failed tool folds into the same group instead of breaking it")
    (is (= "true" (:data-has-errors (first tool-groups))))
    (is (some #{"1 failed"} (nodes node)))
    (is (some #(= "true" (:data-error %)) (filter map? (nodes node)))
        "the failed row carries the error border attribute inside the group")))

(deftest completed-tool-keeps-details-collapsed-by-default
  (let [item {:type :tool
              :tool "bash"
              :step-id "tool-ok-1"
              :arg {:command "make coffee"}
              :status :completed
              :result "done"}
        node (tool-render-node item)
        panel (tool-row-panel node)]
    (is (some #{"Tool bash make coffee"} (nodes node)))
    (is (true? (:hidden (second panel)))
        "the row's panel is folded, so nothing inside it can be read or focused")
    (is (empty? (drop 2 panel))
        "a folded row does not build its detail body at all")))

(deftest opened-tool-panel-lists-its-body-nodes-flat
  ;; A detail body is several nodes (the args, the diff, the result). They belong
  ;; to the panel one after another; handing the whole sequence to the panel as a
  ;; single child would read to the renderer as an element whose head is itself a
  ;; vector, which fails the moment a person opens the row.
  (let [node (tool-render-node diff-item
                               :state-overrides
                               {:collapsed-tool-sections #{diff-item-details-key}})
        panel (tool-row-panel node)
        children (vec (drop 2 panel))]
    (is (< 1 (count children))
        "the fixture's body is more than one node, or this proves nothing")
    (is (every? #(and (vector? %) (keyword? (first %))) children)
        "every panel child is hiccup, not a sequence of hiccup")))

(deftest learner-answer-renders-detail-directly
  (let [item {:type :tool
              :tool "learner_answer"
              :tool-kind "learner-answer"
              :step-id "answer-1"
              :status :completed
              :display-detail "Question: Why use an index?\nAnswer: Faster lookup\nConfidence: 4\nThinking: It avoids scanning every row."
              :content-hiccup [:div
                               [:p [:strong "Question"] " Why use an index?"]
                               [:ul {:data-task-list "true"}
                                [:li {:data-task-list-item "true"
                                      :data-task-state "selected-incorrect"}
                                 "Smaller writes"]
                                [:li {:data-task-list-item "true"
                                      :data-task-state "correct"}
                                 "Faster lookup"]]
                               [:p [:strong "Why"] " It avoids scanning every row."]]
              :arg {:raw "must not render"}
              :result "must not render"}
        node (render/render
              {:active-thread-id "t-1"
               :items [item]})]
    (is (some #{"Question"} (nodes node)))
    (is (some #{"Smaller writes"} (nodes node))
        "unselected choices remain visible in the completed answer")
    (is (some #(= "selected-incorrect" (:data-task-state %))
              (filter map? (nodes node))))
    (is (some #(= "correct" (:data-task-state %))
              (filter map? (nodes node))))
    (is (not-any? #{"Answer" "Correct answer"} (nodes node)))
    (is (some #{"Why"} (nodes node)))
    (is (not-any? #{(:display-detail item)} (nodes node)))
    (is (not (tool-row-disclosure? node)))
    (is (not-any? #{model/regenerate-action}
                  (attr-values node :data-action)))))

(deftest embedded-tool-is-one-inspectable-row-with-latest-activity
  (let [opened (atom nil)
        item {:type :tool
              :tool "codebase_search"
              :tool-use-id "search-1"
              :sub-thread-id "embedded-1"
              :latest-activity {:type :tool :tool "grep"}}
        state {:active-thread-id "t-1"
               :conversation-items-by-thread-id {"t-1" [item]}}
        node (render/render
              (assoc (model/build-render-model state)
                     :on-inspect-subthread #(reset! opened %)))
        trigger (first (filter #(= "inspect-subthread" (:data-action %))
                               (filter map? (nodes node))))]
    (is (= "Tool grep" (render/embedded-activity-preview item)))
    (is (not (tool-row-disclosure? node)))
    ((:on-click trigger) nil)
    (is (= {:thread-id "embedded-1"
            :tool "codebase_search"
            :owner-tool-use-id "search-1"}
           @opened))))

(deftest embedded-preview-accepts-backend-rendered-text-without-truncating-it
  (let [preview "Reading a deliberately long path that CSS should ellipsize"]
    (is (= preview
           (render/embedded-activity-preview
            {:latest-activity-preview preview})))))

(deftest subthread-intent-keeps-one-row-before-and-after-child-linkage
  (doseq [[status expected-preview] [["pending" "Waiting to start"]
                                      ["running" "Starting…"]
                                      ["failed" "Failed"]]]
    (let [item {:type :tool :step-id "search" :tool-use-id "search"
                :tool "any_child_agent" :tool-kind "subthread" :status status}
          node (tool-render-node item)
          trigger (first (filter #(= "inspect-subthread" (:data-action %))
                                 (filter map? (nodes node))))]
      (is (true? (:disabled trigger)))
      (is (nil? (:on-click trigger)))
      (is (= status (:data-status trigger)))
      (is (some #{expected-preview} (nodes node)))
      (is (not (tool-row-disclosure? node)))))
  (let [opened (atom nil)
        item {:type :tool :step-id "search" :tool-use-id "search" :tool "any_child_agent"
              :tool-kind :subthread :status "completed" :sub-thread-id "child"
              :latest-activity-preview "Full final report"}
        node (render/render (assoc (model/build-render-model
                                   {:active-thread-id "parent" :items [item]})
                                  :on-inspect-subthread #(reset! opened %)))
        trigger (first (filter #(= "inspect-subthread" (:data-action %))
                               (filter map? (nodes node))))]
    (is (false? (:disabled trigger)))
    (is (some #{" - completed"} (nodes node)))
    (is (not (tool-row-disclosure? node)))
    ((:on-click trigger) nil)
    (is (= {:thread-id "child" :tool "any_child_agent" :owner-tool-use-id "search"} @opened))))

(deftest ordinary-pending-tool-is-not-labelled-running
  (let [node (tool-render-node {:type :tool :tool "read" :step-id "read-1" :status "pending"})]
    (is (some #{" - pending"} (nodes node)))
    (is (not-any? #{" - running..."} (nodes node)))))

(deftest projected-markdown-table-preserves-alignment-and-code
  (let [hiccup [:div [:table [:thead [:tr [:th {:style {:text-align "center"}} "状态"]]]
                     [:tbody [:tr [:td {:style {:text-align "center"}} [:code "pending"]]]]]]
        node (render/render
              {:active-thread-id "parent"
               :items [{:type :assistant :step-id "a-table"
                        :content "| 状态 |\n|:---:|\n| `pending` |"
                        :content-hiccup hiccup}]})
        tagged #(filter (fn [n] (and (vector? n) (= % (first n)))) (nodes node))]
    (is (= 1 (count (tagged :table))))
    (is (= 1 (count (tagged :th))))
    (is (= 1 (count (tagged :td))))
    (is (= {:text-align "center"} (:style (second (first (tagged :td))))))
    (is (some #{"pending"} (nodes node)))))

(deftest kernel-records-remain-cell-owned-best-effort-disclosures
  (let [item {:type :tool :tool "clojure_eval" :step-id "cell-1"
              :arg {:code "(def x 1)"} :status "failed"
              :kernel-records
              [{:event-id "diff-1" :ordinal 0
                :attachment {:kind "diff" :resolved-path "core.clj" :old "old" :new "new"
                             :truncated true}}
               {:event-id "process-1" :ordinal 1
                :attachment {:kind "process" :process-id "p1" :operation "start" :status "running"}}
               {:event-id "image-1" :ordinal 2
                :media {:id "image-1" :name "chart.png"}}]}
        node (render/render {:active-thread-id "thread-1" :items [item]})]
    (is (= #{"diff-1" "process-1" "image-1"}
           (set (attr-values node :data-kernel-record-id))))
    (is (= #{"diff" "process" "image"}
           (set (attr-values node :data-kernel-record-kind))))
    (is (= ["best-effort"] (vec (attr-values node :data-recording))))
    (is (= [true] (vec (attr-values node :data-diff-truncated))))
    (is (some #{"/api/assets/image-1/raw"} (attr-values node :src)))
    (is (= [{:label "Code" :kind :code :text "(def x 1)" :lang "clojure"}]
           (tool-model/tool-arg-blocks "clojure_eval" (:arg item))))))

(deftest kernel-process-completion-is-host-notification-not-user-intent
  (let [content "process_id: p1; exit_code: 0"
        node (render/render {:active-thread-id "thread-1" :truncate-supported? true
                             :items [{:type :user :source "kernel_process"
                                      :step-id "completion-1" :content content}]})]
    (is (= ["kernel_process"] (vec (attr-values node :data-message-source))))
    (is (= ["runtime"] (vec (attr-values node :data-item-type))))
    (is (empty? (attr-values node :data-action)))
    (is (some #{content} (nodes node)))))

(deftest collaboration-source-does-not-render-as-human-input
  (let [content "A collaborator result, not a new user authorization."
        node (render/render {:active-thread-id "thread-1" :truncate-supported? true
                             :items [{:type :user :source "agent_rlm"
                                      :step-id "agent-message-1" :content content
                                      :sender-agent-id "agent-review" :message-id "message-1"}]})]
    (is (= ["agent_rlm"] (vec (attr-values node :data-message-source))))
    (is (= ["agent-review"] (vec (attr-values node :data-sender-agent-id))))
    (is (= ["message-1"] (vec (attr-values node :data-message-id))))
    (is (= ["runtime"] (vec (attr-values node :data-item-type))))
    (is (empty? (attr-values node :data-action)))
    (is (some #{content} (nodes node)))))

(def ^:private sending-turn
  "One Turn of the Thread that mailed another: a tool call, and the committed
   result that says which call it was."
  {:status :completed
   :rounds {1 {:status :completed
               :result {:ok? true
                        :text "Sent."
                        :tool-calls [{:id "call-9" :name "send_message"
                                      :args {"to" "parent" "text" "read the parser"}}]}
               :tools {"call-9" {:status :completed}}}}})

(deftest a-row-a-thread-reference-names-is-painted-under-the-id-it-names
  (let [items (session/turn-items "child" 2 sending-turn nil)
        ;; The id a reader lands on is composed from the sender's origin, so the
        ;; two sides of the jump only meet if the transcript paints that id.
        anchor (row/from-source
                {:kind :agent :thread-id "child"
                 :origin {:turn 2 :round 1 :tool-call-id "call-9"}})
        node (render/render {:active-thread-id "child"
                             :items items})
        tool-row (some #(when (and (map? %) (= "tool" (:data-item-type %))) %)
                       (nodes node))]
    (is (= "child/2/1/assistant/tool/call-9" anchor))
    (is (= anchor (:data-row-id tool-row))
        "the id a sender's origin composes is the row address the row is painted under")
    (is (= "call-9" (:data-item-id tool-row))
        "and the item keeps answering to its own identity, which the trajectory jump reads")
    (testing "a send is an event in this conversation, so it needs no group opened"
      (is (not-any? #{"tool-group"} (attr-values node :data-item-type))
          "the render carries no tool group at all, only the row")
      (is (some? tool-row)))))

(deftest an-event-row-speaks-in-the-conversations-voice
  (let [render-row (fn [item & [opts]]
                     (render/render (merge {:active-thread-id "thread-1" :items [item]}
                                           opts)))
        task "read the parser and report"
        spawn {:type :tool :step-id "spawn" :tool "spawn_thread"
               :arg {:name "parser_scan" :task task}
               :thread "parser_scan" :title "parser_scan" :status "completed"
               :result "{\"thread\":\"parser_scan\"}"}
        log-item {:type :tool :step-id "read" :tool "read"
                  :arg {:filePath "src/a.clj"} :status "completed"}
        event (render-row spawn)
        log-row (render-row log-item)]
    (is (= ["spawned"] (vec (attr-values event :data-tool-event))))
    (is (nil? (first (attr-values log-row :data-tool-event))))
    (testing "the row says what happened, not which tool ran"
      (is (some #{"Spawned"} (nodes event)))
      (is (not-any? #(and (string? %) (str/includes? % "Tool spawn_thread"))
                    (nodes event))))
    (testing "the row names the reference; the payload reads in Details"
      (is (not-any? #(and (string? %) (str/includes? % task)) (nodes event))
          "the task is not on the row")
      (is (not-any? #(and (string? %) (str/includes? % "{")) (nodes event))
          "and neither is the committed receipt")
      (is (some #(and (string? %) (str/includes? % task))
                (nodes (render-row spawn
                                   {:collapsed-tool-sections #{"spawn::details"}})))
          "one press on Details shows what the Thread was told to do"))
    (testing "a log row keeps naming its tool"
      (is (some #{"Tool read src/a.clj"} (nodes log-row))))
    (testing "the event voice takes the host's word for what happened"
      (is (some #{"已创建线程"}
                (nodes (render-row spawn {:copy {:tool-event-spawned "已创建线程"}})))))))

(deftest a-send-row-names-where-it-wrote-and-keeps-the-words-in-details
  (let [text "fix the fixture before the parser"
        item {:type :tool :step-id "send" :tool "send_message"
              :arg {:to "parser-scan" :text text}
              :to "parser-scan" :title "Parser Scan" :status "completed"
              :result "{\"to\":\"parser-scan\"}"}
        render-row (fn [opts]
                     (render/render (merge {:active-thread-id "thread-1" :items [item]} opts)))
        row (render-row {})]
    (is (= ["sent"] (vec (attr-values row :data-tool-event))))
    (is (some #{"Sent to"} (nodes row)))
    (is (not-any? #(and (string? %) (str/includes? % text)) (nodes row)))
    (is (some #(and (string? %) (str/includes? % text))
              (nodes (render-row {:collapsed-tool-sections #{"send::details"}})))
        "the message itself is one press away, set as prose rather than as args")))

(deftest a-prose-payload-is-not-set-in-a-code-block
  ;; A task or a message is reading text: it wraps and keeps its line breaks
  ;; instead of scrolling sideways inside a <pre>.
  (let [item {:type :tool :step-id "send" :tool "send_message"
              :arg {:to "parser-scan" :text "line one\nline two"}
              :to "parser-scan" :status "completed"}
        node (render/render {:active-thread-id "thread-1" :items [item]
                             :collapsed-tool-sections #{"send::details"}})
        prose (some #(when (and (vector? %)
                                (str/includes? (str (:class (second %))) "tool-arg-text"))
                       %)
                    (nodes node))]
    (is (some? prose) "the message renders as a prose block")
    (is (= "line one\nline two" (last prose)))))

(deftest an-item-carries-one-identity-and-one-row-address
  (let [item {:type :tool
              :tool "bash"
              :status :completed
              :arg {:filePath "a.clj"}
              ;; Every id a row can carry, deliberately disagreeing: the order
              ;; belongs to one place, so the paint cannot pick another.
              :step-id "step-7"
              :tool-use-id "call-7"
              :codex-item-id "codex-7"
              :id "thread/0/0/assistant/tool/call-7"}
        node (render/render {:active-thread-id "thread"
                             :items [item]
                             :tool-groups-expanded? true})
        row (some #(when (and (map? %) (= "tool" (:data-item-type %))) %)
                  (nodes node))]
    (testing "the brick owns the identity order, so a host never re-derives it"
      (is (= "step-7" (chat-surface/conversation-item-id item))))
    (testing "that identity is what a host points at to mean this item"
      (is (= "step-7" (:data-item-id row))))
    (testing "where the row stands is a second fact with its own attribute"
      (is (= "thread/0/0/assistant/tool/call-7" (:data-row-id row))))))
