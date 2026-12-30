(ns com.zihao.my-agent-graphite-ui.composer.view
  (:require [clojure.string :as str]
            [com.zihao.agent-rf2-chat-surface.interface.composer :as composer]
            [com.zihao.my-agent-graphite-ui.shared-attrs :refer [recipe-attrs]]
            [com.zihao.my-agent-graphite-ui.composer.annotations :as annotations]
            [com.zihao.my-agent-graphite-ui.thread-peek.view :as peek]
            [com.zihao.re-frame-component.ui.token-input.interface :as input]
            [re-frame.core :as rf]
            [re-frame.views]
            [reagent.core :as r]))

(defn- icon [size & paths]
  (into [:svg {:width size :height size :viewBox "0 0 24 24" :fill "none"
               :stroke "currentColor" :stroke-width 2 :stroke-linecap "round"
               :stroke-linejoin "round" :aria-hidden true :focusable false}]
        paths))

(defn- button [recipe label attrs glyph]
  [:button (merge (recipe-attrs recipe) {:type "button" :title label :aria-label label} attrs)
   glyph])

(defn- attachments [t items remove!]
  [:div (recipe-attrs :composerAttachments :composerAttachmentsVisible)
   (for [{:keys [upload-id preview-url name]} items]
     ^{:key upload-id}
     [:div (recipe-attrs :composerAttachment)
      [:a {:href preview-url :target "_blank" :rel "noopener noreferrer"}
       [:img (assoc (recipe-attrs :composerAttachmentImage)
                    :src preview-url :alt name :loading "lazy")]]
      (button :composerAttachmentRemove (t :composer/remove-attachment)
              {:data-action "composer/remove-attachment" :data-upload-id upload-id
               :on-click #(remove! upload-id)} "×")
      [:span (recipe-attrs :composerAttachmentName) name]])])

(def ^:private codec
  #js {:format (fn [token] (composer/token-text (js->clj token :keywordize-keys true)))
       :parse (fn [text] #js [(str text)])})

(defn- draft [^js api]
  (composer/draft-from-js (.getValue api)))

(defn- checkpoint! [handle dispatch context thread-id]
  (when-let [api (:api @handle)]
    (dispatch [composer/checkpoint context thread-id (draft api)])))

(defn- dom-id [id {:keys [root-path thread-id]}]
  (cond
    thread-id (str id "-" (hash [root-path thread-id]))
    (seq root-path) (str id "-" (hash root-path))
    :else id))

(defn token-input [options]
  [input/token-input
   (-> options
       (update :attrs #(merge (recipe-attrs :composerTokenInput) %))
       (update :editor-attrs #(merge (recipe-attrs :composerEditor) %))
       (assoc :token-attrs (recipe-attrs :composerToken)
              :token-remove-attrs (recipe-attrs :composerTokenRemove)
              :remove-token-label (icon 12 [:path {:d "M18 6 6 18M6 6l12 12"}])
              :menu-attrs (recipe-attrs :composerMenu)
              :menu-content-attrs (recipe-attrs :composerMenuContent)
              :menu-list-attrs (recipe-attrs :composerMenuItem)))])

(defn body [t context dispatch state handle report picker]
  (let [{:keys [active-thread-id value-key draft-seed submit-shortcut can-upload?
                uploading-images? running? cancel-pending? submitting? annotation-drafts
                resume-request error]} state
        {:keys [completion-triggers sources]} (composer/suggestion-props state)
        send! (fn [e]
                (.preventDefault e)
                (when-let [^js api (:api @handle)]
                  (dispatch [composer/submit context
                             {:text (.getText api codec) :draft (draft api)}])))
        upload! (fn [files]
                  (when (and can-upload? (seq files))
                    (dispatch [composer/upload context {:files (vec files)}])))]
    [:div (assoc (recipe-attrs :composerBand)
                 :data-module "composer" :data-composer-root "true"
                 :data-active-thread-id active-thread-id
                 :data-state (cond error "error" submitting? "submitting" running? "running" :else "ready"))
     (when (seq annotation-drafts) [annotations/pending t annotation-drafts])
     [:div (recipe-attrs :composerShell)
      [:form (assoc (composer/reference-attrs handle state)
                    :on-submit send! :on-paste-capture #(composer/paste-reference! state handle %))
       [:input {:type "file" :hidden true :multiple true :disabled (not can-upload?)
                :id (dom-id "rf2-image-upload-input" context)
                :ref (fn [node] (reset! picker node) nil)
                :accept "image/png,image/jpeg,image/gif,image/webp"
                :on-change (fn [e]
                             (let [node (.-target e)]
                               (upload! (array-seq (.-files node)))
                               (set! (.-value node) "")))}]
       [:div (recipe-attrs :composerBox)
        ;; A reset starts a fresh undo stack. Ordinary edits never reseed the element.
        ^{:key (pr-str value-key)}
        [token-input
         {:initial-value draft-seed :value-key value-key :handle handle
          :submit-shortcut submit-shortcut :triggers completion-triggers :sources sources
          :editor-attrs {:id (dom-id "user-input" context) :data-composer-textarea "true"
                         :placeholder (t :composer/placeholder)}
          :menu-empty {:text (t :composer/no-matches)}
          :on-change (fn [value _] (reset! report [value-key (composer/has-content? value)]))
          :on-blur #(checkpoint! handle dispatch context active-thread-id)
          :on-paste (fn [e]
                      (upload! (filter #(str/starts-with? (.-type %) "image/")
                                       (some-> e .-clipboardData .-files array-seq))))}]
        (when (seq (:attachments state))
          [attachments t (:attachments state) #(dispatch [composer/remove-attachment context %])])
        [:div (recipe-attrs :composerToolbar)
         [:div (recipe-attrs :composerToolbarGroup)
          (when-let [info (:model-info state)] [composer/model-info t recipe-attrs (dom-id "composer-model-info" context) info])
          (button :composerIconButton (t :composer/attach)
                  {:data-action "composer/upload-images" :disabled (not can-upload?)
                   :data-state (if uploading-images? "uploading" "ready")
                   :aria-busy uploading-images? :on-click #(.click ^js @picker)}
                  (icon 18 [:rect {:x 3 :y 3 :width 18 :height 18 :rx 2}]
                        [:circle {:cx 8.5 :cy 8.5 :r 1.5}] [:path {:d "m21 15-5-5L5 21"}]))]
         [:div (recipe-attrs :composerToolbarGroup)
          (when (or running? cancel-pending?)
            (button :composerDangerButton (t :composer/stop)
                    {:data-action "composer/cancel" :disabled cancel-pending?
                     :on-click #(dispatch [composer/cancel context])}
                    (icon 15 [:rect {:x 6 :y 6 :width 12 :height 12 :rx 2
                                     :fill "currentColor" :stroke "none"}])))
          (button :composerPrimaryButton (t :composer/send)
                  {:data-action "composer/submit" :on-click send!
                   :disabled (not (composer/can-submit? state (composer/box-content @report state)))}
                  (icon 18 [:path {:d "m18 15-6-6-6 6"}]))]]]]
      (when-let [message (not-empty
                          (case error
                            :thread-required (t :composer/thread-required)
                            :runtime-unavailable (t :composer/runtime-unavailable)
                            :uploads-pending (t :composer/uploads-pending)
                            :command-failed (t :composer/command-failed)
                            :submit-outcome-unknown (t :composer/submit-outcome-unknown)
                            :no-active-thread (t :composer/no-active-thread)
                            :upload-failed (t :composer/upload-failed)
                            error))]
        [:div (assoc (recipe-attrs :composerError) :role "alert" :data-state "error") message])
      (when resume-request
        [:button {:type "button" :data-action "session/resume"
                  :on-click #(dispatch [composer/execute context resume-request])}
         (t :composer/resume)])]]))

(defn- thread-input [t context dispatch state]
  (r/with-let [handle (atom nil)
               report (r/atom nil)
               picker (atom nil)
               host (peek/host)]
    [:<> (body t context dispatch (assoc state :peek-host host) handle report picker)
     ((:layer host) {:on-dismiss (:on-dismiss host)})]
    (finally (checkpoint! handle dispatch context (:active-thread-id state)))))

(rf/reg-view* ::panel {:doc "My Agent thread composer"}
  (fn [{:keys [t root-path context on-open-thread]}]
    (let [context (or context (composer/context root-path))
          {:keys [active-thread-id] :as state} @(rf/subscribe [composer/state context])]
      (when-not (str/blank? active-thread-id)
        ^{:key (pr-str [(:root-path context) active-thread-id])}
        [thread-input t context (:dispatch (rf/capture-frame))
         (assoc state :on-open-thread on-open-thread
                :thread-peeks @(rf/subscribe [composer/peeks (:root-path context)]))]))))

(def panel (rf/view ::panel))
