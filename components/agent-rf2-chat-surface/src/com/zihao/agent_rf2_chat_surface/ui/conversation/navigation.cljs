(ns com.zihao.agent-rf2-chat-surface.ui.conversation.navigation
  (:require [clojure.string :as str]
            [com.zihao.agent-rf2-chat-surface.session.model :as session]
            [com.zihao.re-frame-runtime.interface.flow :as runtime]
            [com.zihao.agent-rf2-chat-surface.ui.thread-open :as thread-open]
            [com.zihao.agent-session-state.interface.chat :as chat]
            [re-frame.core :as rf]
            [reagent.core :as r]))

(rf/reg-event
 ::open-page
 (fn [{:keys [db]} [_ owner id before]]
   (when-let [url (get-in db [:rf2/host :flow-url])]
     {:fx [[:dispatch [runtime/acquire-id {:key (session/message-index-key id before)
                                          :owner owner :url url}]]]})))

(rf/reg-sub
 ::page
 (fn [db [_ id before]]
   (session/resource db (session/message-index-key id before))))

(defn- visible-rows [node]
  (let [bounds (.getBoundingClientRect node)]
    (into #{}
          (keep (fn [row]
                  (let [box (.getBoundingClientRect row)]
                    (when (and (< (.-top box) (.-bottom bounds)) (> (.-bottom box) (.-top bounds)))
                      (.getAttribute row "data-row-id")))))
          (array-seq (.querySelectorAll node "[data-item-type=user][data-row-id]")))))

(defn- clipped-reply [node threshold]
  ;; Measure the span of the reply, including gaps between its bodies. The
  ;; first mounted body may be a continuation in a virtual window.
  (let [top (+ (.-top (.getBoundingClientRect node)) (.-clientTop node))
        height (.-clientHeight node)
        start-id #(.getAttribute % "data-reply-body")]
    (some (fn [bodies]
            (let [body (first bodies)
                  id (start-id body)
                  row (.closest body "[data-row-id], [data-step-id]")
                  mounted? (and row (= id (or (.getAttribute row "data-row-id")
                                              (.getAttribute row "data-step-id"))))
                  y (.-top (.getBoundingClientRect body))
                  end (.-bottom (.getBoundingClientRect (last bodies)))]
              (when (and (> end top) (< y (+ top height))
                         (or (not mounted?) (and (< y (- top threshold)) (> (- end y) height))))
                {:id id :body (when mounted? body)})))
          (partition-by start-id (array-seq (.querySelectorAll node "[data-reply-body]"))))))

(defn- jump-to-reply! [state {:keys [id body] :as reply} threshold jump!]
  (let [{:keys [node queue!]} @state]
    (when (and node reply (= reply (clipped-reply node threshold)))
      (swap! state assoc :following? false)
      (if body
        (let [offset (- (.-top (.getBoundingClientRect body))
                        (.-top (.getBoundingClientRect node)) (.-clientTop node))]
          (set! (.-scrollTop node) (- (+ (.-scrollTop node) offset) 8))
          (swap! state assoc :last-scroll-top (.-scrollTop node))
          (queue!))
        (jump! id)))))

(defn- time-label [formatter now time]
  (let [seconds (max 0 (quot (- now time) 1000))
        [scale unit] (cond (< seconds 60) [1 "second"]
                           (< seconds 3600) [60 "minute"]
                           (< seconds 86400) [3600 "hour"]
                           :else [86400 "day"])]
    (.format formatter (- (quot seconds scale)) unit)))

(defn- entry-row [{:keys [row-id preview time source image?]} visible
                  {:keys [t thread-peeks on-open-thread on-thread-peek on-thread-peek-leave on-jump-to-message]}
                  formatter now dismiss!]
  (let [label (if (str/blank? preview) (t (if image? :conversation/image-message :common/unavailable)) preview)
        sender (:thread source)
        snapshot (get thread-peeks sender)]
    [:div.message-index-row {:key row-id :data-visible (str (contains? visible row-id))}
     (when sender
       (thread-open/reference
        {:thread sender
         :attrs (cond-> {:data-author "agent"}
                  (and snapshot on-thread-peek)
                  (assoc :on-pointer-enter #(on-thread-peek snapshot (.-currentTarget %))
                         :on-pointer-leave (fn [_] (on-thread-peek-leave))))}
        source (when (and snapshot on-open-thread)
                 (fn [address] (dismiss!) (on-open-thread address)))))
     [:button {:type "button" :data-message-target row-id :title label
               :on-click #(do (dismiss!) (on-jump-to-message row-id))}
      (when-not sender [:small {:data-author "human"} (t :conversation/me)])
      [:span label]
      (when time [:time {:title (.toLocaleString (js/Date. time))} (time-label formatter now time)])]]))

(defn- local-page [items]
  {:data {:entries (into [] (keep (fn [{:keys [id type content images source]}]
                                    (when (and id (= :user type))
                                      {:row-id id :preview content :image? (boolean (seq images))
                                       :source (chat/index-source source)}))) items)}})

(rf/reg-view* ::menu
 (fn [{:keys [active-thread-id session-key items t locale] :as model} visible dismiss! mine?]
   (let [dispatch (:dispatch (rf/capture-frame))
         remote? (= :agent/chat (second session-key))]
     (r/with-let [owner (random-uuid)
                  history (r/atom {:newer []})
                  request! #(dispatch [::open-page owner active-thread-id %])
                  _ (when remote? (request! nil))
                  list-node (atom nil)
                  placed (atom nil)
                  formatter (js/Intl.RelativeTimeFormat. (name (or locale :en)) #js {:style "narrow"})
                  now (r/atom (js/Date.now))
                  timer (js/setInterval #(reset! now (js/Date.now)) 30000)]
       (let [{:keys [cursor newer]} @history
             {:keys [data status]} (cond
                                     remote? @(rf/subscribe [::page active-thread-id cursor])
                                     session-key (local-page (session/items active-thread-id @(rf/subscribe [::session session-key])))
                                     :else (local-page items))
             entries (concat (:entries data) newer)
             shown (if @mine? (remove :source entries) entries)
             before (when (:before? data) (:row-id (first (:entries data))))
             earlier! (fn []
                        (when (and before (= cursor (:cursor @history)))
                          ;; Freeze the newer page at its boundary so incoming messages
                          ;; cannot push a row out between two pages while reading.
                          (reset! history {:cursor before :newer (vec entries)})
                          (dispatch [runtime/release-owner-id owner])
                          (request! before)))]
         (when (and data (not= @placed (or cursor :tail)))
           (let [first-page? (nil? @placed)
                 old-height (some-> @list-node .-scrollHeight)]
             (reset! placed (or cursor :tail))
             (r/after-render
              (fn []
                (when-let [node @list-node]
                  (if first-page?
                    (if-let [row (.querySelector node "[data-visible=true]")]
                      (set! (.-scrollTop node) (- (.-offsetTop row) (/ (.-clientHeight node) 2)))
                      (set! (.-scrollTop node) (if (and before (seq visible)) 0 (.-scrollHeight node))))
                    (set! (.-scrollTop node) (+ (.-scrollTop node) (- (.-scrollHeight node) old-height)))))))))
         (into [:div.message-index {:ref #(reset! list-node %) :role "group" :aria-label (t :conversation/message-index)
                                    :on-scroll #(when (<= (.. % -currentTarget -scrollTop) 8) (earlier!))}
                [:label [:input {:type "checkbox" :checked @mine?
                                 :on-change #(do (reset! placed nil) (swap! mine? not))}]
                 (t :conversation/only-mine)]
                (cond
                  (= status :error) [:div {:role "alert"} (t :conversation/index-error)]
                  (nil? data) [:div {:role "status"} (t :common/loading)]
                  before [:button {:type "button" :on-click earlier!} (t :conversation/earlier-messages)]
                  (empty? shown) [:div {:role "status"} (t (if @mine? :conversation/no-mine :conversation/no-messages))])]
               (map #(entry-row % visible model formatter @now dismiss!)) shown))
       (finally
         (js/clearInterval timer)
         (when-let [leave! (:on-thread-peek-leave model)] (leave!))
         (when remote? (dispatch [runtime/release-owner-id owner])))))))

(rf/reg-sub ::session (fn [db [_ key]] (session/data db key)))

(def menu (rf/view ::menu))

(defn controls [{:keys [t] :as model} state threshold]
  (r/with-let [root (atom nil)
               open? (r/atom false)
               mine? (r/atom false)
               away? (r/atom false)
               reply (r/atom nil)
               visible (r/atom #{})
               measure! (fn []
                          (when-let [node (:node @state)]
                            (let [target (clipped-reply node threshold)]
                              (when (not= target @reply) (reset! reply target)))
                            (let [away (> (- (.-scrollHeight node) (.-clientHeight node) (.-scrollTop node)) threshold)]
                              (when (not= away @away?) (reset! away? away)))
                            (when @open? (reset! visible (visible-rows node)))))
               dismiss! #(reset! open? false)
               outside! #(when (and @open? (not (.contains @root (.-target %)))) (dismiss!))
               escape! (fn [e]
                         (when (and @open? (= "Escape" (.-key e)))
                           (.preventDefault e)
                           (.stopPropagation e)
                           (dismiss!)
                           (.focus (.querySelector @root "[data-action='conversation/messages']"))))
               _ (do (swap! state assoc :measure-navigation! measure!)
                     (.addEventListener js/document "pointerdown" outside! true)
                     (.addEventListener js/document "keydown" escape! true))]
    [:div.message-navigation {:ref #(reset! root %)}
     (when (and @reply (not @open?))
       [:div.reply-start
        [:button {:type "button" :data-action "conversation/reply-start"
                  :on-click #(jump-to-reply! state @reply threshold (:on-jump-to-message model))}
         [:span {:aria-hidden true} "↑"] (t :conversation/reply-start)]])
     [:div.message-controls
      [:button {:type "button" :aria-label (t :conversation/message-index) :aria-expanded @open?
                :data-action "conversation/messages" :on-click #(do (swap! open? not) (measure!))}
       [:svg {:viewBox "0 0 24 24" :aria-hidden true} [:path {:d "M8 5h13M8 12h13M8 19h13M3 5h.3M3 12h.3M3 19h.3"}]]]
      (when @away?
        [:button {:type "button" :aria-label (t :conversation/jump-to-bottom)
                  :data-action "conversation/bottom"
                  :on-click #(do (dismiss!)
                                 (swap! state assoc :following? true)
                                 ((:queue! @state)))}
         [:svg {:viewBox "0 0 24 24" :aria-hidden true} [:path {:d "M12 3v17m-7-7 7 7 7-7"}]]])]
     (when @open?
       ^{:key (:active-thread-id model)} [menu model @visible dismiss! mine?])]
    (finally
      (swap! state dissoc :measure-navigation!)
      (.removeEventListener js/document "pointerdown" outside! true)
      (.removeEventListener js/document "keydown" escape! true))))
