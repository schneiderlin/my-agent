(ns com.zihao.my-agent-web.rf2.ui.global-search
  (:require [clojure.string :as str]
            [com.zihao.agent-rf2-chat-surface.interface :as chat]
            [com.zihao.design-system.interface.controls :as controls]
            [com.zihao.my-agent-web.rf2.ui.command-panel.search :as model]
            [com.zihao.re-frame-component.interface :as ui]
            [re-frame.core :as rf]
            [reagent.core :as r]))

(defn result-icon [{:keys [kind icon icon-label]}]
  (let [icon (or icon kind)
        path (case icon
               :command "m4 6 5 5-5 5m8 1h8"
               :thread "M20 11.5a8 8 0 0 1-8 8 8.5 8.5 0 0 1-3.5-.8L4 20l1.3-4.5A8 8 0 1 1 20 11.5Z"
               :item "M6 3h12a3 3 0 0 1 3 3v12a3 3 0 0 1-3 3H6a3 3 0 0 1-3-3V6a3 3 0 0 1 3-3Z M7.5 12l3 3 6-6"
               :proposition "M9 17c0-4-4-4-4-8a7 7 0 1 1 14 0c0 4-4 4-4 8Z M10 21h4"
               :concept "M12 6Q8 3 2 4v15q6-1 10 2 4-3 10-2V4q-6-1-10 2v15"
               :post "M12 2 2 7l10 5 10-5Z M2 12l10 5 10-5 M2 17l10 5 10-5"
               :search "M18 10.5a7.5 7.5 0 1 1-15 0 7.5 7.5 0 0 1 15 0Z M16 16l5 5"
               nil)]
    (when path
      [:svg (merge {:data-command-kind-icon (name icon) :viewBox "0 0 24 24"
                    :width 16 :height 16 :fill "none" :stroke "currentColor" :stroke-width 1.8
                    :stroke-linecap "round" :stroke-linejoin "round"}
                   (if icon-label {:role "img" :aria-label icon-label} {:aria-hidden true}))
       [:path {:d path}]])))

(rf/reg-sub ::account
  (fn [db _]
    (when (and (= :authenticated (get-in db [:server-session :status]))
               (contains? (get-in db [:rf2/host :capabilities]) :global-search))
      (get-in db [:server-session :user-id]))))

(defn- request! [state options extra selected]
  (let [ticket (random-uuid)]
    (swap! state model/start options extra selected ticket)
    (-> (chat/post-json! "/api/search" (merge options extra))
        (.then #(swap! state model/receive ticket %))
        (.catch #(swap! state model/receive ticket {:status "unavailable"})))))

(defn- select! [state i row]
  (let [{:keys [options revision]} @state]
    (request! state options {:revision revision :locate (select-keys row [:type :id :message :space :comment])} i)))

(defn query! [state options]
  (when (or (not= options (:options @state)) (= :unavailable (:status @state)))
    (if (str/blank? (:query options)) (reset! state {:options options})
        (request! state options nil 0))))

(defn open! [dispatch command account t {:keys [options revision preview]} row]
  (dispatch [command {:op :open-tab :edge :right :view-id (str "source:" (random-uuid))
                      :record {:type :search-source :account account :closable? true
                               :title (or (:label row)
                                          (when (= "proposition" (:type row))
                                            (or (when (= (:id row) (:id preview)) (:title preview))
                                                (model/excerpt row)))
                                          (t (keyword "search" (:type row))))
                               :options options :revision revision
                               :locate (select-keys row [:type :id :message :space :comment])}}]))

(defn- marked [text ranges]
  (loop [i 0 remaining ranges out [:span]]
    (if-let [[a b] (first remaining)]
      (recur (max b i) (next remaining)
             (cond-> out (> a i) (conj (subs text i a)) (> b i) (conj [:mark (subs text (max a i) b)])))
      (conj out (subs text i)))))

(defn- context-view [{:keys [before after row text ranges]}]
  [:div
   (when before [:p [:small before]])
   [:p {:data-row-id row} (marked text ranges)]
   (when after [:p [:small after]])])

(defn- field-view [{:keys [premises conclusion text]} state open-source!]
  (if (and (seq premises) conclusion)
    (let [chip (fn [{:keys [label] :as endpoint}]
                 [controls/button {:label label :disabled? (nil? open-source!)
                                   :on-click #(open-source! @state (assoc endpoint :type "proposition"))}])]
      [:div.search-derivation
       (interpose " + " (for [p premises] ^{:key (:id p)} [chip p]))
       [:span "→"] [chip conclusion]])
    [:p text]))

(defn source [{:keys [options revision locate]} t open-source!]
  (r/with-let [state (r/atom nil)
               land (fn [el] (when el (ui/land! el)) nil)
               _ (request! state options {:revision revision :locate (assoc locate :full true)} nil)]
    (let [{:keys [status preview]} @state]
      [:article {:data-region "global-search" :data-row-id (:row preview) :style {:overflow "auto" :white-space "pre-wrap"}}
       (case status
         :ready [:div
                 (when (:title preview) [:h3 (:title preview)])
                 (for [{:keys [message row role text ranges]} (:conversation preview)]
                   ^{:key message}
                   [:section {:data-row-id row :ref (when (= message (:message preview)) land)}
                    [:small (t (keyword "search" role))] [:p (marked text ranges)]])
                 (for [[i field] (map-indexed vector (:fields preview))]
                   ^{:key i} [:section (when (:type preview) [:small (t (keyword "search" (:field field)))])
                              (field-view field state open-source!)])
                 (for [[i {:keys [thread message label]}] (map-indexed vector (:sources preview))]
                   (if thread
                     ^{:key i} [controls/button {:label (or label thread)
                                                 :on-click #(open-source! @state {:id thread :type "thread" :message message})}]
                     ^{:key i} [:p label]))]
         :loading (t :search/loading)
         (t :search/unavailable))])
    (finally (reset! state nil))))

(defn tab [{:keys [state t open-source! fixture?]}]
  (let [{:keys [options rows status selected selected-message preview next revision coverage page-ticket]} @state
        row (get rows selected) update! #(query! state (merge (:options @state) %))
        choose! (fn [i open?]
                  (when-let [hit (get rows i)]
                    (let [target (if (and open? (= selected i) (= "thread" (:type hit)) selected-message)
                                   (assoc hit :message selected-message) hit)]
                      (cond fixture? (swap! state assoc :selected i :preview (:preview hit))
                            open? (open-source! @state target)
                            :else (select! state i target)))))]
    [:section {:data-region "global-search" :data-state status}
     [ui/ime-safe-input {:aria-label (t :search/title) :placeholder (t :command/search)
                         :value (:query options) :max-length 512
                         :on-value #(when-not fixture? (update! {:query %}))
                         :on-key-down (fn [e]
                                        (case (.-key e)
                                          ("ArrowDown" "ArrowUp")
                                          (let [root (.closest (.-currentTarget e) "section")
                                                i (+ (or (:selected @state) 0) (if (= "ArrowDown" (.-key e)) 1 -1))]
                                            (.preventDefault e)
                                            (choose! i false)
                                            (when (get rows i)
                                              (some-> (.item (.querySelectorAll root ".search-results [aria-pressed]") i)
                                                      (.scrollIntoView #js {:block "nearest"}))))
                                          "Enter" (choose! (:selected @state) true) nil))}]
     [:div.search-filters
      (for [[key label] [[:mine :search/mine] [:sent :search/sent]]]
        ^{:key key} [controls/button {:label (t label) :attrs {:aria-pressed (boolean (key options))}
                                      :variant (if (key options) :primary :secondary)
                                      :on-click #(when-not fixture? (update! {key (not (key options))}))}])
      (for [kind ["thread" "item" "post" "proposition" "concept"]
            :let [active? (= [kind] (:types options))]]
        ^{:key kind} [controls/button {:label (t (keyword "search" kind)) :variant (if active? :primary :ghost)
                                       :on-click #(when-not fixture? (update! {:types (when-not active? [kind])}))}])]
     [:div {:role "status"}
      (case status :loading (t :search/loading) :unavailable (t :search/unavailable)
            :ready (when (empty? rows) (t :command/empty)) nil)
      (when (and (= :ready status) coverage (< (:ready coverage) (:total coverage)))
        [:small (str (when (empty? rows) " · ") (t :search/coverage) " " (:ready coverage) "/" (:total coverage))])]
     [:div.search-body
      [:div.search-results
       (for [[i hit] (map-indexed vector rows)
             :let [description (str/join " · " (remove nil? [(when (:semantic hit) (t :search/semantic))
                                                           (t (keyword "search" (:type hit)))
                                                           (:field hit) (:space hit)]))
                   excerpt (model/excerpt hit)]]
         ^{:key [(:type hit) (:id hit)]}
         [controls/button {:variant :ghost :attrs {:aria-pressed (= selected i) :title description
                                                  :aria-label (str description ": " excerpt)}
                           :content [:span.search-hit (result-icon {:icon (keyword (:type hit))})
                                     [:span excerpt]]
                           :on-click #(choose! i false)}])
       (when next [controls/button {:label (t :search/more) :disabled? (some? page-ticket)
                                    :on-click #(request! state options {:offset next :revision revision} selected)}])]
      (when row
        [:article {:data-row-id (:row preview)}
         [:div {:class (when (:title preview) "search-preview-heading")}
          (when (:title preview) [:h3 (:title preview)])
          [controls/button {:label (t :search/open) :variant (if (:title preview) :secondary :primary)
                            :on-click #(choose! selected true)}]]
         (when (or (> (count (:messages row)) 1) (and (seq (:messages row)) (nil? (:message row))))
           [:div.search-filters
            (for [[i message] (map-indexed vector (:messages row))]
              ^{:key message} [controls/button {:label (str (inc i))
                                               :variant (if (= message (or selected-message (:message row))) :primary :ghost)
                                               :on-click #(select! state selected (assoc row :message message))}])])
         (cond
           (= :unavailable status) nil
           (:text preview) [context-view preview]
           (:type preview)
           [:div.search-knowledge
            (for [[i fields] (map-indexed vector (partition-by :field (:fields preview)))
                  :let [kind (:field (first fields))]]
              ^{:key i}
              [:section {:data-field kind}
               (when-not (= "statement" kind) [:h4 (t (keyword "search" kind))])
               (for [[j field] (map-indexed vector fields)]
                 ^{:key j} [field-view field state open-source!])])]
           (:fields preview) [:div
                              (for [[i field] (map-indexed vector (:fields preview))]
                                ^{:key i} [:p (:text field)])]
           :else [:p (marked (:text row) (:ranges row))])
         (for [{:keys [id message] :as location} (:locations row)]
           ^{:key [id message]} [controls/button {:label id :on-click #(open-source! @state (assoc location :type "thread"))}])
         (for [[i source] (map-indexed vector (if preview (:sources preview) (:sources row)))]
           (if (:message source)
             ^{:key i} [controls/button
                        {:label (or (:label source) (:thread source))
                         :on-click #(open-source! @state {:id (:thread source) :type "thread" :message (:message source)})}]
             ^{:key i} [:p (:label source)]))])]]))
