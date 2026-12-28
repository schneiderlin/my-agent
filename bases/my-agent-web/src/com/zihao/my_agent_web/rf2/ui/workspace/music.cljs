(ns com.zihao.my-agent-web.rf2.ui.workspace.music
  (:require [clojure.string :as str]
            [com.zihao.design-system.interface.controls :as ds]
            [com.zihao.my-agent-web.rf2.runtime.music-library :as library]
            [com.zihao.my-agent-web.rf2.ui.native-host.event :as native-event]
            [com.zihao.my-agent-web.rf2.ui.native-host.runtime :as native]
            [com.zihao.my-agent-web.rf2.ui.native-host.sub :as native-sub]
            [re-frame.core :as rf]
            [reagent.core :as r]))

(def ^:private path [:ui :music])

(rf/reg-sub ::state (fn [db _] (get-in db path)))

(defn audius-results [tracks]
  (into []
        (keep (fn [{:keys [id title user is_streamable is_stream_gated is_unlisted allowed_api_keys]}]
                (when (and (true? is_streamable) (not is_stream_gated) (not is_unlisted)
                           (empty? allowed_api_keys) (string? id) (re-matches #"[A-Za-z0-9]{1,32}" id)
                           (string? title) (not (str/blank? title)))
                  {:id (str "audius:" id) :title title :artist (:name user) :available? true})))
        tracks))

(rf/reg-fx ::search-audius
 (fn [_ [query token]]
   (let [{:keys [dispatch]} (rf/capture-frame)
         controller (js/AbortController.)
         timeout (js/setTimeout #(.abort controller) 10000)]
     (-> (js/fetch (str "https://api.audius.co/v1/tracks/search?limit=30&query=" (js/encodeURIComponent query))
                   #js {:credentials "omit" :signal (.-signal controller)})
         (.then (fn [response]
                  (if (.-ok response) (.json response) (throw (js/Error. "Audius search failed")))))
         (.then (fn [response]
                  (let [tracks (aget response "data")]
                    (when-not (array? tracks) (throw (js/Error. "Invalid Audius search response")))
                    (dispatch [::search-received token :ready (audius-results (js->clj tracks :keywordize-keys true))]))))
         (.catch (fn [_] (dispatch [::search-received token :error])))
         (.finally #(js/clearTimeout timeout))))))

(rf/reg-event ::select-source
 (fn [{:keys [db]} [_ source]]
   {:db (assoc-in db (conj path :source) source)}))

(rf/reg-event ::search
 (fn [{:keys [db]} [_ text]]
   (let [query (str/trim text)]
     (when-not (str/blank? query)
       (let [token (random-uuid)]
         {:db (assoc-in db (conj path :search) {:query query :token token :status :loading})
          :fx [[::search-audius [query token]]]})))))

(rf/reg-event ::search-received
 (fn [{:keys [db]} [_ token status tracks]]
   (let [search-path (conj path :search)
         search (get-in db search-path)]
     (when (= token (:token search))
       {:db (assoc-in db search-path (assoc (dissoc search :token) :status status :tracks tracks))}))))

(rf/reg-fx ::request
 (fn [_ [payload reply]]
   (let [{:keys [dispatch]} (rf/capture-frame)]
     (-> (native/request! :workspace-music payload)
         (.then #(dispatch (conj reply true (js->clj % :keywordize-keys true))))
         (.catch (fn [_] (dispatch (conj reply false))))))))

(rf/reg-fx ::poll-after-delay
 (fn [_ token]
   (let [{:keys [dispatch]} (rf/capture-frame)]
     (js/setTimeout #(dispatch [::poll token]) 750))))

(defn- latest-playback [current incoming]
  (if (and (:sequence current) (<= (:sequence incoming 0) (:sequence current)))
    current
    incoming))

(defn- playback-effects [db state poll?]
  (if (and poll? (get-in state [:playback :playing?]))
    (if (:poll-token state)
      {:db (assoc-in db path state)}
      (let [token (random-uuid)]
        {:db (assoc-in db path (assoc state :poll-token token))
         :fx [[::poll-after-delay token]]}))
    {:db (assoc-in db path (dissoc state :poll-token))}))

(rf/reg-event native-event/music-playback-received-id
 {:doc "Apply a native transport notification and resume progress polling when playback resumes."}
 (fn [{:keys [db]} [_ playback]]
   (let [state (get-in db path)
         current (:playback state)
         latest (latest-playback current playback)]
     (when (not= current latest)
       (playback-effects db (assoc state :playback latest) true)))))

(rf/reg-event ::control
 (fn [{:keys [db]} [_ {:keys [op position-ms] :as command}]]
   (let [state (get-in db path)
         seek? (= "seek" op)
         token (random-uuid)]
     (when-not (:pending? state)
       {:db (assoc-in db path
                      (cond-> (assoc (dissoc state :poll-token) :token token :pending? (not seek?) :playback-error? false)
                        seek? (assoc-in [:playback :position-ms] position-ms)))
        :fx [[::request [command [::playback-received token false]]]]}))))

(rf/reg-event ::poll
 (fn [{:keys [db]} [_ token]]
   (when (= token (get-in db (conj path :poll-token)))
     {:fx [[::request [{:op "status"} [::playback-received token true]]]]})))

(rf/reg-event ::playback-received
 (fn [{:keys [db]} [_ token poll? ok? playback]]
   (let [state (get-in db path)]
     (when (= token (get state (if poll? :poll-token :token)))
       (playback-effects db
                         (cond-> state
                           poll? (dissoc :poll-token)
                           (not poll?) (assoc :pending? false :playback-error? (not ok?))
                           ok? (update :playback latest-playback playback))
                         (or ok? (not poll?)))))))

(defn- elapsed [ms]
  (let [seconds (quot (or ms 0) 1000)
        remainder (mod seconds 60)]
    (str (quot seconds 60) ":" (when (< remainder 10) "0") remainder)))

(defn panel [{:keys [t state audius? radio-stations on-load on-control on-source on-search]}]
  (let [{:keys [tracks library-status playback playback-error? pending?]} state
        {:keys [track-id playing? failed? live? duration-ms position-ms]} playback
        sources (cond-> [[:local (t :music/library)]]
                  audius? (conj [:audius "Audius"])
                  (seq radio-stations) (conj [:radio (t :music/radio)]))
        source (or (some (fn [[id]] (when (= id (:source state)) id)) sources) :local)
        online? (= :audius source)
        search (:search state)
        visible-tracks (case source :audius (:tracks search) :radio radio-stations tracks)
        current-title (or (:title playback) (some #(when (= track-id (:id %)) (:title %)) tracks))]
    [:section {:data-region "workspace-music" :aria-label (t :music/title)
               :style {:height "100%" :display "flex" :flex-direction "column" :min-width 0
                       :background "var(--web-ui-color-surface)"}}
     [:header {:style {:display "flex" :align-items "center" :justify-content "space-between"
                       :flex-wrap "wrap" :gap 8 :padding "12px 16px"}}
      [:h2 {:style {:font-size "1rem" :margin 0}} (t (if (next sources) :music/title :music/library))]
      (when (= :local source)
        [ds/button {:label (t :music/refresh) :disabled? (= :loading library-status)
                    :on-click on-load}])]
     (when (next sources)
       [:div {:style {:display "grid" :gap 8 :padding "0 16px 12px"}}
        [:div {:role "group" :aria-label (t :music/source) :style {:display "flex" :gap 8 :flex-wrap "wrap"}}
         (for [[id label] sources]
           ^{:key id} [ds/button {:label label :variant (if (= id source) :primary :secondary)
                                 :attrs {:aria-pressed (= id source) :data-action (str "music/source-" (name id))}
                                 :on-click #(on-source id)}])]
        (when online?
          [:form {:style {:display "grid" :grid-template-columns "minmax(0, 1fr) auto" :gap 8 :align-items "end"}
                  :on-submit (fn [event]
                               (.preventDefault event)
                               (on-search (.get (js/FormData. (.-currentTarget event)) "query")))}
           [ds/text-field {:type "search" :placeholder (t :music/audius-placeholder)
                           :input-attrs {:name "query" :required true :max-length 120 :value nil
                                         :default-value (:query search) :aria-label (t :music/audius-placeholder)}}]
           [ds/button {:label (t :music/search) :attrs {:type "submit" :data-action "music/audius-search"}}]])])
     [:div {:style {:flex "1 1 0" :min-height 0 :overflow "auto" :padding "0 16px 12px"}}
      (when (and (= :local source) (= :error library-status))
        [:p {:role "alert"} (t :music/library-error)])
      (when (= :radio source)
        [:p {:style {:margin "0 0 8px"}} (t :music/radio-hint)])
      (cond
        (seq visible-tracks)
        (into [:ul {:style {:margin 0 :padding 0 :list-style "none" :display "grid"
                            :grid-template-columns "minmax(0, 1fr)" :gap 4}}]
              (map (fn [{:keys [id title artist album available?] :as track}]
                     (let [current? (= id track-id)
                           available? (or (= :radio source) available?)
                           details (str/join " · " (remove str/blank? [artist album]))]
                       [:li {:key id :style {:display "grid" :gap 2}}
                        [ds/button {:content [:span {:style {:flex 1 :min-width 0 :white-space "normal"
                                                           :text-align "left" :overflow-wrap "anywhere"}} title]
                                    :disabled? (or pending? (not available?))
                                    :variant (if current? :primary :secondary)
                                    :attrs {:data-action "music/play-track"
                                            :aria-current (when current? "true")}
                                    :on-click #(on-control (cond
                                                             (and current? (not failed?)) {:op (if playing? "pause" "resume")}
                                                             online? {:op "play-audius" :track (select-keys track [:id :title :artist])}
                                                             (= :radio source) {:op "play-radio" :track-id id}
                                                             :else {:op "play" :track-id id :queue-ids (mapv :id tracks)}))}]
                        (when (or (seq details) (not available?))
                          [:small {:style {:padding "0 8px 6px" :overflow-wrap "anywhere"}}
                           (str/join " · " (cond-> [] (seq details) (conj details)
                                            (not available?) (conj (t :music/unavailable))))])])))
              visible-tracks)
        online? (case (:status search)
                  :loading [:p {:role "status"} (t :music/audius-loading)]
                  :error [:p {:role "alert"} (t :music/audius-error)]
                  :ready [:p {:role "status"} (t :music/audius-empty)]
                  [:p (t :music/audius-hint)])
        (some? tracks) [:p (t :music/empty)]
        (not= :error library-status) [:p {:role "status"} (t :music/loading)])]
     (when (or playback playback-error?)
       [:footer {:style {:display "grid" :gap 8 :padding "12px 16px"
                         :background "var(--web-ui-color-surface-muted)"}}
        (when (or playback-error? failed?)
          [:p {:role "alert" :style {:margin 0}}
           (t (cond (and failed? live?) :music/radio-error
                    failed? :music/audius-playback-error
                    :else :music/playback-error))])
        (when playback
          [:<>
           [:div {:style {:display "flex" :align-items "center" :gap 8 :flex-wrap "wrap"}}
            [ds/button {:label (t (if playing? :music/pause :music/play)) :disabled? pending?
                        :on-click #(on-control (cond
                                                 (and failed? live?) {:op "play-radio" :track-id track-id}
                                                 failed? {:op "play-audius" :track {:id track-id :title (:title playback) :artist (:artist playback)}}
                                                 :else {:op (if playing? "pause" "resume")}))}]
            [:strong {:style {:overflow-wrap "anywhere"}} (or current-title (t :music/current-track))]]
           (if live?
             [:small (t :music/live-radio)]
             [:<>
              [:input {:type "range" :min 0 :max duration-ms :step 1000 :value position-ms
                       :style {:width "100%" :margin 0}
                       :aria-label (t :music/position)
                       :aria-valuetext (str (elapsed position-ms) " / " (elapsed duration-ms))
                       :disabled (or pending? failed? (not (pos? duration-ms)))
                       :on-change #(on-control {:op "seek" :position-ms (.. % -target -valueAsNumber)})}]
              [:span {:style {:font-size "0.8rem" :font-variant-numeric "tabular-nums"}}
               (str (elapsed position-ms) " / " (elapsed duration-ms))]])])])]))

(def ^:private mounted-panel
  (r/create-class
   {:display-name "MusicLibraryPanel"
    :component-did-mount (fn [this]
                           (let [[_ dispatch owner] (r/argv this)]
                             (dispatch [library/acquire-id owner])))
    :component-will-unmount (fn [this]
                              (let [[_ dispatch owner] (r/argv this)]
                                (dispatch [library/release-id owner])))
    :reagent-render (fn [_ _ props] (panel props))}))

(rf/reg-view ^{:rf/id ::view} music-view [{:keys [t]}]
  (r/with-let [owner (random-uuid)]
    (let [{:keys [status data]} @(subscribe library/query)
          {:keys [workspace-music-audius? workspace-radio-stations]} @(subscribe [native-sub/state-id])]
      [mounted-panel dispatch owner
       {:t t :state (assoc @(subscribe [::state]) :library-status status :tracks data)
        :audius? workspace-music-audius? :radio-stations workspace-radio-stations
        :on-load #(dispatch [library/refresh-id owner]) :on-control #(dispatch [::control %])
        :on-source #(dispatch [::select-source %]) :on-search #(dispatch [::search %])}])))

(def view (rf/view ::view))
