(ns com.zihao.agent-rf2-chat-surface.interface.composer
  "Scoped RF2 queries, events and draft operations for chat inputs."
  (:require [clojure.string :as str]
            [com.zihao.agent-rf2-chat-surface.command :as command]
            [com.zihao.agent-rf2-chat-surface.scope :as scope]
            [com.zihao.agent-rf2-chat-surface.ui.composer.event :as event]
            [com.zihao.agent-rf2-chat-surface.ui.composer.model :as model]
            [com.zihao.agent-rf2-chat-surface.ui.conversation.sub :as conversation]
            [com.zihao.agent-rf2-chat-surface.ui.composer.sub :as sub]))

(def context scope/context)
(def state sub/render-model-id)
(def peeks ::conversation/peeks)
(def checkpoint event/checkpoint-draft-id)
(def submit event/submit-requested-id)
(def cancel event/cancel-requested-id)
(def upload event/upload-images-selected-id)
(def remove-attachment event/remove-attachment-requested-id)
(def execute command/execute-id)

(def can-submit? model/can-submit?)
(def has-content? model/has-content?)
(def box-content model/box-content)
(def token-text model/token-text)
(def draft-from-js model/draft-from-js)

(def usage-url "https://chatgpt.com/settings/usage")

(defn- anchor-model-info! [event]
  ;; The native auto popover owns dismissal and focus. Supply viewport anchors
  ;; also on WebViews without CSS anchor positioning.
  (let [button (.-currentTarget event)
        bounds (.getBoundingClientRect button)
        style (.-style (.-popoverTargetElement button))]
    (.setProperty style "--model-left" (str (.-left bounds) "px"))
    (.setProperty style "--model-top" (str (.-top bounds) "px"))))

(defn model-info [t recipe id {:keys [label provider email connection chatgpt-plan? problem]}]
  (let [warning (cond
                  (or (= problem :auth) (and chatgpt-plan? (= connection :unavailable))) (t :composer/reconnect)
                  (= problem :quota) (t :composer/quota))]
    [:<>
     [:button (assoc (recipe :composerModelTrigger)
                     :type "button" :popover-target id :title (t :composer/model-info)
                     :on-click anchor-model-info!)
      [:span (recipe :composerModelName) label] (if warning [:strong warning] [:span {:aria-hidden true} "ⓘ"])]
     [:div (assoc (recipe :composerModelPopover)
                  :id id :popover "auto" :role "region" :aria-label (t :composer/model-info))
      [:strong label]
      [:div (recipe :composerModelRow)
       [:span (or provider (t :composer/provider))]
       [:span (or warning (t (case connection :connected :common/connected :unavailable :composer/unavailable :composer/unknown)))]]
      (when email [:div (recipe :composerModelRow) email])
      (when chatgpt-plan?
        [:div (recipe :composerModelRow)
         (when (and (= :connected connection) (not= problem :auth)) [:span (t :composer/using-plan)])
         [:a {:href usage-url :target "_blank" :rel "noopener noreferrer"} [:strong (t :providers/usage)]]])]]))

(def ^:private codec
  #js {:format (fn [token] (token-text (js->clj token :keywordize-keys true)))
       :parse (fn [text] #js [(str text)])})

(defn input-actions [handle context dispatch {:keys [can-upload? allow-video?]}]
  (let [upload! (fn [files]
                  (when (and can-upload? (seq files))
                    (dispatch [upload context {:files (vec files)}])))]
    {:accept (if allow-video? "image/*,video/*" "image/png,image/jpeg,image/gif,image/webp")
     :upload! upload!
     :paste! (fn [e]
               (upload! (filter #(or (str/starts-with? (.-type %) "image/")
                                     (and allow-video? (str/starts-with? (.-type %) "video/")))
                                (some-> e .-clipboardData .-files array-seq))))
     :submit! (fn []
                (when-let [^js api (:api @handle)]
                  (dispatch [submit context {:text (.getText api codec)
                                             :draft (draft-from-js (.getValue api))}])))}))

(defn reference-attrs [handle {:keys [on-open-thread thread-peeks peek-host]}]
  ;; Tokens are cloned from an inert template. Resolve their editor identity,
  ;; not the visible title, which can belong to more than one Thread.
  (letfn [(token [event]
            (some-> (.-target event) (.closest "[data-token-type=thread][data-token-id]")))
          (address [node]
            (let [id (.getAttribute node "data-token-id")]
              (some #(when (= id (.-id %)) (.-value %)) (.getValue ^js (:api @handle)))))]
    {:on-pointer-over (fn [e]
                        (when-let [node (token e)]
                          (when-let [snapshot (get thread-peeks (address node))]
                            ((:on-enter peek-host) snapshot node))))
     :on-pointer-out (fn [e] (when (token e) ((:on-leave peek-host))))
     :on-click-capture (fn [e]
                         (when-let [node (token e)]
                           (when (and on-open-thread (not (.closest (.-target e) "ui-token-input-token-remove")))
                             (when-let [thread (address node)]
                               ((:on-dismiss peek-host))
                               (on-open-thread {:thread thread})))))}))

(defn- insert-thread [^js item _context]
  ;; The menu distinguishes duplicate titles by handle; only the title goes
  ;; on the chip. Never copy the UUID search keyword into the draft.
  (.-token item))

(defn suggestion-props [state]
  (update (model/suggestion-props state) :completion-triggers
          #(mapv (fn [trigger]
                   (cond-> trigger
                     (= :thread (:source trigger)) (assoc :insert insert-thread))) %)))

(defn paste-reference! [state handle e]
  ;; Capture before the editor handles plain text. Leave ordinary text, token
  ;; input's own rich clipboard format and image pastes to their normal paths.
  (when-let [data (.-clipboardData e)]
    (when (and (zero? (.-length (.-files data)))
               (empty? (.getData data "text/html")))
      (when-let [token (model/pasted-reference (:thread-items state) (.getData data "text/plain"))]
        (when-let [^js api (:api @handle)]
          (.preventDefault e)
          (.stopPropagation e)
          (.insert api (clj->js token) #js {:reason "paste" :event (.-nativeEvent e)}))))))
