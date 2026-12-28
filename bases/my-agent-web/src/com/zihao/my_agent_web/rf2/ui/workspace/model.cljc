(ns com.zihao.my-agent-web.rf2.ui.workspace.model
  (:require [com.zihao.re-frame-workspace.interface :as workspace]))

(def music-tab {:type :music :closable? true})
(def graph-tab {:type :knowledge-graph :closable? true})
(def conversation-tab {:type :conversation :closable? true})

(defn layout-preset
  "Project only restorable view types and layout geometry, never view IDs or content."
  [{:keys [layout]}]
  (letfn [(project [{:keys [kind axis weights children tabs selected grouped?]}]
            (if (= :split kind)
              (workspace/normalize
               (cond-> {:kind kind :axis axis :weights weights :children (mapv project children)}
                 grouped? (assoc :grouped? true)))
              (let [entries (filterv (comp #{:conversation :spaces :items :needs :triggers :ticket :detail :epub :music :knowledge-graph} second)
                                     (mapv (fn [id] [id (get-in layout [:views id :type])]) tabs))]
                (when (seq entries)
                  {:kind :panel :tabs (mapv second entries)
                   :selected (or (first (keep-indexed #(when (= selected (first %2)) %1) entries)) 0)}))))]
    {:version 1 :root (project (:root layout))}))

(defn restore-preset [initial {:keys [version root] :as preset} {:keys [epub? music? knowledge-graph?]}]
  (when (= version 1)
    (let [base (:layout initial)]
      (letfn [(materialize [{:keys [kind axis weights children tabs selected grouped?]} path]
                (case kind
                  :split (when (and (#{:x :y} axis) (vector? children) (vector? weights)
                                    (= (count children) (count weights)) (every? #(and (number? %) (< 0 % 1e12)) weights))
                           (let [branches (keep-indexed (fn [i child]
                                                          (when-let [[node views] (materialize child (conj path i))]
                                                            [node views (nth weights i)])) children)]
                             [(workspace/normalize
                               (cond-> {:kind :split :id [::preset path] :axis axis
                                        :children (mapv first branches) :weights (mapv #(nth % 2) branches)}
                                 grouped? (assoc :grouped? true)))
                              (into {} (mapcat second) branches)]))
                  :panel (when (vector? tabs)
                           (let [records (into [] (keep-indexed
                                                   (fn [i type]
                                                     (case type
                                                       :conversation [i (str "conversation-slot:" (pr-str (conj path i))) conversation-tab]
                                                       :spaces [i (str "spaces-slot:" (pr-str (conj path i)))
                                                                {:type :spaces :title "Spaces" :closable? true}]
                                                       (:items :needs :triggers) [i type {:type type :item-page type :closable? true}]
                                                       :ticket [i (str "ticket-slot:" (pr-str (conj path i)))
                                                                {:type :ticket :closable? true :title "Ticket"}]
                                                       :detail [i type (get-in base [:views type])]
                                                       :epub (when epub? [i (str "epub-slot:" (pr-str (conj path i)))
                                                                          {:type :epub :title "EPUB" :slot? true :closable? true}])
                                                       :music (when music? [i :music music-tab])
                                                       :knowledge-graph (when knowledge-graph? [i :knowledge-graph graph-tab])
                                                       nil))) tabs)
                                 ids (mapv second records)]
                             (when (seq ids)
                               [{:kind :panel :id [::preset path] :tabs ids
                                 :selected (or (some (fn [[i id]] (when (= selected i) id)) records) (first ids))}
                                (into {} (map (fn [[_ id record]] [id record])) records)])))
                  nil))]
        (when-let [[node views] (if (and (contains? preset :root) (nil? root))
                                  [nil {}]
                                  (materialize root []))]
          (let [tabs (mapcat :tabs (tree-seq :children :children node))]
            (when (= (count tabs) (count views))
              (assoc initial :layout (cond-> (assoc base :root node :views (merge (select-keys (:views base) (keys (:hidden base))) views))
                                      (contains? views :detail) (update :hidden dissoc :detail))))))))))

(defn visible-epub? [{:keys [layout] :as state}]
  (boolean (some #(let [{:keys [type slot? document-key]} (get-in layout [:views (:selected %)])]
                    (and (= :epub type) (or (not slot?) document-key)))
                 (workspace/visible-panels state))))

(defn- reader-panel-id [{:keys [root views]}]
  (some (fn [{:keys [id tabs]}]
          (when (and (not-any? #(= :conversation (get-in views [% :type])) tabs)
                     (some #(= :epub (get-in views [% :type])) tabs))
            id))
        (reverse (tree-seq :children :children root))))

(defn open-epub [{:keys [layout] :as state} {:keys [view-id slot-id record target]}]
  (let [{:keys [views root]} layout
        slots (filter #(get-in views [% :slot?]) (mapcat :tabs (tree-seq :children :children root)))
        slot (or slot-id
                 (some #(when (= view-id (get-in views [% :document-key])) %) slots)
                 (when-not (contains? views view-id)
                   (some #(when-not (get-in views [% :document-key]) %) slots)))]
    (cond
      (some #{slot} slots)
      (-> state
          (update-in [:layout :views slot] merge record {:document-key view-id})
          (workspace/reveal slot))

      slot-id state

      :else
      (workspace/transition state {:op :open-tab :view-id view-id :record record
                                   :target (if-let [panel (reader-panel-id layout)]
                                             {:kind :tab :node-id panel}
                                             (or target {:kind :edge :node-id (:id root) :edge :right}))}))))

(defn clear-epub-slot [state view-id]
  (if (get-in state [:layout :views view-id :slot?])
    (update-in state [:layout :views view-id] #(-> % (dissoc :document-key) (assoc :title "EPUB")))
    state))
