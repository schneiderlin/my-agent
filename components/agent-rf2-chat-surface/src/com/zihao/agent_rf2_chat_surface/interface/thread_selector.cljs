(ns com.zihao.agent-rf2-chat-surface.interface.thread-selector
  (:require [com.zihao.agent-rf2-chat-surface.ui.thread-open :as thread-open]
            [com.zihao.agent-rf2-chat-surface.ui.thread-selector.event :as event]
            [com.zihao.agent-rf2-chat-surface.ui.thread-selector.model :as model]
            [com.zihao.agent-rf2-chat-surface.ui.thread-selector.sub :as sub]
            [com.zihao.re-frame-component.interface :as component]
            [com.zihao.re-frame-component.interface.controls :as control]))

(def state sub/render-model-id)
(def thread-label-attrs thread-open/tree-label-attrs)
(def rows-in-order model/rows-in-order)

(defn ordered-attention [states]
  (filter #(contains? states %) [:waiting-user :running :unread-completed :unread-failed]))

(def select-id event/select-id)
(def copy-id event/copy-id)
(def copy-reference-id event/copy-reference-id)
(def archive-id event/archive-id)
(def delete-requested-id event/delete-requested-id)
(def delete-cancelled-id event/delete-cancelled-id)
(def delete-confirmed-id event/delete-confirmed-id)
(def toggle-group-id event/toggle-group-id)
(def set-branch-expanded-id event/set-branch-expanded-id)
(def set-title-filter-id event/set-title-filter-id)
(def set-workdir-filter-id event/set-workdir-filter-id)
(def open-create-id event/open-create-id)
(def close-create-id event/close-create-id)
(def set-create-field-id event/set-create-field-id)
(def submit-create-id event/submit-create-id)
(def open-tag-editor-id event/open-tag-editor-id)
(def close-tag-editor-id event/close-tag-editor-id)
(def toggle-thread-tag-id event/toggle-thread-tag-id)
(def set-tag-draft-id event/set-tag-draft-id)
(def set-tag-color-id event/set-tag-color-id)
(def create-tag-id event/create-tag-id)
(def begin-tag-rename-id event/begin-tag-rename-id)
(def set-tag-rename-draft-id event/set-tag-rename-draft-id)
(def cancel-tag-rename-id event/cancel-tag-rename-id)
(def rename-tag-id event/rename-tag-id)
(def request-tag-delete-id event/request-tag-delete-id)
(def cancel-tag-delete-id event/cancel-tag-delete-id)
(def delete-tag-id event/delete-tag-id)
(def set-tag-filter-id event/set-tag-filter-id)
(def toggle-tag-filter-id event/toggle-tag-filter-id)

(def select-action model/select-action)
(def copy-id-action model/copy-id-action)
(def copy-reference-action model/copy-reference-action)
(def archive-action model/archive-action)

(defn archive-menu [{:keys [dispatch context copy archiving?]} id title total attrs panel-attrs]
  (let [label (if archiving? (:archiving copy) (:archive copy))
        trigger (assoc attrs :data-thread-id id :aria-label ((:archive-label copy) title))
        single! #(dispatch [archive-id context id])]
    (if (> (or total 1) 1)
      [component/submenu
       {:label label :disabled? archiving? :trigger-attrs trigger :panel-attrs panel-attrs
        :item-attrs (assoc attrs :data-thread-id id)
        :items [{:id "thread-selector/archive-tree" :label ((:archive-all copy) total)
                 :on-select #(dispatch [archive-id context id total])}
                {:id archive-action :label (:archive-only copy) :on-select single!}]}]
      [component/menu-item (assoc trigger :data-action archive-action :disabled archiving? :on-select single!) label])))

(def delete-action model/delete-action)
(def toggle-group-action model/toggle-group-action)
(def set-title-filter-action model/set-title-filter-action)
(def set-workdir-filter-action model/set-workdir-filter-action)
(def create-action model/create-action)

(defn create-button [attrs label request! content]
  [control/button (assoc attrs :title label :aria-label label :data-action create-action
                         :on-click (fn [_] (request!))) content])

(defn search-input [attrs value change!]
  [component/ime-safe-input (assoc attrs :type "text" :value (or value "")
                                  :data-action set-title-filter-action :on-value change!)])

(defn thread-selector
  "One controlled list or folder. The host supplies rows and optional branch controls.
   Opening the selected row again also calls on-select, so a drawer can close."
  [{:keys [threads query active-thread-id attrs expanded on-expand on-select render-row]}]
  (let [rows (if (seq query) (model/filter-threads threads query nil) threads)]
    (when (seq rows)
      (component/tree
       {:mode :single :value active-thread-id :current active-thread-id
        :expanded expanded :expand-on-press? false :on-expanded-change on-expand
        :on-value-change #(when % (on-select %))
        :on-action #(when (= % active-thread-id) (on-select %))
        :attrs attrs
        :children (mapv (fn [row]
                          (with-meta (render-row row) {:key (or (:id row) (get-in row [:thread :id]))})) rows)}))))

(def create-in-group-action model/create-in-group-action)
(def open-tag-editor-action model/open-tag-editor-action)
(def toggle-thread-tag-action model/toggle-thread-tag-action)
(def set-tag-draft-action model/set-tag-draft-action)
(def set-tag-color-action model/set-tag-color-action)
(def create-tag-action model/create-tag-action)
(def begin-tag-rename-action model/begin-tag-rename-action)
(def set-tag-rename-draft-action model/set-tag-rename-draft-action)
(def cancel-tag-rename-action model/cancel-tag-rename-action)
(def rename-tag-action model/rename-tag-action)
(def request-tag-delete-action model/request-tag-delete-action)
(def cancel-tag-delete-action model/cancel-tag-delete-action)
(def delete-tag-action model/delete-tag-action)
(def set-tag-filter-action model/set-tag-filter-action)
(def toggle-tag-filter-action model/toggle-tag-filter-action)
