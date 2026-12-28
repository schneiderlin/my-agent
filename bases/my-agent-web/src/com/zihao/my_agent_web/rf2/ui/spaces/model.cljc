(ns com.zihao.my-agent-web.rf2.ui.spaces.model
  (:require [clojure.string :as str]))

(defn mine? [record] (= :me (:owner record)))

(defn eligible? [{:keys [bots spaces]} sid {:keys [bot sandbox? space] :as thread}]
  (let [members (set (get-in spaces [sid :members]))]
    (and (mine? thread) sandbox? (nil? space) (mine? (bots bot))
         (members :me) (contains? members bot))))

(defn visible? [{:keys [spaces]} {:keys [space bot owner] :as thread}]
  (or (mine? thread)
      (and space (every? (set (get-in spaces [space :members])) [:me bot owner]))))

(defn project [{:keys [page spaces bots threads people bot-filter space-filter] :as state}]
  (let [[kind id] page
        sid (if (= kind :space) id (:space (threads id)))
        members (set (get-in spaces [sid :members]))
        owned (into {} (filter (comp mine? val)) bots)]
    (assoc state :sid sid :authors (merge people bots) :owned owned
           :personal (for [[id t] threads
                           :when (and (mine? t)
                                      (or (nil? bot-filter) (= bot-filter (:bot t)))
                                      (if space-filter (= space-filter (:space t))
                                          (or bot-filter (nil? (:space t)))))] id)
           :eligible (filterv #(eligible? state sid (threads %)) (keys threads))
           :invitees (remove members (keys people)) :available (remove members (keys owned))
           :threads (into {} (filter (comp (partial visible? state) val)) threads))))

(defn- visit [state page]
  (assoc state :page page :panel nil))

(defn- leave [state sid id]
  (let [gone (into #{id} (for [[bid bot] (:bots state) :when (= id (:owner bot))] bid))
        next-state (-> state
                       (update-in [:spaces sid :members] #(filterv (complement gone) %))
                       (update :threads update-vals
                               (fn [t] (if (and (= sid (:space t)) (gone (:bot t)))
                                         (dissoc t :space) t))))]
    (if (= id :me)
      (-> next-state (update :spaces dissoc sid) (dissoc :space-filter) (visit [:home]))
      (assoc next-state :panel :members))))

(defn change [{:keys [page spaces threads bots] :as state} [op arg value avatar]]
  (let [[kind id] page
        thread (get threads id)
        sid (if (= kind :space) id (:space thread))]
    (case op
      :visit (let [[dest key] arg]
               (if (case dest
                     :space (spaces key)
                     :bot (mine? (bots key))
                     :thread (visible? state (threads key))
                     false)
                 (visit state arg) state))
      :panel (assoc state :panel arg)
      :avatar (assoc-in state [(if (= kind :space) :spaces :bots) id :avatar] value)
      :filter (if (= :clear arg) (dissoc state :bot-filter :space-filter) (assoc state arg value))
      :space (if (str/blank? value) state
               (-> state (assoc-in [:spaces arg] {:name value :members [:me] :tone :green :avatar avatar})
                   (visit [:space arg])))
      :save (if (or (str/blank? (:name value)) (and (bots arg) (not (mine? (bots arg))))) state
              (-> state (update-in [:bots arg] #(merge {:tone :green :owner :me :avatar avatar} % value))
                  (visit [:bot arg])))
      :add (if (and (spaces sid) (or (mine? (bots arg)) (get-in state [:people arg]))
                    (not (some #{arg} (get-in spaces [sid :members]))))
             (-> state (update-in [:spaces sid :members] conj arg) (assoc :panel :members)) state)
      :leave (if (or (= arg :me) (mine? (bots arg))) (leave state sid arg) state)
      :link (if (eligible? state sid (threads arg))
              (-> state (assoc-in [:threads arg :space] sid)
                  (update-in [:messages [:space sid]] (fnil conj []) [:me "刚刚" "关联了工作 Thread" arg])
                  (visit [:space sid])) state)
      :unlink (if (mine? thread)
                (-> state (update-in [:threads id] dissoc :space) (visit [:space sid])) state)
      :status (if (mine? thread) (assoc-in state [:threads id :status] arg) state)
      :draft (let [[source revision] arg]
               (if (= revision (count (get-in state [:messages source])))
                 (assoc-in state [:drafts source] value) state))
      :toggle-tool (update-in state [:collapsed page] (fnil #(if (contains? % arg) (disj % arg) (conj % arg)) #{}))
      :send (if (or (str/blank? arg) (not (case kind :thread (mine? thread) :space (spaces id) false)))
              state
              (cond-> (-> state (update :drafts dissoc page)
                          (update-in [:messages page] (fnil conj []) [:me "刚刚" arg]))
                (= kind :thread) (assoc-in [:threads id :status] :running))))))
