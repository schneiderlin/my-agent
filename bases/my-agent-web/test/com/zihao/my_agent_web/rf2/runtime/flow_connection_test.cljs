(ns com.zihao.my-agent-web.rf2.runtime.flow-connection-test
  "The product connection runtime, driven through a real frame.

   Every event here is a business/lifecycle event; the transport and storage
   effects are redirected with `:fx-overrides`, so an assertion reads committed
   app-db and the exact effect description production would have performed."
  (:require [cljs.test :refer [deftest is testing use-fixtures]]
            [com.zihao.agent-rf2-chat-surface.session.model :as session]
            [com.zihao.re-frame-runtime.flow.runtime :as runtime]
            [com.zihao.my-agent-web.rf2.route :as route]
            [com.zihao.my-agent-web.rf2.route-event :as route-event]
            [com.zihao.my-agent-web.rf2.runtime.flow-connection :as connection]
            [com.zihao.my-agent-web.rf2.ui.admin-threads.model :as admin-model]
            [com.zihao.my-agent-web.rf2.ui.desktop.workspace-model :as workspace]
            [com.zihao.my-agent-web.rf2.ui.details.model :as details]
            [com.zihao.my-agent-web.rf2.ui.details.sub :as details-sub]
            [com.zihao.my-agent-web.rf2.ui.items.model :as items]
            [com.zihao.my-agent-web.rf2.ui.mobile.event :as mobile]
            [com.zihao.my-agent-web.rf2.ui.spaces.event :as space-event]
            [com.zihao.my-agent-web.rf2.ui.spaces.live :as spaces]
            [com.zihao.my-agent-web.rf2.ui.spaces.source :as source]
            [com.zihao.my-agent-web.rf2.ui.workspace.model :as layout]
            [com.zihao.re-frame-workspace.interface :as panes]
            [re-frame.adapter.reagent :as reagent-adapter]
            [re-frame.core :as rf]
            [re-frame.test-support :as ts]))

(use-fixtures :each (ts/make-reset-runtime-fixture {:adapter reagent-adapter/adapter}))

(def ^:private url "ws://test/api/flow")
(def ^:private thread-id "t1")
(def ^:private thread-key (session/session-key thread-id))

(defn- capture-starts
  "Override the observation effect and record what the runtime asked for."
  [starts]
  {:fx-overrides {runtime/sync-fx-id (fn [_ctx args] (swap! starts conj args))}})

(deftest start-applies-the-identity-and-acquires-the-shell
  (rf/with-new-frame [frame (rf/make-frame {})]
    (let [starts (atom [])]
      (rf/dispatch-sync
       [connection/start-id {:user-id "u1"} thread-id ::turn-ended]
       (-> (capture-starts starts)
           (assoc :rf.cofx {connection/flow-url-cofx-id url})))
      (let [db (rf/app-db-value frame)]
        (testing "identity, host config, and the selected Thread commit"
          (is (= :authenticated (get-in db [:server-session :status])))
          (is (= "u1" (get-in db [:server-session :user-id])))
          (is (= thread-id (:active-thread-id db)))
          (is (= :missionary (get-in db [:rf2/host :kind])))
          (is (= url (get-in db [:rf2/host :flow-url])))
          (is (every? (get-in db [:rf2/host :capabilities])
                      [:submit :steer :cancel :rename-thread :attachments])
              "the chat surface advertises the composer capabilities it serves"))
        (testing "the shell and the selected Thread are observed at the host's endpoint"
          (is (= #{session/index-key session/runners-key session/turn-events-key thread-key}
                 (into #{} (map :key) @starts)))
          (is (= #{url} (into #{} (map :url) @starts)))
          (is (= #{connection/shell-owner}
                 (get-in db [:resources session/index-key :owners])))
          (is (= :events (get-in db [:resources session/turn-events-key :mode])))
          (is (= ::turn-ended (get-in db [:resources session/turn-events-key :on-value])))
          (is (= #{[connection/chat-owner thread-id]}
                 (get-in db [:resources thread-key :owners]))))))))

(deftest browser-space-links-share-the-visible-workspace-with-ordinary-chat
  (rf/with-new-frame [frame (rf/make-frame {})]
    (let [history (atom nil)
          opts (update (capture-starts (atom [])) :fx-overrides assoc
                       connection/persist-selection-fx-id (fn [_ _])
                       route-event/push-state-fx-id (fn [_ change] (reset! history change)))
          db #(rf/app-db-value frame)
          send! #(rf/dispatch-sync % opts)
          visit! #(send! [route-event/location-changed-id %])
          receive! (fn [key value]
                     (let [lease (get-in (db) [:resources key :lease])]
                       (send! [runtime/received-id key lease nil value])))
          posts [:rf.scope/global :spaces/posts {:space "s"}]
          workspace-state #(get-in (db) workspace/workspace-path)
          thread-key (session/chat-key thread-id)
          private-key (session/chat-key "p")
          directory {:kind :snapshot :user-id "u" :spaces [{:id "s" :members ["u"]}]
                     :bots [{:id "b"}] :threads [{:id "p" :kind "private" :bot "b"}]}]
      (visit! "/")
      (rf/dispatch-sync [connection/start-id {:user-id "u"} thread-id ::turn-ended {:spaces true :items true :chat-window 2}]
                        (assoc opts :rf.cofx {connection/flow-url-cofx-id url}))
      (is (every? (:resources (db)) [thread-key spaces/directory-key]))
      (receive! spaces/directory-key directory)
      (testing "desktop settings keep the rail live without keeping the hidden conversation open"
        (let [rail-leases #(mapv (fn [key] (get-in (db) [:resources key :lease]))
                                 [spaces/directory-key items/count-key])
              before (rail-leases)]
          (is (every? some? before))
          (doseq [path ["/settings" "/settings/appearance" "/providers" "/agent-config"]]
            (visit! path)
            (is (= before (rail-leases)))
            (is (nil? (get-in (db) [:resources thread-key]))))
          (send! [connection/select-id thread-id])
          (is (= route/chat-page-id (:page-id (route/route (db)))))
          (is (= before (rail-leases)))
          (is (get-in (db) [:resources thread-key]))))
      (is (nil? (get-in (db) [:resources posts])))
      (send! [route-event/navigate-id "/spaces?space=s"])
      (is (nil? (get-in (db) [:resources thread-key])))
      (is (get-in (db) [:resources posts]))
      (receive! posts {:kind :snapshot :posts [{:seq 1}]})
      (receive! posts {:kind :delta :posts [{:seq 3}]})
      (is (= [1 3] (mapv :seq (:posts (source/state (db) {:space "s"})))))
      (receive! posts {:kind :snapshot :posts [{:seq 4}]})
      (is (= [{:seq 4}] (:posts (source/state (db) {:space "s"}))))
      (let [entry (:leaving @history)]
        (visit! "/spaces?space=s&panel=members")
        (is (nil? (get-in (db) [:resources posts])))
        (is (= "members" (get-in (workspace/active-view (workspace-state)) [:space-query :panel])))
        (visit! "/spaces?space=s")
        (send! [route-event/location-changed-id "/" entry])
        (is (= thread-id (:thread-id (workspace/active-view (workspace-state)))))
        (visit! "/spaces?space=s"))
      (let [link {:thread "work" :space "s" :generation "first"}
            key [:rf.scope/global :spaces/work link]
            linked #(assoc-in directory [:spaces 0 :threads] [{:id "work" :owner "other" :generation %}])]
        (receive! spaces/directory-key (linked "first"))
        (visit! "/spaces?space=s&thread=work&generation=first")
        (is (get-in (db) [:resources key]))
        (is (nil? (get-in (db) [:resources (session/chat-key "work")])))
        (receive! spaces/directory-key (linked "second"))
        (is (nil? (get-in (db) [:resources key])))
        (is (nil? (:key (source/selection (db) link))))
        (visit! "/spaces?space=s"))
      (receive! spaces/directory-key (assoc directory :spaces []))
      (is (nil? (get-in (db) [:resources posts])))
      (visit! "/spaces?bot=b")
      (is (= {:type :conversation :thread-id "p"}
             (select-keys (workspace/active-view (workspace-state)) [:type :thread-id])))
      (is (get-in (db) [:resources private-key]))
      (is (nil? (get-in (db) [:resources (session/session-key "p")])))
      (visit! "/spaces?bot=b&panel=settings")
      (is (nil? (get-in (db) [:resources private-key])))
      (visit! "/spaces?bot=b")
      (send! [connection/select-id "another" {:edge :right}])
      (is (every? (:resources (db)) [private-key (session/chat-key "another")]))
      (receive! spaces/directory-key (update directory :spaces conj {:id "second" :members ["u"]}))
      ;; A new group opens in the right panel. The original group already
      ;; shares the left panel with the private Conversation.
      (visit! "/spaces?space=second")
      (let [other-posts [:rf.scope/global :spaces/posts {:space "second"}]]
        (is (every? (:resources (db)) [other-posts private-key]))
        (visit! "/spaces?space=s")
        (is (every? (:resources (db)) [posts other-posts]))
        (is (nil? (get-in (db) [:resources private-key])))
        (visit! "/spaces?bot=b")
        (is (every? (:resources (db)) [other-posts private-key]))
        (is (nil? (get-in (db) [:resources posts]))))
      (is (= 1 (count (filter #(= "p" (:thread-id %)) (vals (get-in (workspace-state) [:layout :views]))))))
      (send! [mobile/set-layout-mode-id :mobile])
      (is (= "p" (:active-thread-id (db))))
      (is (get-in (db) [:resources private-key]))
      (send! [mobile/back-to-threads-id])
      (is (nil? (source/route-query (db))))
      (is (nil? (get-in (db) [:resources private-key])))
      (visit! "/spaces?space=s")
      (is (get-in (db) [:resources posts]))
      (is (nil? (get-in (db) [:resources private-key])))
      (visit! "/settings")
      (is (not-any? (:resources (db)) [spaces/directory-key items/count-key posts private-key])))))

(deftest group-receipts-and-drafts-stay-with-the-originating-view
  (rf/with-new-frame [frame (rf/make-frame {})]
    (let [requests (atom [])
          opts (assoc-in (capture-starts (atom [])) [:fx-overrides ::space-event/command]
                         (fn [_ request] (swap! requests conj request)))
          send! #(rf/dispatch-sync % opts)
          db #(rf/app-db-value frame)
          dir spaces/directory-key
          state #(source/state (db) {:space %})]
      (rf/dispatch-sync [connection/start-id {:user-id "u"} nil ::turn-ended {:spaces true}]
                        (assoc opts :rf.cofx {connection/flow-url-cofx-id url}))
      (send! [runtime/received-id dir (get-in (db) [:resources dir :lease]) nil
              {:kind :snapshot :user-id "u" :spaces [{:id "a"} {:id "b"}]}])
      (doseq [id ["a" "b"]]
        (send! [space-event/action {:space id} [:draft [[:space id] 0] id]])
        (send! [space-event/action {:space id} [:send id]]))
      (is (= ["a" "b"] (mapv #(get-in % [1 :body :space]) @requests)))
      (send! [::space-event/accepted (first (second @requests)) {}])
      (is (= "a" (get-in (state "a") [:drafts [:space "a"]])))
      (is (some? (:pending (state "a"))))
      (is (empty? (:drafts (state "b")))))))

(deftest sync-holds-the-active-thread-and-lets-go-when-deselected
  (rf/with-new-frame [frame (rf/make-frame
                             {:initial-events
                              [[:rf/set-db {:active-thread-id thread-id
                                            :rf2/host {:kind :missionary
                                                       :flow-url url}}]]})]
    (let [starts (atom [])
          cancels (atom [])]
      (rf/dispatch-sync [connection/sync-id] (capture-starts starts))
      (testing "the active Thread is the one owned resource"
        (is (= #{[connection/chat-owner thread-id]}
               (get-in (rf/app-db-value frame) [:resources thread-key :owners])))
        (is (= [thread-key] (mapv :key @starts)))
        (is (= [url] (mapv :url @starts))))

      (rf/dispatch-sync
       [connection/select-id nil]
       {:fx-overrides {runtime/sync-fx-id (fn [_ctx args] (swap! cancels conj args))
                       connection/persist-selection-fx-id (fn [_ _] nil)}})
      (testing "deselecting releases ownership and cancels observation"
        (is (nil? (:active-thread-id (rf/app-db-value frame))))
        (is (nil? (get-in (rf/app-db-value frame) [:resources thread-key])))
        (is (= [{:key thread-key}] @cancels))))))

(def ^:private split-db
  (-> {:active-thread-id "b" :rf2/host {:kind :missionary :flow-url url}}
      (assoc-in workspace/workspace-path (-> workspace/initial
                                             (workspace/open-thread "a" nil)
                                             (workspace/open-thread "b" {:edge :right})))))

(deftest restored-slots-override-the-last-selection-at-startup
  (rf/with-new-frame [frame (rf/make-frame {})]
    (let [starts (atom [])
          preset (layout/layout-preset (get-in split-db workspace/workspace-path))]
      (rf/dispatch-sync [:rf/set-db (assoc-in {:rf2/native-host {:workspace-markdown-preview? true}}
                                              workspace/preset-path preset)])
      (rf/dispatch-sync [connection/start-id {:user-id "u1"} thread-id ::turn-ended]
                        (assoc (capture-starts starts) :rf.cofx {connection/flow-url-cofx-id url}))
      (let [db (rf/app-db-value frame)
            slots (panes/visible-panels (get-in db workspace/workspace-path))]
        (is (= 2 (count slots)))
        (is (nil? (:active-thread-id db)))
        (is (= #{session/index-key session/runners-key session/turn-events-key} (set (map :key @starts))))
        (let [selected (:state (workspace/command-result (get-in db workspace/workspace-path)
                                                         {:op :activate :node-id (:id (second slots))}))]
          (rf/dispatch-sync [:rf/set-db (assoc-in db workspace/workspace-path selected)])
          (rf/dispatch-sync [connection/select-id "c"]
                            (assoc-in (capture-starts starts) [:fx-overrides connection/persist-selection-fx-id]
                                      (constantly nil)))
          (let [opened (rf/app-db-value frame)
                views (get-in opened (into workspace/workspace-path [:layout :views]))]
            (is (= [nil "c"] (mapv #(get-in views [(:selected %) :thread-id]) slots)))
            (is (= "c" (:active-thread-id (details/build-render-model
                                           (rf/compute-sub [details-sub/state-id] opened)))))))))))

(deftest desktop-keeps-shared-leases-through-selection-zoom-and-restore
  (rf/with-new-frame [frame (rf/make-frame {})]
    (let [changes (atom [])
          persisted (atom nil)
          opts (assoc-in (capture-starts changes) [:fx-overrides connection/persist-selection-fx-id]
                         (fn [_ value] (reset! persisted value)))
          db #(rf/app-db-value frame)
          send! #(rf/dispatch-sync % opts)
          a (session/session-key "a") b (session/session-key "b") c (session/session-key "c")]
      (send! [:rf/set-db (assoc-in split-db workspace/workspace-path workspace/initial)])
      (send! [connection/select-id "a"])
      (send! [connection/select-id "b" {:edge :right}])
      (is (= [a b] (mapv :key @changes)))
      (reset! changes [])
      (send! [connection/select-id "a"])
      (is (= "a" (:active-thread-id (db)) (:session-id @persisted)))
      (is (empty? @changes))
      (send! [connection/select-id "c"])
      (is (= [{:key a} {:key c :url url}] (mapv #(select-keys % [:key :url]) @changes)))
      (is (= #{b c} (set (keys (:resources (db))))))
      (reset! changes [])
      (send! [:rf/set-db (update-in (db) workspace/workspace-path
                                    #(-> (workspace/command-result % {:op :focus :node-id (:id (panes/active-panel %))}) :state))])
      (send! [connection/sync-id])
      (is (= [{:key b}] @changes))
      (send! [:rf/set-db (assoc-in (db) workspace/workspace-path workspace/initial)])
      (send! [connection/sync-id])
      (is (empty? (:resources (db))) "empty slots never fall back to the old active Thread"))))

(deftest pending-anchor-only-moves-its-own-window
  (rf/with-new-frame [frame (rf/make-frame {})]
    (let [changes (atom []) windows (atom [])
          opts (update (capture-starts changes) :fx-overrides assoc
                       runtime/set-window-id (fn [_ args] (swap! windows conj args))
                       connection/persist-selection-fx-id (fn [_ _]))
          a (session/chat-key "a") b (session/chat-key "b")]
      (rf/dispatch-sync [:rf/set-db (-> split-db
                                       (assoc-in [:rf2/host :chat-window?] true)
                                       (assoc-in connection/anchor-path {:thread-id "a" :row-id "row1"}))])
      (rf/dispatch-sync [connection/sync-id] opts)
      (is (= {a (session/chat-window "row1") b (session/chat-window nil)}
             (into {} (map (juxt :key :window)) @changes)))
      (is (= #{:batched} (set (map :mode @changes))))
      (rf/dispatch-sync [:rf/set-db (assoc-in (rf/app-db-value frame) connection/anchor-path
                                              {:thread-id "a" :row-id "row2"})])
      (rf/dispatch-sync [connection/select-id "a"] opts)
      (is (= [[a (session/chat-window "row2")]] @windows))
      (is (= 2 (count @changes))))))

(deftest mobile-observes-only-the-open-thread-without-rebinding-the-desktop
  (rf/with-new-frame [frame (rf/make-frame {})]
    (let [opts (assoc-in (capture-starts (atom [])) [:fx-overrides connection/persist-selection-fx-id] (fn [_ _]))
          send! #(rf/dispatch-sync % opts)
          keys-held #(set (keys (:resources (rf/app-db-value frame))))]
      (send! [:rf/set-db split-db])
      (send! [connection/sync-id])
      (send! [mobile/set-layout-mode-id :mobile])
      (is (empty? (keys-held)))
      (send! [connection/select-id "c"])
      (is (= #{(session/session-key "c")} (keys-held)))
      (send! [mobile/back-to-threads-id])
      (is (empty? (keys-held)))
      (send! [mobile/set-layout-mode-id :desktop])
      (is (= #{(session/session-key "a") (session/session-key "b")} (keys-held))))))

(deftest switching-accounts-without-stop-drops-the-previous-workspace
  (rf/with-new-frame [frame (rf/make-frame {})]
    (rf/dispatch-sync [:rf/set-db (assoc split-db :server-session {:user-id "u1"})])
    (rf/dispatch-sync [connection/start-id {:user-id "u2"} nil ::turn-ended]
                      (assoc (capture-starts (atom [])) :rf.cofx {connection/flow-url-cofx-id url}))
    (let [db (rf/app-db-value frame)]
      (is (= "u2" (get-in db [:server-session :user-id])))
      (is (nil? (:active-thread-id db)))
      (is (empty? (panes/visible-panels (get-in db workspace/workspace-path))))
      (is (not-any? (:resources db) [(session/session-key "a") (session/session-key "b")])))))

(deftest stop-releases-every-owner-and-clears-connection-state
  (rf/with-new-frame [frame (rf/make-frame {})]
    (let [opts (-> (capture-starts (atom []))
                   (assoc :rf.cofx {connection/flow-url-cofx-id url})
                   (assoc-in [:fx-overrides connection/persist-selection-fx-id] (fn [_ _])))]
      (rf/dispatch-sync [:rf/set-db {:rf2/native-host {:workspace-markdown-preview? true}
                                    :models [{:id "m"}] :ui {:composer {:text "draft"}}}])
      (rf/dispatch-sync [connection/start-id {:user-id "u1"} thread-id ::turn-ended] opts)
      (rf/dispatch-sync [connection/select-id "b" {:edge :right}] opts)
      (is (every? (:resources (rf/app-db-value frame)) [session/index-key thread-key (session/session-key "b")]))
      (rf/dispatch-sync [connection/stop-id] opts)
      (let [db (rf/app-db-value frame)]
        (is (empty? (:resources db)))
        (is (nil? (get-in db workspace/workspace-path)))
        (is (nil? (:active-thread-id db)))
        (is (nil? (:models db)))
        (is (nil? (get-in db [:ui :composer]))))
      (rf/dispatch-sync [connection/start-id {:user-id "u2"} thread-id ::turn-ended] opts)
      (is (get-in (rf/app-db-value frame) [:resources thread-key]))
      (is (nil? (get-in (rf/app-db-value frame) [:resources (session/session-key "b")]))))))

;; ---------------------------------------------------------------------------
;; Administrator console: the console page itself never takes a transport
;; resource. A deep link loads the rail over HTTP before authentication has
;; finished, so the inspected Session is only held once the host config — and
;; with it the flow endpoint — exists.

(def ^:private other-user "u2")
(def ^:private other-thread "t2")
(def ^:private other-key (session/session-key other-thread other-user))

(defn- admin-workspace
  []
  (-> (admin-model/loading nil other-user other-thread "/admin/threads" "r1")
      (admin-model/list-loaded {:threads [{:thread-id other-thread :title "Report"}]
                                :accounts [{:user-id other-user
                                            :identity-type "email"
                                            :identity-value "member@example.com"}]})))

(deftest admin-console-holds-the-inspected-session-only-after-the-host-exists
  (rf/with-new-frame
    [frame (rf/make-frame
            {:initial-events
             [[:rf/set-db {:server-session {:user-id "u1"}
                           :ui {:route (route/route-state
                                        (route/admin-threads-path other-user other-thread))
                                :desktop (get-in split-db [:ui :desktop])
                                :admin-thread-workspace (admin-workspace)}}]]})]
    (let [starts (atom [])]
      (rf/dispatch-sync [connection/sync-id] (capture-starts starts))
      (testing "a rail loaded before authentication observes nothing yet"
        (is (empty? @starts))
        (is (nil? (get-in (rf/app-db-value frame) [:resources other-key]))))

      (rf/dispatch-sync
       [connection/start-id {:user-id "u1"} nil ::turn-ended]
       (-> (capture-starts starts)
           (assoc :rf.cofx {connection/flow-url-cofx-id url})))
      (testing "the authenticated host observes the inspected account's Session"
        (is (contains? (into #{} (map :key) @starts) other-key))
        (is (= #{connection/admin-thread-owner}
               (get-in (rf/app-db-value frame) [:resources other-key :owners])))
        (is (= url (some :url @starts)))
        (testing "and never the administrator's own Session share"
          (is (= #{other-key session/index-key session/runners-key session/turn-events-key}
                 (set (keys (:resources (rf/app-db-value frame))))))))

      (rf/dispatch-sync
       [route-event/navigate-id "/"]
       (assoc-in (capture-starts starts) [:fx-overrides route-event/push-state-fx-id] (fn [_ _] nil)))
      (testing "leaving the console restores only the desktop's own Sessions"
        (let [resources (:resources (rf/app-db-value frame))]
          (is (nil? (get resources other-key)))
          (is (every? resources [(session/session-key "a") (session/session-key "b")])))))))
