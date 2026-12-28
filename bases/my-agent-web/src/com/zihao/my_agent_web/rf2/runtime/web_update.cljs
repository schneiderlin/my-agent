(ns com.zihao.my-agent-web.rf2.runtime.web-update
  "Only a devctl Tailnet shell carries the version meta tag."
  (:require [com.zihao.my-agent-web.rf2.i18n :as i18n]
            [com.zihao.my-agent-web.rf2.ui.learning-machine.model :as learning]
            [com.zihao.re-frame-component.interface.controls :as controls]
            [re-frame.core :as rf]))

(def version (when (exists? js/document)
               (some-> (.querySelector js/document "meta[name=web-version]") .-content)))
(def available-id ::available)

(defn- editing? [db]
  ;; The token input owns live text until blur. Check its DOM as well as the
  ;; checkpoints and attachments in every thread, including hidden panes.
  (or (.matches (.-activeElement js/document) "input,textarea,[contenteditable=true],ui-token-input-editor")
      (some #(seq (.-textContent %)) (array-seq (.querySelectorAll js/document "ui-token-input-editor,[contenteditable=true]")))
      (some #(not= (.-value %) (.-defaultValue %)) (array-seq (.querySelectorAll js/document "textarea,input:not([type=hidden])")))
      (some (fn [{:keys [draft attachments submit-pending?]}]
              (or submit-pending? (seq attachments) (some #(or (map? %) (seq %)) draft)))
            (vals (get-in db [:ui :composer :threads])))
      (some (fn [id]
              (let [state (learning/derived-state db id)]
                (or (:waiting? (learning/state-flags state))
                    ;; A background thread may have released its live session.
                    (and (nil? (:question state))
                         (seq (get-in db (conj (learning/local-path db id) :interactions)))))))
            (keep identity (conj (keys (get-in db [:ui :learning-machine :by-thread])) (:active-thread-id db))))))

(rf/reg-event
 available-id
 (fn [{:keys [db]} [_ latest auto?]]
   (when (and version (string? latest) (re-matches #"[a-f0-9]{24}" latest)
              (not= :web/updating (::status db)))
     (let [changed? (not= latest version)]
       {:db (assoc db ::status (when changed? :web/update))
        :fx (when (and changed? auto? (not (.-hidden js/document)) (not (editing? db)))
              [[:dispatch [::prepare]]])}))))

(defn- checked [response]
  (if (.-ok response) response (throw (js/Error. "Web update unavailable"))))

(rf/reg-fx
 ::download
 {:doc "Warm the ordinary HTTP cache before leaving a working page on a slow link."}
 (fn [_ confirmation]
   (let [{:keys [dispatch]} (rf/capture-frame)]
     (-> (js/fetch (.-href js/location) #js {:cache "no-store"})
         (.then #(.text (checked %)))
         (.then (fn [html]
                  (let [urls (map second (re-seq #"(?:href|src)=\"(/_web/[a-f0-9]{24}\.(?:js|css))\"" html))]
                    (when-not (seq urls) (throw (js/Error. "No release assets")))
                    (js/Promise.all
                     (into-array (map #(-> (js/fetch %) (.then (fn [r] (.arrayBuffer (checked r))))) urls))))))
         (.then #(dispatch [::ready confirmation]))
         (.catch #(dispatch [::failed]))))))

(rf/reg-event ::prepare
 (fn [{:keys [db]} [_ confirmation]]
   (when (and version (not= :web/updating (::status db)))
     {:db (assoc db ::status :web/updating) :fx [[::download confirmation]]})))

(rf/reg-event ::failed (fn [{:keys [db]} _] {:db (assoc db ::status :web/retry)}))

(rf/reg-fx ::reload {:doc "A draft may only be discarded with explicit consent."}
 (fn [_ confirmation]
   (when (and (not (.-hidden js/document)) (or (nil? confirmation) (js/confirm confirmation)))
     (.reload js/location))))

(rf/reg-event ::ready
 (fn [{:keys [db]} [_ confirmation]]
   (let [busy? (editing? db)]
     {:db (assoc db ::status :web/update)
      :fx (when (or (not busy?) confirmation) [[::reload (when busy? confirmation)]])})))

(defn listen! [dispatch]
  (when version
    (let [check (fn []
                  (when-not (.-hidden js/document)
                    (-> (js/fetch "/_web/version" #js {:cache "no-store"})
                        (.then #(.text (checked %)))
                        (.then #(dispatch [available-id % true]))
                        (.catch (constantly nil)))))]
      (.addEventListener js/document "visibilitychange" check)
      #(.removeEventListener js/document "visibilitychange" check))))

(rf/reg-sub ::status (fn [db _] (::status db)))
(rf/reg-event ::dismiss (fn [{:keys [db]} _] {:db (dissoc db ::status)}))

(rf/reg-view ^{:rf/id ::notice} notice
  "Foreground updates wait for the reader to choose when to switch."
  [{:keys [preview]}]
  (when-let [status (or preview @(subscribe [::status]))]
    (let [t (i18n/translator @(subscribe (i18n/locale-query)))
          downloading? (= status :web/updating)
          button {:background "transparent" :color "white" :border 0 :min-height 44
                  :padding "8px 16px" :cursor "pointer" :font "500 14px system-ui"}]
      [:div {:role "status" :style {:position "fixed" :z-index 1000 :left "50%" :transform "translateX(-50%)"
                                    :top "calc(env(safe-area-inset-top, 0px) + 6px)" :display "flex"
                                    :background "#253642" :border-radius 24 :box-shadow "0 3px 12px #0002"
                                    :width "max-content" :max-width "94vw" :align-items "center"}}
       [controls/button {:data-action "web/update" :disabled downloading? :style button
                         :on-click #(dispatch [::prepare (t :web/discard)])}
        (t status)]
       (when-not downloading?
         [controls/button {:aria-label (t :common/close) :on-click #(dispatch [::dismiss])
                           :style (assoc button :min-width 44 :padding 0 :font-size 20
                                         :border-left "1px solid #ffffff30")} "×"])])))
