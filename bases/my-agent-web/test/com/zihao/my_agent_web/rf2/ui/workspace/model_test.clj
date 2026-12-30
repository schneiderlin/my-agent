(ns com.zihao.my-agent-web.rf2.ui.workspace.model-test
  (:require [clojure.test :refer [deftest is]]
            [com.zihao.my-agent-web.rf2.route :as route]
            [com.zihao.my-agent-web.rf2.ui.desktop.workspace-model :as desktop]
            [com.zihao.my-agent-web.rf2.ui.items.model :as items]
            [com.zihao.my-agent-web.rf2.ui.workspace.git-model :as git]
            [com.zihao.my-agent-web.rf2.ui.workspace.model :as model]
            [com.zihao.re-frame-workspace.interface :as workspace]
            [com.zihao.re-frame-workspace.interface.geometry :as geo]))

(defn- apply-command [state command]
  (:state (desktop/command-result state command)))

(defn- panel [id view-id]
  {:kind :panel :id id :tabs [view-id] :selected view-id})

(defn- root [state] (get-in state [:layout :root]))

(deftest conversations-open-on-demand
  (let [needs (desktop/open-item desktop/initial :needs)
        chat (desktop/open-thread needs "A" nil)
        closed (apply-command chat {:op :close-tab :view-id (desktop/active-conversation chat)})]
    (is (empty? (workspace/visible-panels desktop/initial)))
    (is (= [:needs] (:tabs (root needs))))
    (is (= #{"A"} (desktop/visible-thread-ids chat)))
    (is (= (root needs) (root closed)))
    (is (empty? (workspace/visible-panels (apply-command closed {:op :close-tab :view-id :needs}))))))

(deftest restored-detail-keeps-its-width-when-a-conversation-closes
  (let [preset {:version 1 :root {:kind :split :axis :x :weights [2 3 5 2]
                                  :children (mapv #(hash-map :kind :panel :tabs [%] :selected 0)
                                                  [:conversation :conversation :conversation :detail])}}
        state (model/restore-preset desktop/initial preset {})
        closed (apply-command state {:op :close-tab :workspace-width 1224
                                     :view-id (get-in (root state) [:children 1 :selected])})]
    (is (= [288 720 200] (mapv #(get-in % [:rect 2]) (:panels (geo/geometry (root closed) 1224 800)))))))

(deftest proposition-sources-share-a-panel-and-reuse-tabs-by-id
  (let [open (fn [state tab kind id]
               (apply-command state {:op :open-tab :edge :right :view-id tab
                                     :record {:type :search-source :account "u" :revision tab
                                              :locate {:type kind :id id} :closable? true}}))
        opened (-> desktop/initial
                   (open "a" "proposition" "one")
                   (open "other" "thread" "one")
                   (open "b" "proposition" "two"))
        again (open opened "new" "proposition" "one")]
    (is (= 2 (count (workspace/visible-panels opened))))
    (is (= ["a" "b"] (:tabs (workspace/active-panel opened))))
    (is (= "b" (:selected (workspace/active-panel opened))))
    (is (= ["a" "b"] (:tabs (workspace/active-panel again))))
    (is (= "a" (:selected (workspace/active-panel again))))
    (is (= "new" (:revision (desktop/active-view again))))))

(deftest question-links-only-focus-the-target-ticket
  (let [db (assoc-in {} route/route-path (route/route-state (items/location "cost" "rollout")))
        params #(last (items/page-key db %))]
    (is (= "cost" (items/route-page db)))
    (is (= "rollout" (:question (params "cost"))))
    (is (nil? (:question (params "login"))))))

(deftest tickets-have-independent-panels-and-no-content-in-presets
  (let [split (-> desktop/initial
                  (desktop/open-thread "chat" nil)
                  (desktop/open-item :items)
                  (desktop/open-item "cost")
                  (apply-command {:op :split-active :edge :right})
                  (desktop/open-item :items))
        preset (model/layout-preset split)
        restored (model/restore-preset desktop/initial preset {})
        next-state (desktop/open-item restored "login")]
    (is (= #{:items "cost"} (desktop/visible-items split)))
    (is (= "chat" (desktop/active-thread-id split)))
    (is (= (:layout split) (:layout (desktop/open-item split :items))))
    (is (= #{:items} (desktop/visible-items restored)))
    (is (= #{:items "login"} (desktop/visible-items next-state)))
    (is (= preset (model/layout-preset next-state)))
    (is (= #{:items/list :items/count :items/detail}
           (set (map #(second (:key %)) (items/leases {} (desktop/visible-items next-state))))))))

(deftest graph-lanes-join-at-the-shared-parent
  (let [rows (git/graph-rows [{:sha "merge" :parents ["left" "right"]}
                              {:sha "right" :parents ["common"]}
                              {:sha "left" :parents ["common"]}
                              {:sha "common" :parents []}])]
    (is (= [0 1 0 0] (mapv :lane rows)))
    (is (= #{"merge" "left"} (git/unpushed-ids rows ["common" "merge"])))
    (is (= [[0 0] [0 1]] (:edges (first rows))))
    (is (= [[0 0] [1 0]] (:edges (nth rows 2))))))

(deftest git-shortcuts-reuse-the-matching-worktree
  (let [open (fn [state id tree local?]
               (apply-command state {:op :open-git :view-id id
                                     :record {:type :git-graph :git-target {:tree tree} :uncommitted? local?}}))
        state (-> desktop/initial (open :a "one" false) (open :b "two" false) (open :c "one" true))]
    (is (= [:a :b] (:tabs (root state))))
    (is (= :a (:selected (root state))))
    (is (true? (get-in state [:layout :views :a :uncommitted?])))))

(deftest only-a-visible-matching-comparison-consumes-file-navigation
  (let [all {:op :open-diff :width 1200 :request {:scope "one" :tip "abc"}}
        file (assoc all :path "one.java")
        opened (apply-command desktop/initial all)
        jumped (apply-command opened file)
        kept (apply-command jumped (assoc file :keep? true))
        other (apply-command opened (assoc-in file [:request :scope] "two"))
        selected #(get-in % [:layout :views (:selected (workspace/active-panel %))])]
    (is (= "one.java" (:jump (selected jumped))))
    (is (= (root opened) (root jumped)))
    (is (= "one.java" (:path (selected kept))))
    (is (not (:preview? (selected kept))))
    (is (= 2 (count (:tabs (workspace/active-panel kept)))))
    (is (= "two" (get-in (selected other) [:request :scope])))
    (is (nil? (:jump (selected other))))))

(deftest source-navigation-retains-the-diff-and-reuses-the-preview
  (let [request {:scope "one" :base "abc" :tip "def" :path "a.java"}
        opened (apply-command desktop/initial {:op :open-diff :width 1200 :request request})
        selected #(:selected (workspace/active-panel %))
        diff (selected opened)
        visit (fn [state side line]
                (apply-command state {:op :open-source :from diff :line line
                                      :request (assoc request :source-side side)}))
        old (visit opened "base" 32)
        new (visit old "tip" 33)
        moved (visit new "tip" 99)]
    (is (= [diff (selected new)] (:tabs (workspace/active-panel new))))
    (is (not (get-in new [:layout :views diff :preview?])))
    (is (not= (selected old) (selected new)))
    (is (= (selected new) (selected moved)))
    (is (= 99 (get-in moved [:layout :views (selected moved) :line])))))

(deftest definition-history-restores-diff-and-forks-on-a-new-jump
  (let [q {:scope "repo" :base "old" :tip "new"}
        selected #(:selected (workspace/active-panel %))
        jump #(apply-command %1 {:op :open-source :request (assoc q :source-side "tip" :path %2)
                                 :line 7 :from (selected %1) :offset {:top 300}})
        travel #(apply-command %1 {:op :source-travel :direction %2 :from (selected %1)})
        diff (apply-command desktop/initial {:op :open-diff :request q :width 1000})
        first-file (jump diff "A.java") second-file (jump first-file "B.java")
        back (travel second-file :back) original (travel back :back)
        fork (jump back "C.java")]
    (is (= (selected diff) (selected original)))
    (is (= 300 (get-in original [:layout :views (selected original) :restore :top])))
    (is (= (selected first-file) (selected (travel original :forward))))
    (is (= (selected second-file) (selected (travel back :forward))))
    (is (= fork (travel fork :forward)))))

(deftest space-views-restore-geometry-without-replaying-account-bindings
  (let [group {:space "team"}
        setup {:bot "bob"}
        state (-> desktop/initial (desktop/open-space group) (desktop/open-space setup)
                  (apply-command {:op :split-active :edge :right})
                  (desktop/open-space group))
        opened (desktop/open-private state setup "private-id")
        preset (model/layout-preset opened)
        restored (model/restore-preset desktop/initial preset {})
        focused (apply-command opened {:op :focus :node-id (:id (workspace/active-panel opened))})
        closed (apply-command opened {:op :close-tab :view-id (:selected (workspace/active-panel opened))})]
    (is (= #{group} (desktop/visible-queries opened)))
    (is (= #{"private-id"} (desktop/visible-thread-ids opened)))
    (is (empty? (desktop/visible-queries focused)))
    (is (= #{group} (desktop/visible-queries (desktop/open-space focused group))))
    (is (empty? (desktop/visible-thread-ids closed)))
    (is (= 2 (count (workspace/visible-panels restored))))
    (is (empty? (desktop/visible-queries restored)))
    (is (empty? (desktop/visible-thread-ids restored)))
    (is (= (count (get-in restored [:layout :views]))
           (count (get-in (desktop/open-space restored group) [:layout :views]))))))

(defn- move [from view-id target]
  {:op :move :panel-id from :view-id view-id :target target})

(defn- resize [state i span delta]
  (let [{:keys [id children]} (root state)]
    (-> state
        (workspace/transition {:op :resize-start :span span
                               :seam {:node-id id :left-id (:id (children i)) :right-id (:id (children (inc i)))}})
        (workspace/transition {:op :resize-end :delta delta}))))

(deftest epubs-share-a-reader-pane-without-replacing-the-conversation
  (let [initial (workspace/initial-state
                 {:root (panel :chat :conversation)
                  :views {:conversation {:type :conversation}}} [])
        open (fn [state id]
               (apply-command state {:op :open-epub :view-id id
                                     :record {:type :epub :closable? true}}))
        close (fn [state id] (workspace/transition state {:op :close-tab :view-id id}))
        one (open initial :book-a)
        both (open one :book-b)
        reopened (open both :book-a)
        reader #(peek (:children (root %)))]
    (is (= [[:conversation] [:book-a]] (mapv :tabs (:children (root one)))))
    (is (= [[:conversation] [:book-a :book-b]] (mapv :tabs (:children (root both)))))
    (is (model/visible-epub? both))
    (is (not (model/visible-epub? (workspace/transition both {:op :focus :node-id :chat}))))
    (is (= :book-b (:selected (reader both))))
    (is (= [:book-a :book-b] (:tabs (reader reopened))))
    (is (= :book-a (:selected (reader reopened))))
    (is (= (root initial) (root (-> reopened (close :book-a) (close :book-b)))))))

(deftest preset-keeps-geometry-and-selected-types-not-thread-or-document-data
  (let [chat (assoc (panel :chat :conversation) :tabs [:conversation :markdown])
        state (workspace/initial-state
               {:root {:kind :split :id :root :axis :x :weights [3 1 2]
                       :children [chat (panel :changes-panel :changes)
                                  {:kind :split :id :side :axis :y :weights [4 1]
                                   :children [(assoc (panel :reading :book-b) :tabs [:book-a :book-b])
                                              (assoc (panel :details :music) :tabs [:detail :music])]}]}
                :views {:conversation {:type :conversation :thread-id "live-thread"}
                        :markdown {:type :markdown} :changes {:type :changes}
                        :book-a {:type :epub :title "A" :document-key "/a.epub"}
                        :book-b {:type :epub :title "B" :document-key "/b.epub"}
                        :detail {:type :detail}
                        :music {:type :music :track-id "playing"}}} [])
        base (workspace/initial-state {:root (panel :chat :conversation)
                                   :views {:conversation {:type :conversation} :detail {:type :detail}}} [])
        resized (-> state
                    (resize 0 400 -100)
                    (resize 1 400 100)
                    (workspace/transition {:op :focus :node-id :chat}))
        preset (model/layout-preset resized)
        restored (model/restore-preset base preset {:epub? true :music? true})
        no-music (model/restore-preset base preset {:epub? true})
        [first-slot second-slot] (-> restored root :children second :children first :tabs)
        opened (apply-command restored {:op :open-epub :view-id :new-book :slot-id second-slot
                                        :record {:type :epub :title "New book"}})
        cleared (apply-command opened {:op :clear-epub-slot :view-id second-slot})]
    (is (= {:version 1 :root {:kind :split :axis :x :weights [2 1]
                             :children [{:kind :panel :tabs [:conversation] :selected 0}
                                        {:kind :split :axis :y :weights [4 1]
                                         :children [{:kind :panel :tabs [:epub :epub] :selected 1}
                                                    {:kind :panel :tabs [:detail :music] :selected 1}]}]}}
           preset))
    (is (= preset (model/layout-preset restored)))
    (is (= :music (-> restored root :children second :children second :selected)))
    (is (= :music (get-in restored [:layout :views :music :type])))
    (is (nil? (get-in restored [:layout :views :music :track-id])))
    (is (nil? (get-in no-music [:layout :views :music])))
    (is (= :detail (-> no-music root :children second :children second :selected)))
    (is (nil? (:focused-node-id restored)))
    (is (not (model/visible-epub? restored)))
    (is (nil? (get-in opened [:layout :views first-slot :document-key])))
    (is (= :new-book (get-in opened [:layout :views second-slot :document-key])))
    (is (model/visible-epub? opened))
    (is (= (:layout restored) (:layout cleared)))
    (is (= [[:conversation] [:detail]]
           (mapv :tabs (:children (:root (model/layout-preset (model/restore-preset base preset {})))))))))

(deftest restored-conversations-are-independent-empty-destinations
  (let [split (-> desktop/initial (desktop/open-thread "A" nil) (desktop/open-thread "B" {:edge :right}))
        preset (model/layout-preset split)
        restored (model/restore-preset desktop/initial preset {})
        [left right] (workspace/visible-panels restored)
        activate (fn [state panel] (:state (desktop/command-result state {:op :activate :node-id (:id panel)})))
        a (desktop/open-thread (activate restored left) "A" nil)
        empty-right (activate a right)
        both (desktop/open-thread empty-right "B" nil)
        replaced (desktop/open-thread both "C" nil)
        tabbed (desktop/open-thread replaced "D" {:new-tab? true})
        zoomed (:state (desktop/command-result tabbed {:op :focus :node-id (:id left)}))
        revealed (desktop/open-thread zoomed "C" {:edge :right})]
    (is (not= (:selected left) (:selected right)))
    (is (empty? (desktop/visible-thread-ids restored)))
    (is (nil? (desktop/active-thread-id empty-right)))
    (is (= #{"A" "B"} (desktop/visible-thread-ids both)))
    (is (= preset (model/layout-preset replaced)))
    (is (= #{"A" "D"} (desktop/visible-thread-ids tabbed)))
    (is (= #{"A"} (desktop/visible-thread-ids zoomed)))
    (is (= #{"A" "C"} (desktop/visible-thread-ids revealed)))
    (is (= (:selected right) (desktop/active-conversation revealed)))
    (is (= (root (desktop/open-thread tabbed "C" nil)) (root revealed)))))

(deftest detail-holds-only-the-last-obscured-thread-and-closing-releases-it
  (let [a (desktop/open-thread desktop/initial "A" nil)
        conversation (desktop/active-conversation a)
        detail (workspace/transition a {:op :show-view :view-id :detail})
        tool (workspace/transition detail {:op :open-tab :with-view-id conversation :record model/music-tab :view-id :music})
        hidden (workspace/transition tool {:op :hide-view :view-id :detail})
        tools (workspace/transition hidden {:op :close-tab :view-id conversation})
        restore #(model/restore-preset desktop/initial (model/layout-preset %) {:music? true})
        blank (restore (workspace/transition tools {:op :close-tab :view-id :music}))]
    (is (= #{"A"} (desktop/visible-thread-ids tool)))
    (is (empty? (desktop/visible-thread-ids hidden)))
    (is (nil? (desktop/active-conversation (restore tools))))
    (is (nil? (root blank)))
    (is (= #{"B"} (desktop/visible-thread-ids (desktop/open-thread blank "B" nil))))))

(defn- rectangles [state w h]
  (into {} (map (fn [{:keys [panel rect]}] [(:id panel) rect]))
        (:panels (geo/geometry (root state) w h))))

(deftest desktop-opening-policy
  (let [initial (workspace/initial-state
                 {:root (panel :chat :conversation)
                  :views {:conversation {:type :conversation} :detail {:type :detail}}
                  :hidden {:detail {:panel (panel :detail-panel :detail)}}} [])
        split (workspace/transition initial {:op :open-tab :edge :right :view-id :music :record model/music-tab})
        preset (model/restore-preset initial (model/layout-preset split) {:music? true})
        show {:op :show-view :view-id :detail :workspace-width 2000
              :opening-size {:ratio 0.3 :min-px 230 :max-px 400}}
        md (fn [id] {:op :open-markdown :view-id id :record {:type :markdown :closable? true}})]
    (let [graph {:op :open-graph :workspace-width 1000 :opening-size {:ratio 0.5}}
          opened (apply-command initial graph)
          saved (model/layout-preset opened)
          restored (model/restore-preset initial saved {:knowledge-graph? true})
          closed (workspace/transition restored {:op :close-tab :view-id :knowledge-graph})]
      (is (= [[:conversation] [:knowledge-graph]] (mapv :tabs (:children (root opened)))))
      (is (= saved (model/layout-preset (apply-command restored (dissoc graph :opening-size)))))
      (is (= (model/layout-preset initial) (model/layout-preset (model/restore-preset initial saved {}))))
      (is (= (model/layout-preset initial) (model/layout-preset closed))))
    (let [wide (assoc (md :a-md) :workspace-width (+ geo/gap 800)
                      :opening-size {:ratio 0.4 :min-remaining-px 480})
          narrow (update wide :workspace-width dec)
          opened (apply-command initial wide)
          adjusted (resize opened 0 (:workspace-width wide) 60)
          reused (apply-command adjusted (assoc narrow :view-id :b-md))
          tabbed (apply-command initial narrow)]
      (is (= [[:conversation] [:a-md]] (mapv :tabs (:children (root opened)))))
      (is (= [[:conversation] [:a-md :b-md]] (mapv :tabs (:children (root reused)))))
      (is (= (:weights (root adjusted)) (:weights (root reused))))
      (is (= [:conversation :a-md] (:tabs (root tabbed))))
      (is (= [:conversation :a-md :b-md]
             (:tabs (root (apply-command tabbed (assoc wide :view-id :b-md)))))))
    (let [book {:op :open-epub :view-id :book :record {:type :epub :closable? true}
                :workspace-width (+ geo/gap 350 320)
                :opening-size {:ratio 0.4 :min-px 320 :min-remaining-px 350}}
          opened (apply-command initial book)
          next-book (assoc (update book :workspace-width dec) :view-id :second)]
      (is (= [[:conversation] [:book :second]]
             (mapv :tabs (:children (root (apply-command opened next-book))))))
      (is (= [:conversation :second] (:tabs (root (apply-command initial next-book))))))
    (let [narrow (apply-command initial (assoc show :workspace-width 220))]
      (is (= [:conversation :detail] (:tabs (root narrow))))
      (is (= :detail (:selected (root narrow)))))
    (let [opened (apply-command initial (assoc-in show [:opening-size :max-px] 520))]
      (is (< (abs (- 520 (nth ((rectangles opened 2000 600) :detail-panel) 2))) 1e-8)))
    (doseq [state [split preset]]
      (let [opened (apply-command state show)
            [[x y w h] :as detail-rects] (keep (fn [{:keys [panel rect]}]
                                               (when (some #{:detail} (:tabs panel)) rect))
                                             (:panels (geo/geometry (root opened) 2000 600)))
            restored (model/restore-preset initial (model/layout-preset opened) {:music? true})]
        (is (= 1 (count detail-rects)))
        (is (every? true? (map #(< (abs (- %1 %2)) 1e-8) [1600 0 400 600] [x y w h])))
        (is (= (model/layout-preset opened) (model/layout-preset restored)))
        (let [smaller (resize opened 0 2000 350)
              larger (resize opened 0 2000 -600)]
          (is (< (nth ((rectangles smaller 2000 600) :detail-panel) 2) 96))
          (is (> (nth ((rectangles larger 2000 600) :detail-panel) 2) 400)))))
    (let [first-doc (apply-command initial (md :a-md))
          docked (workspace/transition first-doc (move :chat :a-md {:kind :edge :node-id :chat :edge :right}))
          second-doc (apply-command docked (md :b-md))
          reopened (apply-command second-doc (md :a-md))]
      (is (= [:conversation :a-md] (:tabs (workspace/panel-of (root first-doc) :a-md))))
      (is (= [:a-md :b-md] (:tabs (workspace/panel-of (root second-doc) :b-md))))
      (is (= :a-md (:selected (workspace/panel-of (root reopened) :a-md)))))))
