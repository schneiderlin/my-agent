(ns com.zihao.my-agent-web.rf2.ui.workspace.git-model
  (:require [clojure.string :as str]
            [com.zihao.re-frame-workspace.interface :as ws]))

(defn basename [path] (last (str/split (or path "") #"[/\\]")))
(defn short-id [sha] (when sha (subs sha 0 (min 8 (count sha)))))
(defn ref-label [ref] (str/replace (or ref "") #"^refs/(heads|remotes|tags)/" ""))

(defn source-label [{:keys [base tip source-side]}]
  (case source-side "base" (short-id base) "tip" (short-id tip)
        "head" "HEAD" "index" "Index" "worktree" "Worktree"))

(defn- location [state id offset]
  (let [record (get-in state [:layout :views id])]
    (assoc (select-keys record [:type :request :line :snapshot :title :closable?]) :id id :offset offset)))

(defn- visit [state from {:keys [id type offset] :as dest} split? history]
  (let [panel (ws/panel-of (get-in state [:layout :root]) from)
        open (cond-> {:op :open-tab :with-view-id from :view-id id :preview? true
                      :record (dissoc dest :id :offset)}
               split? (assoc :target {:kind :edge :node-id (:id panel) :edge :right :fraction 0.5}))]
    (if (or (not panel)
            (and (= type :git-diff) (not (get-in state [:layout :views id])))) state
      (-> (cond-> state (= :git-diff (get-in state [:layout :views from :type]))
            (ws/transition {:op :keep-open :view-id from}))
          (ws/transition open)
          (update-in [:layout :views id]
                     #(-> % (assoc :line (:line dest) :restore offset :navigation history)
                          (cond-> (= type :source-reader) (assoc :request (:request dest)))
                          (update :jump-id (fnil inc 0))))))))

(defn open-source [state {:keys [from request line snapshot split? offset]}]
  (let [split-origin (when split? (:id (ws/panel-of (get-in state [:layout :root]) from)))
        id (str "source:" (pr-str [(dissoc request :handle) snapshot split-origin]))
        record {:id id :type :source-reader :request request :line line :snapshot snapshot :closable? true
                :title (str (basename (:path request)) " · " (source-label request))}
        back (get-in state [:layout :views from :navigation :back])]
    (visit state from record split? {:back (vec (take-last 32 (conj (vec back) (location state from offset))))})))

(defn travel [state {:keys [from direction offset]}]
  (let [history (get-in state [:layout :views from :navigation])
        other (if (= :back direction) :forward :back)]
    (if-let [dest (peek (direction history))]
      (visit state from dest false (-> history (update direction pop)
                                       (update other #(conj (vec %) (location state from offset)))))
      state)))

(defn unpushed-ids [commits [base head]]
  ;; Match the Runner's first-parent range, not every row above the base.
  (let [by-id (into {} (map (juxt :sha identity)) commits)]
    (loop [id head ids #{}]
      (if (or (= id base) (not (contains? by-id id))) ids
          (recur (first (:parents (by-id id))) (conj ids id))))))

(defn graph-rows
  "Each lane waits for a parent. Shared parents converge instead of duplicating a lane."
  [commits]
  (loop [rows [] lanes [] [commit & more] commits]
    (if-not commit rows
      (let [{:keys [sha parents]} commit
            before (if (some #{sha} lanes) lanes (conj lanes sha))
            index (zipmap before (range))
            lane (index sha)
            next-lanes (vec (distinct (concat (take lane before) parents (drop (inc lane) before))))
            positions (zipmap next-lanes (range))
            edges (for [id before parent (if (= sha id) parents [id])]
                    [(index id) (positions parent)])]
        (recur (conj rows (assoc commit :lane lane :edges (vec edges))) next-lanes more)))))

(defn- diff-panel [state]
  (let [{:keys [views root]} (:layout state)
        panels (filter #(some (fn [id] (= :git-diff (:type (get views id)))) (:tabs %))
                       (tree-seq :children :children root))]
    (or (some (set (map :id panels)) (:recent-panel-ids state)) (:id (first panels)))))

(defn open-diff [state {:keys [request files path keep? title width snapshot]}]
  (let [scope (mapv request [:runner-id :scope :range :base :tip])
        all-id (str "diff:" (pr-str [scope nil]))
        jump? (and path (not keep?) (some #(= all-id (:selected %)) (ws/visible-panels state)))
        id (if jump? all-id (str "diff:" (pr-str [scope path])))
        panel (diff-panel state)
        target (cond panel {:kind :tab :node-id panel}
                     (< (or width 0) 740) {:kind :tab :node-id (:id (ws/active-panel state))}
                     :else {:kind :edge :edge :right :node-id (get-in state [:layout :root :id]) :fraction 0.52})
        opened (ws/transition state {:op :open-tab :target target :view-id id :preview? (not keep?)
                                     :record {:type :git-diff :title title :closable? true
                                              :request request :path path}})]
    (cond-> opened
      (get-in opened [:layout :views id])
      (update-in [:layout :views id] assoc :snapshot snapshot
                 :files (if (and path (not jump?)) (filterv #(= path (:path %)) files) files))
      jump?
      (update-in [:layout :views id] #(-> % (assoc :jump path :restore nil) (update :jump-id (fnil inc 0)))))))
