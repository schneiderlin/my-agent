(ns com.zihao.agent-rf2-chat-surface.ui.composer.model-test
  (:require
   [clojure.test :refer [deftest is testing]]
   [com.zihao.agent-rf2-chat-surface.preferences :as preferences]
   [com.zihao.agent-rf2-chat-surface.session.model :as session]
   [com.zihao.agent-rf2-chat-surface.ui.composer.model :as model]
   [com.zihao.agent-rf2-chat-surface.ui.composer.paths :as paths]))

(defn- composer-state
  [execution-available?]
  (-> {:active-thread-id "t-1"
       :threads [{:id "t-1" :title "Legacy thread"}]
       :thread-details-by-id {"t-1" {:id "t-1"
                                     :execution-available? execution-available?}}}
      (paths/assoc-root "t-1" {:draft ["continue"]})))

(defn- session-state
  "The same composer under one live Session whose config froze `skills`."
  [skills]
  (-> (composer-state nil)
      (assoc-in [:rf2/host :kind] :missionary)
      (assoc-in [:rf2/host :capabilities] #{:submit :completions})
      (assoc-in [:resources (session/session-key "t-1")]
                {:status :success
                 :data {:metadata {:config {:creation-context
                                            {:skills skills}}}}})))

(deftest model-info-follows-the-thread-binding-not-the-model-name
  (let [account {:id "a" :name "Atlas" :provider-source "chatgpt-plan"
                 :provider-id "chatgpt-plan:1" :provider-label "Private"}
        work (assoc account :id "b" :provider-id "chatgpt-plan:2" :provider-label "Work")
        state (-> (session-state [])
                  (assoc :models [account work])
                  (assoc-in [:resources session/index-key :data :sessions "t-1"]
                            {:model-id "b" :model-label "Atlas"})
                  (assoc-in [:resources (session/session-key "t-1") :data :metadata :config]
                            (assoc account :model-id "a")))
        info #(-> % model/build-render-model :model-info)]
    (is (= {:label "Atlas" :provider "Work" :connection :connected :chatgpt-plan? true}
           (info state)))
    (let [failed (assoc-in state [:resources (session/session-key "t-1") :data :plan-error]
                           {:model-id "b" :chatgpt-code "usage_limit_reached"})]
      (is (= :quota (:problem (info failed))))
      (is (nil? (:problem (info (assoc-in failed [:resources session/index-key :data :sessions "t-1" :model-id] "a"))))))
    (is (= {:label "Atlas" :provider nil :connection :unavailable :chatgpt-plan? false}
           (info (assoc state :models [account]))))
    (is (= :unknown (:connection (info (dissoc state :models)))))
    (is (= :unknown (:connection (info (assoc state :models-error "offline")))))
    (is (= {:label "Atlas" :provider "OpenRouter" :connection :connected :chatgpt-plan? false}
           (info (assoc state :models [{:id "b" :provider-label "OpenRouter" :credential-present? true}]))))
    (is (= (select-keys (model/build-render-model state) [:value-key :draft-seed])
           (select-keys (model/build-render-model (assoc state :models [])) [:value-key :draft-seed])))))

(deftest submit-accepts-attachments-or-saved-notes-without-text
  (let [state (session-state [])
        image {:upload-id "image"}
        note {:id "note"}]
    (is (nil? (model/submit-command-intent state {:text " "})))
    (is (some? (model/submit-command-intent (paths/assoc-root state "t-1" {:attachments [image]}))))
    (is (some? (model/submit-command-intent state {:annotation-drafts [note]})))
    (is (nil? (model/submit-command-intent state {:text "reply" :annotation-drafts [note]
                                                  :annotation-busy? true})))
    (is (nil? (model/submit-command-intent (model/upload-requested state) {:text "reply"})))))

(def ^:private skill-rows
  [{:name "quality"
    :description "Enforce high-quality code"
    :path ".agents/skills/quality/SKILL.md"
    :scope "repo"
    :source "workspace"}
   {:name "release"
    :description "Cut a release"
    :path ".agents/skills/release/SKILL.md"
    :scope "server"
    :source "server-skills"}])

;; ---------------------------------------------------------------------------
;; What a draft is worth

(deftest a-draft-value-is-text-and-tokens
  (testing "plain text keeps its own whitespace"
    (is (= ["  hello  "] (model/draft-value "  hello  "))))
  (testing "unreadable segments are dropped, adjacent text is a segment each"
    (is (= ["a" {:type "file" :value "b" :label "@b"} "c"]
           (model/draft-value ["a" {} {:type "file" :value "b"} "c"]))))
  (testing "a token keeps the fields the element put on it"
    (let [[token] (model/draft-value [{:type "skill" :value "quality"
                                       :label "$quality" :id "t3"
                                       :status "pending"}])]
      (is (= "t3" (:id token)))
      (is (= "pending" (:status token))))))

(deftest a-value-holds-content-only-when-there-is-something-to-send
  (is (true? (model/has-content? ["hi"])))
  (is (true? (model/has-content? [{:type "skill" :value "quality" :label "$quality"}])))
  (is (true? (model/has-content? ["look " {:type "skill" :value "quality" :label "$quality"}])))
  (testing "blank text is not content"
    (is (false? (model/has-content? [])))
    (is (false? (model/has-content? nil)))
    (is (false? (model/has-content? ["   "])))
    (is (false? (model/has-content? [""])))))

(deftest the-box-counts-as-having-content-from-its-own-reports
  (let [render-model {:value-key ["t-1" 2] :draft-seed []}]
    (testing "a report for this seed identity is the answer"
      (is (true? (model/box-content [["t-1" 2] true] render-model)))
      (is (false? (model/box-content [["t-1" 2] false] render-model))))
    (testing "a report for another seed says nothing about this one"
      (is (true? (model/box-content [["t-1" 1] false]
                                    (assoc render-model :draft-seed ["kept"]))))
      (is (false? (model/box-content [["t-1" 1] true]
                                     (assoc render-model :draft-seed [])))))
    (testing "no report yet answers from the seed the element was mounted with"
      (is (false? (model/box-content nil render-model)))
      (is (true? (model/box-content nil (assoc render-model :draft-seed ["typed"])))))))

(deftest a-token-writes-back-as-its-trigger-and-value
  (is (= "@src/routes.ts" (model/token-text {:type "file" :value "src/routes.ts"})))
  (is (= "$quality" (model/token-text {:type "skill" :value "quality"})))
  (is (= "/review" (model/token-text {:type "command" :value "review"})))
  (is (= "thing" (model/token-text {:type "custom" :value "thing"})))
  (testing "a whole draft reads the same way the element's codec writes it"
    (is (= "explain @src/routes.ts then $quality"
           (model/draft-text ["explain "
                              {:type "file" :value "src/routes.ts" :label "routes.ts"}
                              " then "
                              {:type "skill" :value "quality" :label "$quality"}])))))

;; ---------------------------------------------------------------------------
;; The checkpoint

(deftest a-checkpoint-stores-the-value-for-its-thread
  (let [state (model/checkpoint-draft (composer-state nil) "t-1" ["typed so far"])]
    (is (= ["typed so far"]
           (get-in state (paths/thread-field-path "t-1" :draft)))))
  (testing "the same value twice writes nothing"
    (let [once (model/checkpoint-draft (composer-state nil) "t-1" ["same"])]
      (is (= once (model/checkpoint-draft once "t-1" ["same"])))))
  (testing "a checkpoint without a Thread is a no-op"
    (let [state (composer-state nil)]
      (is (= state (model/checkpoint-draft state nil ["nowhere"])))))
  (testing "a boundary snapshot does not move the seed identity"
    (let [state (model/checkpoint-draft (composer-state nil) "t-1" ["x"])]
      (is (= 0 (:draft-revision (first (vals (get-in state paths/threads-path)))))))))

(deftest a-prefill-is-a-checkpoint-plus-a-new-seed-identity
  (testing "a host putting a value in the box advances the revision, so a mounted input takes it"
    (let [state (model/set-draft (composer-state nil) ["prefilled"])
          local (first (vals (get-in state paths/threads-path)))]
      (is (= ["prefilled"] (:draft local)))
      (is (= 1 (:draft-revision local)))
      (is (= ["t-1" 1] (:value-key (model/build-render-model state)))))))

;; ---------------------------------------------------------------------------
;; Submitting

(deftest submit-is-disabled-when-thread-runtime-is-unavailable
  (testing "read-only historical threads should not produce append commands"
    (let [state (composer-state false)
          render-model (model/build-render-model state)
          requested (model/submit-requested state {:text "continue"})]
      (is (nil? (model/submit-command-intent state {:text "continue"})))
      (is (= false (:execution-available? render-model)))
      (is (= false (:can-send? render-model)))
      (is (= :runtime-unavailable (:error (model/build-render-model requested)))))))

(deftest submit-is-available-by-default-for-existing-thread-projections
  (testing "missing execution flag remains backward-compatible"
    (let [state (composer-state nil)
          intent (model/submit-command-intent state {:text "continue"})
          render-model (model/build-render-model state)]
      (is (= true (:execution-available? render-model)))
      (is (= true (:can-send? render-model)))
      (is (= {:source :composer
              :action model/submit-action
              :op "session/submit"
              :thread-id "t-1"
              :request {:url "/api/sessions/t-1/messages"
                        :method :post
                        :body {:text "continue" :image-ids []}}}
             intent)))))

(deftest running-thread-submit-is-a-steer-only-when-the-host-advertises-it
  (let [running-state (assoc-in (composer-state nil) [:ui :submitting?] true)
        ordinary-model (model/build-render-model running-state)
        steer-state (assoc-in running-state
                              [:rf2/host :capabilities]
                              #{:submit :steer})
        steer-model (model/build-render-model steer-state)]
    (is (nil? (model/submit-command-intent running-state {:text "continue"})))
    (is (false? (:can-send? ordinary-model)))
    (is (true? (:running? steer-model)))
    (is (true? (:steer-supported? steer-model)))
    (is (true? (:can-send? steer-model)))
    (is (= "session/submit" (:op (model/submit-command-intent steer-state {:text "continue"}))))))

(deftest a-submit-hands-the-text-over-and-empties-the-box
  (testing "the message is what the element said, not what the checkpoint holds"
    (let [state (composer-state nil)          ; checkpoint says "continue"
          requested (model/submit-requested state {:text "现在说完了"
                                                   :draft ["现在说完了"]})
          intent (get-in requested (paths/thread-field-path "t-1" :last-intent))]
      (is (= "现在说完了" (get-in intent [:request :body :text])))
      (is (= [] (get-in requested (paths/thread-field-path "t-1" :draft)))
          "the box empties in the same event that accepts the send")))
  (testing "emptying the box is a host write, so the mounted input takes it"
    (let [state (model/submit-requested (composer-state nil) {:text "hello"
                                                             :draft ["hello"]})]
      (is (= 1 (get-in state (paths/thread-field-path "t-1" :draft-revision))))
      (is (= ["t-1" 1] (:value-key (model/build-render-model state))))))
  (testing "the host's default draft is what the box falls back to"
    (let [state (model/submit-requested (assoc-in (composer-state nil)
                                                  [:rf2/host :composer-default-draft] "> ")
                                        {:text "hello" :draft ["hello"]})]
      (is (= ["> "] (get-in state (paths/thread-field-path "t-1" :draft))))))
  (testing "a send nobody accepted leaves the box alone"
    (let [state (composer-state nil)]
      (is (= state (model/submit-requested state {:text "   "}))))
    (let [state (-> (composer-state nil)
                    (paths/assoc-root "t-1" {:draft ["continue"]
                                             :uploading-images? true}))]
      (is (= ["continue"]
             (get-in (model/submit-requested state {:text "wait"})
                     (paths/thread-field-path "t-1" :draft)))
          "an upload in flight refuses the send, so nothing is cleared"))))

(deftest a-send-outcome-only-decides-whether-the-message-comes-back
  (let [state (composer-state nil)
        sent (model/submit-requested state {:text "hello" :draft ["hello"]})
        local (first (vals (get-in sent paths/threads-path)))]
    (testing "an accepted send keeps the copy and reports it as pending"
      (is (= ["hello"] (:sent-draft local)))
      (is (true? (:submit-pending? local))))
    (testing "a success forgets the copy and leaves the box empty"
      (let [settled (model/submit-succeeded sent)
            settled-local (first (vals (get-in settled paths/threads-path)))]
        (is (nil? (:sent-draft settled-local)))
        (is (false? (:submit-pending? settled-local)))
        (is (= [] (:draft settled-local)))))
    (testing "a failure puts the message back through the seed"
      (let [failed (model/submit-failed sent {:message "boom"})
            failed-local (first (vals (get-in failed paths/threads-path)))]
        (is (= ["hello"] (:draft failed-local)))
        (is (= 2 (:draft-revision failed-local)))
        (is (nil? (:sent-draft failed-local)))
        (is (= "boom" (:error failed-local)))))))

(deftest a-settled-send-removes-only-the-attachments-it-carried
  (let [state (-> (composer-state nil)
                  (paths/assoc-root "t-1" {:draft ["look"]
                                           :attachments [{:upload-id "u-1"}
                                                         {:upload-id "u-2"}]}))
        sent (model/submit-requested state {:text "look"})
        settled (model/submit-succeeded sent)]
    (is (= [] (get-in settled (paths/thread-field-path "t-1" :attachments))))))

(deftest submit-resolves-only-mentioned-host-context-references
  (let [state (-> (composer-state nil)
                  (assoc :rf2/host {:kind :embedded}))
        current-page {:kind "note"
                      :id "note-1"
                      :title "Current note"
                      :path "notes/current.md"
                      :revision "rev-1"
                      :content "Snapshot"}
        intent (model/submit-command-intent
                state
                {:text "@current_page compare this with @src/foo.clj"
                 :context-resources {"current_page" current-page
                                     "selection" {:kind "selection"}}})]
    (is (= [(assoc current-page :reference "current_page")]
           (get-in intent [:request :body :context-resources])))
    (is (= "@current_page compare this with @src/foo.clj"
           (get-in intent [:request :body :text])))))

(deftest deleting-current-page-reference-omits-host-context
  (let [state (-> (composer-state nil)
                  (assoc :rf2/host {:kind :embedded}))
        intent (model/submit-command-intent
                state
                {:text "no reference here"
                 :context-resources {"current_page" {:kind "note"
                                                     :content "Secret"}}})]
    (is (not (contains? (:request :body intent) :context_resources)))))

(deftest submit-requires-an-active-thread
  (testing "missing active thread does not produce a command"
    (let [state (-> (composer-state nil)
                    (assoc :active-thread-id nil))
          requested (model/submit-requested state {:text "hello"})]
      (is (nil? (model/submit-command-intent state {:text "hello"})))
      (is (= state requested)))))

;; ---------------------------------------------------------------------------
;; The send gesture (`preferences` owns the rule; this is the composer's read)

(deftest the-composer-binds-the-account-submit-shortcut
  (testing "the render model carries the shortcut the input binds"
    (let [state (composer-state nil)]
      (is (= preferences/enter-shortcut
             (:submit-shortcut (model/build-render-model state))))
      (is (= preferences/modifier-enter-shortcut
             (:submit-shortcut (model/build-render-model
                                (assoc state :account-preferences
                                       {:enter-to-send? false}))))))))

;; ---------------------------------------------------------------------------
;; Suggestions

(deftest skills-come-from-the-threads-own-frozen-catalog
  (let [state (session-state skill-rows)
        render-model (model/build-render-model state)]
    (testing "each frozen skill becomes one suggestion, labelled for insertion"
      (is (= [{:value "quality"
               :label "$quality"
               :keywords ["Enforce high-quality code" "repo" "workspace"]}
              {:value "release"
               :label "$release"
               :keywords ["Cut a release" "server" "server-skills"]}]
             (:skill-items render-model))))
    (testing "a declared source only exists when there is something to suggest"
      (is (= [model/skill-trigger] (:completion-triggers render-model))))
    (testing "a Thread without a catalog declares no trigger at all"
      (is (= [] (:completion-triggers (model/build-render-model (session-state []))))))
    (testing "the sources it declares answer with the Thread's own skills"
      (let [{:keys [sources]} (model/suggestion-props render-model)]
        (is (= ["quality"] (map :value ((:skill sources) "qual" nil))))
        (is (= ["quality" "release"]
               (map :value ((:skill sources) "" nil))))))
    (testing "a Thread without a catalog gets no source to fill a menu with"
      (is (nil? (:sources (model/suggestion-props
                           (model/build-render-model (session-state []))))))
      (is (nil? (:sources (model/suggestion-props
                           (model/build-render-model
                            (assoc-in (session-state skill-rows)
                                      [:rf2/host :capabilities]
                                      #{:submit})))))))
    (testing "the capability is the outer switch"
      (is (= [] (:completion-triggers
                 (model/build-render-model
                  (assoc-in (session-state skill-rows)
                            [:rf2/host :capabilities]
                            #{:submit}))))))))

(deftest thread-references-resolve-only-against-the-account-index
  (let [id "c59241cc-3f8e-44ac-97ba-f84a802c7983"
        rows {id {:id id :handle "amber-fox" :title "Release notes"}
              "old" {:id "old" :title "Legacy"}
              "other" {:id "other" :handle "blue-cat" :title "Release notes"}}
        state (-> (session-state [])
                  (assoc :threads [{:id "outside" :handle "outside"}])
                  (assoc-in [:resources session/index-key :data :sessions] rows))
        render (model/build-render-model state)
        {:keys [sources completion-triggers]} (model/suggestion-props render)
        search (:thread sources)
        token (:token (first (search id nil)))
        draft ["see " token]
        restored (-> state (model/submit-requested {:text (model/draft-text draft) :draft draft})
                     (model/submit-failed :offline) model/build-render-model :draft-seed)]
    (is (= ["@"] (mapv :char completion-triggers)))
    (is (= #{"amber-fox" "blue-cat"} (set (map :value (search "" nil)))))
    (is (= 2 (count (search "RELEASE notes" nil))))
    (is (= ["amber-fox"] (mapv :value (search "FOX" nil))))
    (is (= {:type "thread" :label "Release notes" :value "amber-fox"} token))
    (is (= draft restored))
    (is (= "see [Thread: amber-fox]" (model/draft-text restored)))
    (is (= token (model/pasted-reference (:thread-items render) "[Thread: amber-fox]")))
    (doseq [plain [id "@amber-fox" "[Thread: outside]" "see [Thread: amber-fox]"]]
      (is (nil? (model/pasted-reference (:thread-items render) plain))))
    (let [both (-> (session-state skill-rows)
                   (assoc-in [:resources session/index-key :data :sessions] rows)
                   model/build-render-model model/suggestion-props)]
      (is (= #{"@" "$"} (set (map :char (:completion-triggers both)))))
      (is (= ["quality"] (mapv :value ((get-in both [:sources :skill]) "qual" nil)))))))

(deftest a-suggestion-query-narrows-on-the-label-then-the-keywords
  (let [items (model/skill-items (session-state skill-rows))]
    (is (= ["quality" "release"] (map :value (model/filter-items items ""))))
    (is (= ["quality"] (map :value (model/filter-items items "QUAL"))))
    (is (= ["release"] (map :value (model/filter-items items "cut a"))))
    (is (= [] (model/filter-items items "nope")))))

;; ---------------------------------------------------------------------------
;; The render model

(deftest the-render-model-carries-a-seed-not-a-live-draft
  (let [model' (model/build-render-model (composer-state nil))]
    (is (= ["continue"] (:draft-seed model')))
    (is (= ["t-1" 0] (:value-key model')))
    (testing "the box's emptiness is the element's fact, so the model has no opinion"
      (is (not (contains? model' :has-input?))))))
