(ns com.zihao.my-agent-minimal-ui.thread-title.view
  (:require
   [clojure.string :as str]
   [com.zihao.my-agent-minimal-ui.shared-attrs :as sx]
   [com.zihao.agent-rf2-chat-surface.interface.thread-title :as title]
   [com.zihao.re-frame-component.interface :as component]
   [com.zihao.my-agent-minimal-ui.timestamp :as timestamp]
   [com.zihao.my-agent-minimal-ui.icons :as icons]
   [re-frame.core :as rf]
   [com.zihao.agent-rf2-chat-surface.interface :as chat]
   [re-frame.views]))

(def id ::panel)

(defn- dispatch! [dispatch context id & args]
  (dispatch (apply chat/scoped-event id context args)))

(defn- attr-value
  [value]
  (cond
    (keyword? value) (name value)
    (nil? value) ""
    :else (str value)))

(defn- bool-attr
  [value]
  (str (boolean value)))

(defn- edit-keydown-handler
  [dispatch context thread-id dom-event]
  (let [key (.-key dom-event)]
    (when (or (= "Enter" key) (= "Escape" key))
      (.preventDefault dom-event)
      (dispatch! dispatch context title/submit-edit thread-id key))))

(defn- thread-title-edit-controls
  [{:keys [active-thread-id draft saving? error context root-path dispatch]}]
  (let [context (or context (chat/scope-context root-path))]
    [:div
     (sx/merge-ui-attrs
      {:class ["thread-title-edit-form" "thread-header-title-edit-form"]
       :data-state (if saving? "saving" "editing")}
      (sx/attrs "minimal-chat__edit-form" :folioEditForm))
     [component/ime-safe-input
      (sx/merge-ui-attrs
       {:class ["thread-title-input" "thread-header-title-input"]
        :type "text"
        :value (or draft "")
        :disabled (boolean saving?)
        :aria-label "Thread title"
        :auto-focus true
        :data-action title/set-draft-action
        :data-thread-id (attr-value active-thread-id)
        :data-saving (bool-attr saving?)
        :on-value #(dispatch! dispatch context title/set-draft %)
        :on-key-down #(edit-keydown-handler dispatch context active-thread-id %)}
       (sx/attrs "minimal-chat__title-input" :folioTitleInput))]
     [:button
      (sx/merge-ui-attrs
       {:class "thread-title-save-btn"
        :type "button"
        :title "Save thread title"
        :aria-label "Save thread title"
        :disabled (boolean saving?)
        :data-action title/submit-edit-action
        :data-thread-id (attr-value active-thread-id)
        :data-saving (bool-attr saving?)
        :on-click #(dispatch! dispatch context title/submit-edit active-thread-id)}
       (sx/attrs "minimal-chat__icon-button" :folioIconButton))
      (icons/icon :check {:size 15})]
     [:button
      (sx/merge-ui-attrs
       {:class "thread-title-cancel-btn"
        :type "button"
        :title "Cancel rename"
        :aria-label "Cancel rename"
        :disabled (boolean saving?)
        :data-action title/cancel-edit-action
        :data-thread-id (attr-value active-thread-id)
        :data-saving (bool-attr saving?)
        :on-click #(dispatch! dispatch context title/cancel-edit active-thread-id)}
       (sx/attrs "minimal-chat__icon-button" :folioIconButton))
      (icons/icon :x {:size 15})]
     (when (and error (not saving?))
       [:div
        (sx/merge-ui-attrs
         {:class "thread-title-edit-error"
          :role "alert"
          :data-state "error"}
         (sx/attrs "minimal-chat__error" :error))
        error])]))

(defn- thread-title-view
  [{:keys [active-thread-id title active-thread bot-avatar rename-supported? can-unarchive?
           unarchiving? copy context root-path dispatch]}]
  (let [context (or context (chat/scope-context root-path))]
    [:div (sx/merge-ui-attrs
           {:class "thread-header-title-view"}
           (sx/attrs "minimal-chat__title-view" :folioTitleView))
     (if bot-avatar
       [:img {:src bot-avatar :width 24 :height 24 :alt "" :style {:border-radius "50%"}}]
       (when (:hidden? active-thread) (icons/icon :bot {:size 22})))
     [:div (sx/merge-ui-attrs
            {:class "thread-header-title"}
            (sx/attrs "minimal-chat__title" :folioTitle))
      (or title (:untitled-thread copy) "Untitled thread")]
     (when rename-supported?
       [:button
        (sx/merge-ui-attrs
         {:class "thread-header-rename-btn"
          :type "button"
          :title "Rename thread"
          :aria-label "Rename thread"
          :data-action title/start-edit-action
          :data-thread-id (attr-value active-thread-id)
          :on-click #(dispatch! dispatch context title/start-edit active-thread-id
                                (or (:title active-thread) title ""))}
         (sx/attrs "minimal-chat__icon-button" :folioIconButton))
        (icons/icon :pencil {:size 15})])
     (when can-unarchive?
       [:button
        (sx/merge-ui-attrs
         {:class "thread-header-unarchive-btn"
          :type "button"
          :disabled unarchiving?
          :data-action title/unarchive-action
          :on-click #(dispatch! dispatch context title/unarchive active-thread-id)}
         (sx/attrs "minimal-chat__unarchive" :threadActionButton))
        (if unarchiving? (:unarchiving copy) (:unarchive copy))])]))

(defn- render-behavior-tags
  [tags]
  (when (seq tags)
    [:div (sx/merge-ui-attrs
           {:class "thread-behavior-chips"
            :aria-label "Active behaviors"}
           (sx/attrs "minimal-chat__behavior-list" :folioBehaviorList))
     [:span (sx/merge-ui-attrs
             {:class "thread-behavior-label"}
             (sx/attrs "minimal-chat__behavior-label" :folioBehaviorLabel))
      "Behaviors"]
     (doall
      (for [tag tags]
        ^{:key tag}
        [:span
         (sx/merge-ui-attrs
          {:class "thread-behavior-chip"
           :data-behavior-tag (attr-value tag)}
          (sx/attrs "minimal-chat__behavior-chip" :folioBehaviorChip))
         (str tag)]))]))

(def ^:private default-copy
  {:folder-label "Folder"
   :unarchive "Unarchive"
   :unarchiving "Unarchiving…"
   :updated-label #(str "Updated " %)
   :message-count-label #(str % " messages")})

(defn- meta-line
  [{:keys [updated-at message-count]} copy]
  (let [updated (timestamp/display updated-at)]
    (str/join " · "
              (cond-> []
                updated (conj ((:updated-label copy) updated))
                (some? message-count) (conj ((:message-count-label copy) message-count))))))

(defn render
  [{:keys [active-thread-id workdir-label behavior-tags editing? data-state dispatch
           copy updated-at message-count]
    :as render-model
    :or {dispatch rf/dispatch}}]
  (let [copy (merge default-copy copy)
        meta-text (meta-line {:updated-at updated-at :message-count message-count} copy)
        render-model (assoc render-model :dispatch dispatch :copy copy)]
    (into
     [:div
      (sx/merge-ui-attrs
       {:class ["thread-header" "rf2-thread-title"]
        :data-module "thread-title"
        :data-state data-state
        :data-active-thread-id (attr-value active-thread-id)}
       (sx/attrs "minimal-chat" :folioTitleRoot))]
     (if active-thread-id
       [[:div (sx/merge-ui-attrs
               {:class "thread-header-title-row"}
               (sx/attrs "minimal-chat__title-row" :folioTitleRow))
         (if editing?
           [thread-title-edit-controls render-model]
           [thread-title-view render-model])]
        [:div (sx/merge-ui-attrs
               {:class "thread-header-meta"}
               (sx/attrs "minimal-chat__meta" :folioMeta))
         (str/join " · "
                   (cond-> []
                     (seq meta-text) (conj meta-text)
                     (seq workdir-label) (conj (str (:folder-label copy) ": " workdir-label))))]
        (render-behavior-tags behavior-tags)]
       [[:div (sx/merge-ui-attrs
               {:class "thread-header-title"}
               (sx/attrs "minimal-chat__title" :folioTitle))
         "Conversation"]
        [:div (sx/merge-ui-attrs
               {:class "thread-header-meta"}
               (sx/attrs "minimal-chat__meta" :folioMeta))
         "Select a thread to begin"]]))))

(rf/reg-view* id
              (fn [{:keys [root-path t context bot-avatar]}]
                (let [context (or context (chat/scope-context root-path))
                      state @(rf/subscribe [title/state context])]
                  (render (merge state context
                                 {:context context :bot-avatar bot-avatar
                                  :dispatch (:dispatch (rf/capture-frame))
                                  :copy (when t
                                          {:untitled-thread (t :thread/untitled)
                                           :folder-label (t :folder/label)
                                           :updated-label #(t :thread/updated-timing %)
                                           :message-count-label #(t :thread/message-count %)
                                           :unarchive (t :thread/unarchive)
                                           :unarchiving (t :thread/unarchiving)})})))))

(def panel (rf/view id))
