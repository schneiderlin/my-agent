(ns com.zihao.my-agent-minimal-ui.thread-selector.view
  (:require [clojure.string :as str]
            [com.zihao.my-agent-minimal-ui.icons :as icons]
            [com.zihao.re-frame-component.interface :as component]
            [com.zihao.agent-rf2-chat-surface.interface.thread-selector :as selector]
            [com.zihao.agent-rf2-chat-surface.interface.thread-title :as title]
            [re-frame.views]
            [com.zihao.my-agent-minimal-ui.shared-attrs :as sx]
            [re-frame.core :as rf]
            [com.zihao.agent-rf2-chat-surface.interface :as chat]
            [com.zihao.my-agent-minimal-ui.thread-peek.view :as peek]
            [com.zihao.my-agent-minimal-ui.thread-attention.view :as attention-view]
            [com.zihao.my-agent-minimal-ui.timestamp :as timestamp]
            [reagent.core :as r]))
(def id ::panel)

(defn- workdir-label [workdir untitled-folder]
  (or (:name workdir) (:path workdir) (:id workdir) untitled-folder))

(def ^:private default-copy
  {:threads "Threads"
   :folder-label "Folder"
   :select-folder "Select a folder"
   :untitled-folder "Untitled folder"
   :all-folders "All folders"
   :filter-by-folder "Filter threads by folder"
   :no-folder "No folder"
   :untitled-thread "Untitled thread"
   :actions-label #(str "Actions for " %)
   :copy-id-label #(str "Copy " % " ID")
   :copy-id "Copy thread ID"
   :copy-reference-label #(str "Copy reference to " %)
   :copy-reference "Copy reference"
   :copied "Copied"
   :generate-title "Regenerate title"
   :generating-title "Generating…"
   :title-generation-unavailable "Title generation is unavailable for this thread's model."
   :title-generation-failed "Could not generate a title. Try again."
   :archive-label #(str "Archive " %)
   :archive "Archive thread"
   :archive-all #(str "Archive all " % " threads")
   :archive-only "This thread only"
   :archiving "Archiving…"
   :delete-label #(str "Delete " %)
   :delete-thread "Delete thread"
   :delete-title "Delete thread?"
   :delete-message #(str "Delete \"" % "\"? This cannot be undone.")
   :delete "Delete"
   :deleting "Deleting…"
   :cancel "Cancel"
   :new-in-folder-label #(str "New thread in " %)
   :new-conversation "New conversation"
   :model-label "Model"
   :runner-label "Runner"
   :select-model "Select model"
   :create "Create"
   :creating "Creating…"
   :count-label #(str %1 " shown / " %2 " total")
   :message-count #(str % " msgs")
   :new "New"
   :filter-title "Filter by title"
   :filter-title-label "Filter threads by title"
   :empty-title "No threads yet"
   :empty-hint "Start a new conversation"
   :preview-timing #(str "Created " %1 " · Updated " %2)
   :status-active "Agent working"
   :status-unread "Unread"
   :status-waiting-user "Waiting for you"
   :status-failed "Failed"
   :status-idle "Idle"})

(defn- status-label [copy status]
  (get copy (keyword (str "status-" (name status))) (:status-idle copy)))

(defn- indicators [mobile? copy states inherited]
  (for [state (selector/ordered-attention states)]
    ^{:key state} [attention-view/indicator mobile? copy state (contains? inherited state)]))

(defn- invoke! [dispatch callback value]
  (cond
    (fn? callback) (callback value)
    (vector? callback) (dispatch (conj callback value))))

(defn- invoke-without-value! [dispatch callback]
  (cond
    (fn? callback) (callback)
    (vector? callback) (dispatch callback)))

;; ---------------------------------------------------------------------------
;; Tags. Chips are display-only on the row; the editor is the account's whole
;; vocabulary, so adding, removing, renaming and deleting are one component.

(def ^:private default-tag-copy
  {:tags "Tags"
   :tags-empty "No tags yet"
   :remove-tag-label #(str "Remove " %)
   :edit-tags "Edit tags"
   :done-tags "Done"
   :add-tag "Add tag"
   :new-tag "New tag"
   :new-tag-placeholder "Name a new tag"
   :create-tag "Create"
   :creating-tag "Creating…"
   :filter-by-tag "Filter by tags"
   :filter-tags "Tags"
   :clear-tag-filter "Clear"
   :no-tag-match "No thread carries every selected tag"
   :rename-tag "Rename"
   :delete-tag "Delete"
   :delete-tag-question #(str "Delete \"" % "\" from every thread?")
   :confirm-delete "Delete"
   :cancel-delete "Cancel"
   :color-label "Color"
   :color-name #(str/capitalize (name %))
   :tag-error-label "Tag update failed"
   :tag-limit-note "Up to 20 tags per thread"})

(defn- tag-chip
  [{:keys [tag copy on-remove remove-label]}]
  (when-let [color (when tag (or (:color tag) "gray"))]
    [:span (sx/merge-ui-attrs
            {:data-tag-id (:id tag) :data-color (:color tag) :title (:name tag)}
            (sx/attrs "minimal-chat__tag-chip" :threadTag)
            (sx/attrs (str "minimal-chat__tag-chip-" color)
                      (case color
                        "gray" :threadTagGray
                        "red" :threadTagRed
                        "orange" :threadTagOrange
                        "green" :threadTagGreen
                        "blue" :threadTagBlue
                        "purple" :threadTagPurple
                        nil)))
     [:span (sx/attrs "minimal-chat__tag-chip-label" :threadTagLabel) (:name tag)]
     (when on-remove
       [:button (sx/merge-ui-attrs
                 {:type "button"
                  :aria-label ((or remove-label (:remove-tag-label copy)
                                   #(str "Remove " %))
                               (:name tag))
                  :data-action selector/toggle-thread-tag-action
                  :data-tag-id (:id tag)
                  :on-click on-remove}
                 (sx/attrs "minimal-chat__tag-chip-remove" :threadTagRemove))
        "×"])]))

(defn- tag-list
  "Up to `limit` chips, with a remainder count so a busy row keeps its height."
  [{:keys [tags copy limit on-toggle thread-id]}]
  (let [tags (vec (or tags []))
        limit (or limit 3)
        shown (take limit tags)
        rest-count (- (count tags) (count shown))]
    [:span (sx/attrs "minimal-chat__tag-list" :threadTagList)
     (for [tag shown]
       ^{:key (:id tag)}
       [tag-chip {:tag tag
                  :copy copy
                  :on-remove (when on-toggle #(on-toggle thread-id (:id tag)))}])
     (when (pos? rest-count)
       [:span (sx/merge-ui-attrs {:data-role "tag-overflow"}
                                 (sx/attrs "minimal-chat__tag-overflow" :threadTagOverflow))
        (str "+" rest-count)])]))

(defn- tag-editor-panel
  "The account's vocabulary as a checklist for one Thread. Every write is one
   membership command or one vocabulary command, so there is no partial state
   to reconcile here."
  [{:keys [editor catalogue colors copy dispatch context]}]
  (let [copy (merge default-tag-copy copy)
        {:keys [thread-id draft color renaming confirming-delete pending? error]} editor
        renaming-id (:tag-id renaming)
        ready? (not pending?)]
    [:div (sx/merge-ui-attrs
           {:data-region "tag-editor"
            :data-thread-id thread-id
            :data-state (if pending? "pending" "idle")}
           (sx/attrs "minimal-chat__tag-editor" :threadTagEditor))
     (when error
       [:p (sx/merge-ui-attrs {:role "alert"}
                              (sx/attrs "minimal-chat__tag-error" :threadTagError))
        (:tag-error-label copy) ": " error])
     (if (seq catalogue)
       [:ul (sx/attrs "minimal-chat__tag-editor-list" :threadTagEditorList)
        (for [tag catalogue
              :let [on-thread? (some #{(:id tag)} (map :id (:current-tags editor)))
                    confirm? (= (:id tag) confirming-delete)]]
          ^{:key (:id tag)}
          [:li (sx/merge-ui-attrs
                {:data-tag-id (:id tag)
                 :data-selected (str (boolean on-thread?))
                 :data-color (:color tag)}
                (sx/attrs "minimal-chat__tag-editor-row" :threadTagEditorRow)
                (when on-thread? (sx/attrs "minimal-chat__tag-editor-row-selected" :threadTagEditorRowSelected)))
           (cond
             confirm?
             [:span (sx/attrs "minimal-chat__tag-editor-confirm" :threadTagEditorConfirm)
              [:span ((:delete-tag-question copy) (:name tag))]
              [:button (sx/merge-ui-attrs
                        {:type "button" :disabled (not ready?)
                         :data-action selector/delete-tag-action
                         :data-tag-id (:id tag)
                         :on-click #(dispatch [selector/delete-tag-id context (:id tag)])}
                        (sx/attrs "minimal-chat__tag-editor-confirm-delete" :threadTagEditorConfirmDelete))
               (:confirm-delete copy)]
              [:button (sx/merge-ui-attrs
                        {:type "button"
                         :data-action selector/cancel-tag-delete-action
                         :on-click #(dispatch [selector/cancel-tag-delete-id context])}
                        (sx/attrs "minimal-chat__tag-editor-confirm-cancel" :threadTagEditorConfirmCancel))
               (:cancel-delete copy)]]

             (= renaming-id (:id tag))
             [:span (sx/attrs "minimal-chat__tag-editor-rename" :threadTagEditorRename)
              [component/ime-safe-input
               (sx/merge-ui-attrs
                {:type "text"
                 :value (:draft renaming)
                 :aria-label (:rename-tag copy)
                 :auto-focus true
                 :data-action selector/set-tag-rename-draft-action
                 :on-value #(dispatch [selector/set-tag-rename-draft-id context %])}
                (sx/attrs "minimal-chat__tag-editor-input" :threadTagEditorInput))]
              [:button (sx/merge-ui-attrs
                        {:type "button" :disabled (not ready?)
                         :data-action selector/rename-tag-action
                         :on-click #(dispatch [selector/rename-tag-id context])}
                        (sx/attrs "minimal-chat__tag-editor-save" :threadTagEditorSave))
               (:rename-tag copy)]
              [:button (sx/merge-ui-attrs
                        {:type "button"
                         :data-action selector/cancel-tag-rename-action
                         :on-click #(dispatch [selector/cancel-tag-rename-id context])}
                        (sx/attrs "minimal-chat__tag-editor-cancel" :threadTagEditorCancel))
               (:cancel-delete copy)]]

             :else
             [:<>
              ;; One target: the box plus the name inside one button. The chip
              ;; markup is the label, not a separate control, so a narrow
              ;; checkbox cannot clip the name it belongs to.
              [:button (sx/merge-ui-attrs
                        {:type "button"
                         :role "checkbox"
                         :aria-checked (str (boolean on-thread?))
                         :disabled (not ready?)
                         :data-action selector/toggle-thread-tag-action
                         :data-tag-id (:id tag)
                         :on-click #(dispatch [selector/toggle-thread-tag-id context
                                               thread-id (:id tag)])}
                        (sx/attrs "minimal-chat__tag-editor-toggle" :threadTagEditorToggle))
               [:span (sx/merge-ui-attrs
                       (sx/attrs "minimal-chat__tag-editor-toggle-box" :threadTagEditorToggleBox)
                       ;; One state class at a time: the box owns the shape and
                       ;; the state owns the paint, so no two rules compete.
                       (if on-thread?
                         (sx/attrs "minimal-chat__tag-editor-toggle-on" :threadTagEditorToggleOn)
                         (sx/attrs "minimal-chat__tag-editor-toggle-off" :threadTagEditorToggleOff)))]
               [tag-chip {:tag tag :copy copy}]]
              [:span (sx/attrs "minimal-chat__tag-editor-actions" :threadTagEditorActions)
               [:button (sx/merge-ui-attrs
                         {:type "button"
                          :aria-label (str (:rename-tag copy) " " (:name tag))
                          :data-action selector/begin-tag-rename-action
                          :data-tag-id (:id tag)
                          :on-click #(dispatch [selector/begin-tag-rename-id context (:id tag)])}
                         (sx/attrs "minimal-chat__tag-editor-action" :threadTagEditorAction))
                (:rename-tag copy)]
               [:button (sx/merge-ui-attrs
                         {:type "button"
                          :aria-label (str (:delete-tag copy) " " (:name tag))
                          :data-action selector/request-tag-delete-action
                          :data-tag-id (:id tag)
                          :on-click #(dispatch [selector/request-tag-delete-id context (:id tag)])}
                         (sx/attrs "minimal-chat__tag-editor-action" :threadTagEditorAction))
                (:delete-tag copy)]]])])]
       [:p (sx/attrs "minimal-chat__tag-editor-empty" :threadTagEditorEmpty) (:tags-empty copy)])
     [:form (sx/merge-ui-attrs
             {:on-submit (fn [dom-event]
                           (.preventDefault dom-event)
                           (dispatch [selector/create-tag-id context]))}
             (sx/attrs "minimal-chat__tag-create" :threadTagCreate))
      [:div (sx/attrs "minimal-chat__tag-create-row" :threadTagCreateRow)
       [component/ime-safe-input
        (sx/merge-ui-attrs
         {:type "text"
          :value (or draft "")
          :placeholder (:new-tag-placeholder copy)
          :aria-label (:new-tag copy)
          :data-action selector/set-tag-draft-action
          :on-value #(dispatch [selector/set-tag-draft-id context %])}
         (sx/attrs "minimal-chat__tag-create-input" :threadTagCreateInput))]
       [:button (sx/merge-ui-attrs
                 {:type "submit"
                  :disabled (or (not ready?) (str/blank? (or draft "")))
                  :data-action selector/create-tag-action}
                 (sx/attrs "minimal-chat__tag-create-submit" :threadTagCreateSubmit))
        (if pending? (:creating-tag copy) (:create-tag copy))]]]
     (when (seq colors)
       [:div (sx/attrs "minimal-chat__tag-color-row" :threadTagColorRow)
        [:span (sx/attrs "minimal-chat__tag-color-label" :threadTagColorLabel) (:color-label copy)]
        [:span (sx/attrs "minimal-chat__tag-colors" :threadTagColors)
         (for [palette-color colors]
           (let [color-name ((:color-name copy) palette-color)]
             ^{:key palette-color}
             [:button (sx/merge-ui-attrs
                       {:type "button"
                        :role "radio"
                        :aria-checked (str (= palette-color color))
                        :aria-label color-name
                        :title color-name
                        :data-action selector/set-tag-color-action
                        :data-color palette-color
                        :data-selected (str (= palette-color color))
                        :on-click #(dispatch [selector/set-tag-color-id context palette-color])}
                       (sx/attrs "minimal-chat__tag-color-swatch" :threadTagColorSwatch)
                        ;; The palette key names its paint, the same way a chip
                        ;; does, instead of relying on one shared base colour.
                       (sx/attrs (str "minimal-chat__tag-color-swatch-" palette-color)
                                 (case palette-color
                                   "gray" :threadTagColorSwatchGray
                                   "red" :threadTagColorSwatchRed
                                   "orange" :threadTagColorSwatchOrange
                                   "green" :threadTagColorSwatchGreen
                                   "blue" :threadTagColorSwatchBlue
                                   "purple" :threadTagColorSwatchPurple
                                   nil))
                       (when (= palette-color color)
                         (sx/attrs "minimal-chat__tag-color-swatch-selected" :threadTagColorSwatchSelected)))]))]])
     (when (:near-limit? editor)
       [:p (sx/attrs "minimal-chat__tag-limit-note" :threadTagLimitNote) (:tag-limit-note copy)])]))

(defn- tag-filter-panel
  "The secondary filter surface: a chip toggle per catalog tag, never a
   permanently visible row."
  [{:keys [catalogue selected copy dispatch context]}]
  (let [copy (merge default-tag-copy copy)
        selected-ids (into #{} (map :id) selected)]
    [:div (sx/attrs "minimal-chat__tag-filter" :threadTagFilter)
     (for [tag catalogue]
       ^{:key (:id tag)}
       [:button (sx/merge-ui-attrs
                 {:type "button"
                  :role "checkbox"
                  :aria-checked (str (contains? selected-ids (:id tag)))
                  :data-action selector/toggle-tag-filter-action
                  :data-tag-id (:id tag)
                  :data-selected (str (contains? selected-ids (:id tag)))
                  :on-click #(dispatch [selector/toggle-tag-filter-id context (:id tag)])}
                 (sx/attrs "minimal-chat__tag-filter-chip" :threadTagFilterChip)
                 ;; A selected chip swaps its paint class instead of stacking a
                 ;; second one, so the choice cannot be lost to rule order.
                 (if (contains? selected-ids (:id tag))
                   (sx/attrs "minimal-chat__tag-filter-chip-selected" :threadTagFilterChipSelected)
                   (sx/attrs "minimal-chat__tag-filter-chip-idle" :threadTagFilterChipIdle)))
        (:name tag)])
     (when (seq catalogue)
       [:button (sx/merge-ui-attrs
                 {:type "button"
                  :data-action selector/set-tag-filter-action
                  :on-click #(dispatch [selector/set-tag-filter-id context []])}
                 (sx/attrs "minimal-chat__tag-filter-clear" :threadTagFilterClear))
        (:clear-tag-filter copy)])]))

(defn- select-thread!
  "Open one Thread: the host's own selection command first, then whatever the
   caller asked to happen at the same time."
  [dispatch context id select-via-callback? on-thread-select]
  (when-not select-via-callback?
    (dispatch [selector/select-id context id]))
  (invoke! dispatch on-thread-select id))

(defn- branch-toggle
  "The control that opens or closes one branch.

   The tree element owns the press, the state and the words a person hears; this
   is the shared disclosure chevron and where it sits, so a Thread can be folded
   away without leaving the one being read."
  [mobile?]
  (component/tree-indicator
   (sx/attrs "minimal-chat__branch-toggle" :disclosureToggle (when mobile? :disclosureToggleMobile))
   (list
    (component/disclosure-chevron
     (sx/attrs "minimal-chat__branch-glyph" :disclosureGlyph)))))

(defn- thread-row
  "One Thread as a tree row.

   `row-options` is the list's wiring for every row — its layout mode,
   its copy, its dispatch, and what this list lets a row offer. It travels beside
   the row rather than inside it, so a row's children inherit exactly the same
   options at any depth instead of each row forwarding them itself."
  [row-options
   {:keys [thread has-children? children subtree-attention attention contact
           active? running? status copied? reference-text reference-copied?
           thread-preview tags
           archive-total archive-error generating? generate-error]}]
  (let [{:keys [context dispatch mobile? copy
                delete-enabled? deleting? actions-enabled?
                archive-supported? generate-title-supported?
                title-generation-pending?
                tags-supported? tag-editor tag-editor-in-menu?
                catalogue colors show-thread-preview! hide-thread-preview! show-row-meta?
                show-row-status? show-native-title? on-thread-open]} row-options
        action-recipe (if mobile? :mobileThreadAction :threadActionButton)
        tags-supported? (and tags-supported? (not contact))
        {:keys [id title updated-at message-count]} thread
        title (or title (:untitled-thread copy))
        editing? (and tags-supported? (:open? tag-editor)
                      (= id (:thread-id tag-editor)))
        editor-in-menu? (and editing? tag-editor-in-menu?)
        preview {:thread-id id :contact? (boolean contact)
                 :title title
                 :state (status-label copy status)
                 :metadata thread-preview
                 :tags tags
                 :tags-supported? tags-supported?
                 :tag-editor tag-editor
                 :catalogue catalogue
                 :colors colors}]
    (component/tree-item
     {:value id
      :branch? has-children?
      :label title
      :attrs (sx/merge-ui-attrs
              {:data-thread-id id
               :data-action (if contact "visit" selector/select-action)
               :data-contact (:bot-id contact)
               :data-active (str active?)
               :data-running (str running?)
               :data-state (name status)}
              (sx/attrs "minimal-chat__item" (if mobile? :mobileThreadCardShell :threadShell)))
      :children
      (cond->
       [(component/tree-label
         (sx/merge-ui-attrs
          ;; The card hangs from this row's own rect, and a nested row's label is
          ;; its own, so a child never speaks for its parent.
          (when-not contact (selector/thread-label-attrs id on-thread-open))
          (when (:directory? row-options) {:style {:padding "5px 36px 5px 6px"}})
          {:on-pointer-enter #(show-thread-preview! preview %)
           :on-pointer-leave hide-thread-preview!
           :on-focus #(show-thread-preview! preview %)
           :on-blur #(when-not (.contains (.-currentTarget %) (.-relatedTarget %))
                       (hide-thread-preview!))}
          (sx/attrs "minimal-chat__select" (if mobile? :mobileThreadCard :threadItem)))
         (list
          [:div (sx/attrs "minimal-chat__title-row" (if mobile? :mobileThreadTitleRow :threadTitle))
           (when has-children? (branch-toggle mobile?))
           (:avatar contact)
           [:span (sx/merge-ui-attrs (when show-native-title? {:title title})
                                     (sx/attrs "minimal-chat__thread-title" (when mobile? :mobileThreadTitle)))
            title]
           (if contact (:summary contact)
               (indicators mobile? copy (or subtree-attention (when attention #{attention}))
                           (disj subtree-attention attention)))]
          (when (seq tags)
            [:div (sx/attrs "minimal-chat__tags" :threadTagList)
             [tag-list {:tags tags :copy copy :limit 2 :thread-id id}]])
          (when (and show-row-status? (not= :idle status))
            [:span {:data-thread-status (name status)} (status-label copy status)])
          (when show-row-meta?
            [:div (sx/attrs "minimal-chat__meta" (if mobile? :mobileThreadMeta :threadMeta))
             (when-let [time (timestamp/display updated-at)] [:span time])
             [:span ((:message-count copy) (or message-count 0))]])))
        (when actions-enabled?
          [component/menu
           {:root-attrs (assoc (sx/attrs "minimal-chat__thread-menu") :data-row-action "true")
            :trigger-attrs (sx/merge-ui-attrs
                            {:aria-label ((:actions-label copy) title)}
                            (sx/attrs "minimal-chat__thread-menu-trigger" (when mobile? :mobileThreadAction)))
            :trigger (icons/icon :more-horizontal {:size 18})
            :panel-attrs (sx/attrs "minimal-chat__thread-menu-panel" :threadMenuPanel)}
           (when contact
             (for [{:keys [action label run]} (:actions contact)]
               ^{:key action}
               [component/menu-item (sx/merge-ui-attrs {:data-action action
                                             :on-select run}
                                            (sx/attrs "minimal-chat__contact-action" action-recipe)) label]))
           (when (or (not contact) (:session-id contact))
            [component/menu-item (sx/merge-ui-attrs
                     {:data-action selector/copy-id-action
                      :data-thread-id id
                      :data-state (if copied? "copied" "idle")
                      :aria-label ((:copy-id-label copy) title)
                      :on-select #(dispatch [selector/copy-id context id])}
                     (sx/attrs "minimal-chat__copy" action-recipe))
            (if copied? (:copied copy) (:copy-id copy))])
           (when (and (not contact) reference-text)
             [component/menu-item (sx/merge-ui-attrs
                       {:data-action selector/copy-reference-action
                        :data-thread-id id
                        :data-state (if reference-copied? "copied" "idle")
                        :aria-label ((:copy-reference-label copy) title)
                        :on-select #(dispatch [selector/copy-reference-id context id reference-text])}
                       (sx/attrs "minimal-chat__copy" action-recipe))
              (if reference-copied? (:copied copy) (:copy-reference copy))])
           (when (and (not contact) generate-title-supported?)
             [component/menu-item (sx/merge-ui-attrs
                       {:data-action title/generate-title-action
                        :data-thread-id id
                        :disabled title-generation-pending?
                        :on-select #(dispatch [title/generate-title context id])}
                       (sx/attrs "minimal-chat__generate-title" action-recipe))
              (if generating? (:generating-title copy) (:generate-title copy))])
           (when (and (not contact) archive-supported?)
             [selector/archive-menu row-options id title archive-total
              (sx/attrs "minimal-chat__archive" action-recipe)
              (sx/attrs "minimal-chat__thread-menu-panel" :threadMenuPanel)])
           (when tags-supported?
             [component/menu-item (sx/merge-ui-attrs
                       {:data-action selector/open-tag-editor-action
                        :data-thread-id id
                        :close-on-select? false
                        :aria-pressed (str (boolean editing?))
                        :on-select #(if editing?
                                     (dispatch [selector/close-tag-editor-id context id])
                                     (dispatch [selector/open-tag-editor-id context id]))}
                       (sx/attrs "minimal-chat__tags-menu" :threadMenuTags))
              (:tags (merge default-tag-copy copy))])
           (when (and (not contact) delete-enabled?)
             [component/menu-item (sx/merge-ui-attrs
                       {:data-action selector/delete-action
                        :data-thread-id id
                        :disabled deleting?
                        :aria-label ((:delete-label copy) title)
                        :on-select #(dispatch [selector/delete-requested-id context id])}
                       (sx/attrs "minimal-chat__delete" action-recipe)) (:delete-thread copy)])
           (when-let [error (or archive-error generate-error)]
             [:p (sx/merge-ui-attrs
                  {:role "alert"}
                  (sx/attrs "minimal-chat__menu-error"))
              (case error
                :thread/title-generation-unavailable (:title-generation-unavailable copy)
                :thread/title-generation-failed (:title-generation-failed copy)
                (if (keyword? error) (name error) error))])
      ;; The hover card hosts the editor where there is one; a touch list has no
      ;; hover, so the same component lives in the row's menu instead.
           (when editor-in-menu?
             [tag-editor-panel {:editor tag-editor
                                :catalogue catalogue
                                :colors colors
                                :copy copy
                                :dispatch dispatch
                                :context context}])])]
        has-children?
        (conj (component/tree-group
               (sx/attrs "minimal-chat__branch-children" (if mobile? :mobileThreadBranchChildren :threadBranchChildren))
               (mapv (fn [child]
                       ^{:key (get-in child [:thread :id])}
                       [thread-row row-options child])
                     children))))})))

(defn directory-tree [{:keys [dispatch context] :as row-options} {:keys [rows key expanded-ids]} open!]
  (let [current (some #(when (:active? %) (get-in % [:thread :id])) (selector/rows-in-order rows))]
    (component/tree
     {:mode :single :value current :current current
      :expanded expanded-ids :expand-on-press? false
      :on-expanded-change #(dispatch [selector/set-branch-expanded-id context key %])
      :on-value-change #(when % (open! %))
      :on-action #(when (= current %) (open! %))
      :attrs {:class "bot-tree"}
      :children (mapv (fn [row]
                        ^{:key (get-in row [:thread :id])} [thread-row (assoc row-options :directory? true) row]) rows)})))

(defn- preview-tags-node
  "The tag region of one peek card: this account's vocabulary, with the editor
   the selector owns. The card supplies the frame around it."
  [{:keys [preview tag-editor tags-supported? catalogue colors dispatch context copy]}]
  (let [tag-copy (merge default-tag-copy copy)
        editing? (and tags-supported? (:open? tag-editor)
                      (= (:thread-id preview) (:thread-id tag-editor)))]
    [:div
     [:div (sx/attrs "minimal-chat__tag-region-header" :threadTagRegionHeader)
      [:span (sx/attrs "minimal-chat__tag-region-title" :threadTagRegionTitle) (:tags tag-copy)]
      [:button (sx/merge-ui-attrs
                {:type "button"
                 :aria-expanded (str (boolean editing?))
                 :data-action selector/open-tag-editor-action
                 :data-thread-id (:thread-id preview)
                 :on-click #(if editing?
                              (dispatch [selector/close-tag-editor-id context (:thread-id preview)])
                              (dispatch [selector/open-tag-editor-id context (:thread-id preview)]))}
                (sx/attrs "minimal-chat__tag-edit" :threadTagEdit))
       (if editing? (:done-tags tag-copy) (:edit-tags tag-copy))]]
     (if editing?
       [tag-editor-panel {:editor tag-editor
                          :catalogue catalogue
                          :colors colors
                          :copy copy
                          :dispatch dispatch
                          :context context}]
       [:div (sx/attrs "minimal-chat__tag-list" :threadTagList)
        (if (seq (:tags preview))
          (for [tag (:tags preview)]
            ^{:key (:id tag)}
            [tag-chip {:tag tag
                       :copy copy
                       :on-remove #(dispatch [selector/toggle-thread-tag-id context
                                              (:thread-id preview) (:id tag)])}])
          [:span (sx/attrs "minimal-chat__tag-empty" :threadTagEmpty) (:tags-empty tag-copy)])])]))

(defn- group-toggle-icon
  "The folder group's own chevron: the shared disclosure glyph, so the folder and
   the Threads inside it cannot look like two different controls."
  []
  (component/disclosure-chevron
   (sx/attrs "minimal-chat__group-toggle-icon" :disclosureGlyph)))

(defn- group-create-icon []
  [:svg {:viewBox "0 0 16 16" :aria-hidden "true" :focusable "false"
         :style {:height "15px" :width "15px"}}
   [:path {:d "M8 3.25v9.5M3.25 8h9.5"
           :fill "none" :stroke "currentColor" :stroke-width "1.5"
           :stroke-linecap "round"}]])

(defn- thread-group
  [{:keys [group context dispatch mobile? copy row-options on-create-requested
           active-thread-id]}]
  (let [{:keys [select-via-callback? on-thread-select]} row-options
        {:keys [key workdir-id label full-label expanded? rows expanded-ids
                attention]} group
        label (or label (:no-folder copy) "No folder")]
    [:section (sx/merge-ui-attrs
               {:data-thread-group key
                :data-state (if expanded? "expanded" "collapsed")}
               (sx/attrs "minimal-chat__group" (if mobile? :mobileThreadGroup :threadGroup)))
     [:div (sx/attrs "minimal-chat__group-header" (if mobile? :mobileThreadGroupHeader :threadGroupHeader))
      [:button (sx/merge-ui-attrs
                {:type "button"
                 :aria-expanded (boolean expanded?)
                 :data-action selector/toggle-group-action
                 :data-thread-group key
                 :on-click #(dispatch [selector/toggle-group-id context key])}
                (sx/attrs "minimal-chat__group-toggle" (if mobile? :mobileThreadGroupToggle :threadGroupToggle)))
       [group-toggle-icon]
       [:span (sx/merge-ui-attrs
               {:title full-label}
               (sx/attrs "minimal-chat__group-label" (if mobile? :mobileThreadGroupLabel :threadGroupLabel)))
        label]
       (indicators mobile? copy attention nil)]
      (when (and workdir-id on-create-requested)
        [:button (sx/merge-ui-attrs
                  {:type "button"
                   :aria-label ((:new-in-folder-label copy) label)
                   :data-action selector/create-in-group-action
                   :data-thread-group key
                   :data-workdir-id workdir-id
                   :on-click #(invoke! dispatch on-create-requested
                                       {:workdir-id workdir-id})}
                  (sx/attrs "minimal-chat__group-create" (if mobile? :mobileThreadGroupCreate :threadGroupCreate)))
         [group-create-icon]])]
     (when expanded?
       ;; One tree per folder: the folder is the group a person opens, and the
       ;; Threads inside it are the rows that nest. Selection is the open Thread,
       ;; so the list and the conversation cannot disagree; `:current` is the same
       ;; row, which keeps the tab stop and its ancestors on screen.
       (component/tree
        {:mode :single
         :value active-thread-id
         :current active-thread-id
         :expanded expanded-ids
         ;; A press opens a Thread. The indicator and the arrow keys fold a
         ;; branch, so reading a parent never folds it away by accident.
         :expand-on-press? false
         :on-value-change #(when %
                             (select-thread! dispatch context % select-via-callback?
                                             on-thread-select))
         ;; A press on the row that is already open changes no value, so the tree
         ;; reports it as an action instead. It still means "open this Thread" —
         ;; and on a phone it is how the list closes itself.
         :on-action (fn [id]
                      (when (= id active-thread-id)
                        (select-thread! dispatch context id select-via-callback?
                                        on-thread-select)))
         :on-expanded-change #(dispatch [selector/set-branch-expanded-id context key %])
         :attrs (sx/attrs "minimal-chat__tree" (if mobile? :mobileThreadTree :threadTree))
         :children (mapv (fn [row]
                           ^{:key (get-in row [:thread :id])}
                           [thread-row row-options row])
                         rows)}))]))

(defn- render-create-form
  [{:keys [model-options workdirs create-form dispatch copy]} context]
  (let [{:keys [model-id workdir-id pending? error can-submit?]} create-form
        copy (merge default-copy copy)
        {:keys [folder-label select-folder select-model untitled-folder]} copy]
    [:form (sx/merge-ui-attrs
            {:aria-label (:new-conversation copy)
             :aria-busy (boolean pending?)
             :on-submit #(do (.preventDefault %) (dispatch [selector/submit-create-id context]))
             :on-key-down #(when (= "Escape" (.-key %))
                             (.preventDefault %)
                             (dispatch [selector/close-create-id context]))}
            (sx/attrs "minimal-chat__create-form"))
     [:label (sx/attrs "minimal-chat__create-field")
      [:span (:model-label copy)]
      [:select (sx/merge-ui-attrs
                {:value (or model-id "") :disabled pending? :auto-focus true
                 :data-action "thread-selector/set-create-model"
                 :on-change #(dispatch [selector/set-create-field-id context :model-id
                                        (.. % -target -value)])}
                (sx/attrs "minimal-chat__create-select"))
       [:option {:value "" :disabled true} select-model]
       (for [{:keys [value label]} model-options]
         ^{:key value} [:option {:value value} (or label value)])]]
     [:label (sx/attrs "minimal-chat__create-field")
      [:span folder-label]
      [:select (sx/merge-ui-attrs
                {:value (or workdir-id "") :disabled pending?
                 :data-action "thread-selector/set-create-workdir"
                 :on-change #(dispatch [selector/set-create-field-id context :workdir-id
                                        (.. % -target -value)])}
                (sx/attrs "minimal-chat__create-select"))
       [:option {:value "" :disabled true} select-folder]
       (for [workdir workdirs]
         ^{:key (:id workdir)}
         [:option {:value (:id workdir)} (workdir-label workdir untitled-folder)])]]
     (when error
       [:p (sx/merge-ui-attrs {:role "alert"}
                              (sx/attrs "minimal-chat__create-error"))
        (:message error)])
     [:div (sx/attrs "minimal-chat__create-actions")
      [:button (sx/merge-ui-attrs
                {:type "button" :disabled pending?
                 :data-action "thread-selector/cancel-create"
                 :on-click #(dispatch [selector/close-create-id context])}
                (sx/attrs "minimal-chat__create-cancel"))
       (:cancel copy)]
      [:button (sx/merge-ui-attrs
                {:class "primary-btn" :type "submit" :disabled (not can-submit?)
                 :data-action "thread-selector/submit-create"}
                (sx/attrs "minimal-chat__create-submit"))
       (if pending? (:creating copy) (:create copy))]]]))

(defn- render-delete-confirm
  [{:keys [context dispatch copy delete-pending thread-groups]}]
  (when delete-pending
    (let [{:keys [thread-id title busy?]} delete-pending
          thread (some (fn [{:keys [thread]}]
                         (when (= thread-id (:id thread)) thread))
                       (selector/rows-in-order (mapcat :rows thread-groups)))
          title (or (if thread (:title thread) title) (:untitled-thread copy))]
      [component/popup
       (list
        [:h2 (sx/attrs "minimal-chat__confirm-title") (:delete-title copy)]
        [:p (sx/attrs "minimal-chat__confirm-message")
         ((:delete-message copy) title)])
       :on-cancel #(dispatch [selector/delete-cancelled-id context])
       :on-confirm #(dispatch [selector/delete-confirmed-id context])
       :confirm-label (if busy? (:deleting copy) (:delete copy))
       :cancel-label (:cancel copy)
       :cancel-attrs {:disabled busy?}
       :confirm-attrs {:disabled busy? :auto-focus true}
       :overlay-attrs (sx/attrs "minimal-chat__confirm-overlay")
       :panel-attrs (sx/merge-ui-attrs
                     {:aria-label ((:delete-label copy) title)
                      :data-thread-id thread-id
                      :data-state (if busy? "busy" "confirm")}
                     (sx/attrs "minimal-chat__confirm-panel"))
       :footer-attrs (sx/attrs "minimal-chat__confirm-footer")])))

(defn render
  [{:keys [active-thread-id thread-groups thread-rows workdirs title-filter workdir-filter
           workdir-filter-component shown-count total-count
           root-path create-input on-create-requested on-thread-select
           dispatch delete-enabled? create-enabled? actions-enabled? select-via-callback?
           create-form delete-pending thread-preview-enabled? thread-worktree show-row-meta? show-row-status?
           group-create-on-hover? row-actions-on-hover?
           tags-supported? tag-catalogue tag-colors tag-filter tag-filter-tags
           tag-editor render-directory] :as opts
    :or {delete-enabled? true
         create-enabled? true
         actions-enabled? true
         show-row-meta? true
         row-actions-on-hover? false
         dispatch rf/dispatch}}]
  (let [mobile? (boolean (:mobile? opts))
        context (chat/scope-context root-path)
        copy (merge default-copy (:copy opts))
        tag-copy (merge default-tag-copy copy)
        {:keys [all-folders filter-by-folder untitled-folder]} copy
        tags? (and tags-supported? (seq tag-catalogue))
        advanced-active? (or (not (str/blank? workdir-filter)) (seq tag-filter))
        filtered? (or advanced-active? (not (str/blank? title-filter)))
        advanced-label (str filter-by-folder (when tags? (str " / " (:filter-by-tag tag-copy))))
        ;; One editor is open at a time; while it is, the hover card that hosts
        ;; it must survive pointer and focus movement into its controls.
        editor-open? (boolean (and tags-supported? (:open? tag-editor)))
        ;; A pinned card renders the row snapshot it opened from, but the tag UI
        ;; it hosts writes live data: a tag created, renamed, or deleted, and
        ;; this thread's own membership, must show without re-hovering.
        live-row (fn [thread-id]
                   (some #(when (= thread-id (get-in % [:thread :id])) %) thread-rows))]
    (r/with-let [;; One card per list, re-anchored to whatever is hovered now. The peek
                 ;; module owns the timing and the dismissal stack; this view only
                 ;; says which row is being looked at. The atom lives in `with-let`
                 ;; because a per-render atom is a card that closes as soon as
                 ;; anything re-renders.
                 hover* (peek/state)
                 ;; An open tag editor pins the card: closing it would also close
                 ;; the editor's thread state.
                 hide-thread-preview! (fn [& _]
                                        (when-not editor-open?
                                          (peek/schedule-close! hover*)))
                 root (atom nil)
                 search* (r/atom :closed)
                 focus! (fn [selector] (some-> @root (.querySelector selector) .focus))
                 close! (fn []
                          (focus! "[data-action='thread-selector/search']")
                          (reset! search* :closed))
                 escape! (fn [e]
                           (when (and (= "Escape" (.-key e)) (not (.-defaultPrevented e))
                                      (not (.. e -nativeEvent -isComposing)) (not= :closed @search*))
                             (.preventDefault e)
                             (.stopPropagation e)
                             (case @search*
                               :tags (do (reset! search* :advanced)
                                         (focus! "[data-action='thread-selector/toggle-tag-filter']"))
                               :advanced (do (reset! search* :title)
                                             (focus! ".minimal-chat__title-filter"))
                               :title (close!))))
                 ;; A dismissal closes the editor's thread state too, so the
                 ;; pinned card is not left hosting a half-closed editor.
                 close-preview-and-editor!
                 (fn [& _]
                   (dispatch [selector/close-tag-editor-id context])
                   (peek/close! hover*))]
      [(if render-directory :div :aside) (sx/merge-ui-attrs
               {:data-module "thread-selector"
                :data-bot-directory (when render-directory "true")
                :data-state (if (seq thread-groups) "ready" "empty")
                :data-row-actions (if row-actions-on-hover? "hover" "always")
                :data-group-create (if group-create-on-hover? "hover" "always")
                :ref #(reset! root %)}
               (sx/attrs "minimal-chat" (when-not render-directory (if mobile? :mobileListBody :threadIndexBody))))
       (when-not render-directory
        [:header (sx/attrs "minimal-chat__header" (if mobile? :mobileListHeader :indexHeader))
        [:h2 (sx/attrs "minimal-chat__heading-group" :indexHeadingGroup) (:threads copy)]
        (when-not (:open? create-form)
          [:button (sx/merge-ui-attrs
                    {:type "button" :title (:filter-title-label copy) :aria-label (:filter-title-label copy)
                     :aria-expanded (not= :closed @search*) :data-action "thread-selector/search"
                     :on-key-down escape!
                     :on-click #(if (= :closed @search*) (reset! search* :title) (close!))}
                    (sx/attrs "minimal-chat__search" :indexAction))
           (icons/icon :search {:size 17})
           (when (and filtered? (= :closed @search*))
             [:span (sx/attrs "minimal-chat__active-dot" :filterDot)])])
        (when create-enabled?
          [:button (sx/merge-ui-attrs
                    {:type "button"
                     :title (:new copy) :aria-label (:new copy)
                     :disabled (boolean (:open? create-form))
                     :data-action selector/create-action
                     :on-click #(if on-create-requested
                                  (invoke-without-value! dispatch on-create-requested)
                                  (dispatch [selector/open-create-id context create-input]))}
                    (sx/attrs "minimal-chat__create" :indexAction))
           (icons/icon :plus {:size 20})])])
       (when (and (not (:open? create-form)) (not= :closed @search*))
         [:div (sx/merge-ui-attrs {:on-key-down escape!}
                                  (sx/attrs "minimal-chat__filters" :filters (when mobile? :mobileFilters)))
          [:div (sx/attrs "minimal-chat__search-row" :searchRow)
           [component/ime-safe-input
            (sx/merge-ui-attrs {:type "text" :auto-focus true :value title-filter
                                :placeholder (:filter-title copy) :aria-label (:filter-title-label copy)
                                :data-action selector/set-title-filter-action
                                :on-value #(dispatch [selector/set-title-filter-id context %])}
                               (sx/attrs "minimal-chat__title-filter" :searchInput))]
           [:button (sx/merge-ui-attrs
                     {:type "button" :title advanced-label :aria-label advanced-label
                      :data-action "thread-selector/advanced" :aria-expanded (not= :title @search*)
                      :on-click #(reset! search* (if (= :title @search*) :advanced :title))}
                     (sx/attrs "minimal-chat__advanced" :indexAction))
            (icons/icon :sliders {:size 16})
            (when (and advanced-active? (= :title @search*))
              [:span (sx/attrs "minimal-chat__active-dot" :filterDot)])]
           (let [label (if filtered? (:clear-tag-filter tag-copy) (:done-tags tag-copy))]
             [:button (sx/merge-ui-attrs
                       {:type "button" :title label :aria-label label :data-action "thread-selector/clear-search"
                        :on-click #(do (close!)
                                       (when (seq title-filter) (dispatch [selector/set-title-filter-id context ""]))
                                       (when (seq workdir-filter) (dispatch [selector/set-workdir-filter-id context ""]))
                                       (when (seq tag-filter) (dispatch [selector/set-tag-filter-id context []])))}
                       (sx/attrs "minimal-chat__clear-search" :indexAction))
              (icons/icon :x {:size 16})])]
          (when (not= :title @search*)
            [:<>
             (if workdir-filter-component
               [workdir-filter-component
                {:id "rf2-thread-workdir-filter"
                 :label filter-by-folder
                 :placeholder all-folders
                 :variant :filter
                 :value workdir-filter
                 :items (into [{:value "" :label all-folders}]
                              (map (fn [{:keys [id name path] :as workdir}]
                                     (let [label (if (and path (or (nil? name) (= name path)))
                                                   (or (last (remove str/blank? (str/split path #"[\\/]+")))
                                                       (workdir-label workdir untitled-folder))
                                                   (workdir-label workdir untitled-folder))]
                                       {:value id
                                        :label label
                                        :description (when (not= label path) path)
                                        :keywords (filterv some? [id path])})))
                              workdirs)
                 :attrs {:data-action selector/set-workdir-filter-action}
                 :on-select #(dispatch [selector/set-workdir-filter-id context %])}]
               [:select (sx/merge-ui-attrs
                         {:value workdir-filter
                          :aria-label filter-by-folder
                          :data-action selector/set-workdir-filter-action
                          :on-change #(dispatch [selector/set-workdir-filter-id context
                                                 (.. % -target -value)])}
                         (sx/attrs "minimal-chat__workdir-filter" (if mobile? :mobileField :field)))
                [:option {:value ""} all-folders]
                (for [workdir workdirs]
                  ^{:key (:id workdir)}
                  [:option {:value (:id workdir)} (workdir-label workdir untitled-folder)])])
             (when tags?
               [:div (sx/attrs "minimal-chat__tag-filter-surface" :threadTagFilterSurface)
                [:button (sx/merge-ui-attrs
                          {:type "button"
                           :aria-expanded (= :tags @search*)
                           :data-action "thread-selector/toggle-tag-filter"
                           :data-active (str (boolean (seq tag-filter)))
                           :on-click #(reset! search* (if (= :tags @search*) :advanced :tags))}
                          (sx/attrs "minimal-chat__tag-filter-trigger" :threadTagFilterTrigger))
                 (:filter-by-tag tag-copy)
                 (when (seq tag-filter)
                   [:span (sx/merge-ui-attrs {:data-role "tag-filter-count"}
                                             (sx/attrs "minimal-chat__tag-filter-count" :threadTagFilterCount))
                    (count tag-filter)])]
                (when (= :tags @search*)
                  [tag-filter-panel {:catalogue tag-catalogue
                                     :selected tag-filter-tags
                                     :copy copy
                                     :dispatch dispatch
                                     :context context}])])])])
       (when (and (not render-directory) filtered? (not (:open? create-form)))
         [:p (sx/merge-ui-attrs {:role "status"} (sx/attrs "minimal-chat__count" :indexCount))
          ((:count-label copy) shown-count total-count)])
       (cond
         (and (not render-directory) (:open? create-form)) (render-create-form opts context)
         (or render-directory (seq thread-groups))
          (let [row-options {:context context
                             :dispatch dispatch
                             :deleting? (:deleting? opts)
                             :archive-supported? (:archive-supported? opts)
                             :archiving? (:archiving? opts)
                             :generate-title-supported? (:generate-title-supported? opts)
                             :title-generation-pending? (:title-generation-pending? opts)
                             :mobile? mobile?
                             :copy copy
                             :catalogue tag-catalogue
                             :colors tag-colors
                             :show-row-meta? show-row-meta?
                             :show-row-status? show-row-status?
                             :show-thread-preview!
                             (fn [preview dom-event]
                               (when thread-preview-enabled?
                                 (peek/cancel-close! hover*)
                                 (peek/open! hover* preview (.-currentTarget dom-event))))
                             :hide-thread-preview! hide-thread-preview!
                             :tags-supported? tags-supported?
                             :tag-catalogue tag-catalogue
                             :tag-colors tag-colors
                             :tag-editor tag-editor
                             :tag-editor-in-menu? (or (boolean render-directory) (not thread-preview-enabled?))
                             :show-native-title? (not thread-preview-enabled?)
                             :on-thread-select on-thread-select
                             :on-thread-open (:on-thread-open opts)
                             :actions-enabled? actions-enabled?
                             :select-via-callback? select-via-callback?
                             :delete-enabled? delete-enabled?}]
            (if render-directory
              (render-directory row-options)
              [:nav (sx/merge-ui-attrs {:data-region "thread-list-items"}
                                       (sx/attrs "minimal-chat__list" (if mobile? :mobileThreadList :threadList)))
               (for [group thread-groups]
              ^{:key (:key group)}
              [thread-group {:group group
                             :active-thread-id active-thread-id
                             :context context
                             :dispatch dispatch
                             :mobile? mobile?
                             :copy copy
                             :on-create-requested on-create-requested
                             :row-options row-options}])]))
         :else
         [:div (sx/merge-ui-attrs {:data-state "empty"}
                                  (sx/attrs "minimal-chat__empty" (if mobile? :mobileEmpty :empty)))
          [:div (sx/attrs "minimal-chat__empty-title" (if mobile? :mobileEmptyTitle :emptyTitle)) (:empty-title copy)]
          [:div (sx/attrs "minimal-chat__empty-hint" (if mobile? :mobileEmptyHint :emptyHint)) (:empty-hint copy)]])
       [peek/layer
        {:hover* hover*
         :on-dismiss close-preview-and-editor!
         :copy copy
       ;; The card renders from the snapshot it was opened with, so the wiring it
       ;; needs to act on that row is merged here: the live editor state, and the
       ;; thread's tag membership, which the pinned card must not show stale.
         :card-props
         (fn [snapshot]
           (let [row (live-row (:thread-id snapshot))
                 tags-supported? (and tags-supported? (not (:contact? snapshot)))
                 preview (cond-> (merge snapshot (select-keys row [:tags]))
                           (and thread-worktree (:thread row)) (assoc-in [:metadata :worktree] (thread-worktree (:thread row))))
                 common {:preview preview
                         :tag-editor tag-editor
                         :tags-supported? tags-supported?
                         :catalogue tag-catalogue
                         :colors tag-colors
                         :dispatch dispatch
                         :context context
                         :copy copy}]
             (merge preview
                    {:tag-editor tag-editor
                     :tags-supported? tags-supported?
                     :dispatch dispatch
                     :context context
                     :catalogue tag-catalogue
                     :colors tag-colors
                     :tags-node (when tags-supported? (preview-tags-node common))})))}]
       (render-delete-confirm {:context context
                               :dispatch dispatch
                               :copy copy
                               :thread-groups thread-groups
                               :delete-pending delete-pending})]
      (finally
        (peek/close! hover*)))))

(defn- selector-copy [t]
  {:threads (t :nav/threads)
   :folder-label (t :folder/label)
   :worktree-label (t :thread/worktree-label)
   :select-folder (t :folder/select)
   :untitled-folder (t :folder/untitled)
   :all-folders (t :folder/all)
   :filter-by-folder (t :folder/filter-threads)
   :no-folder (t :thread/no-folder)
   :untitled-thread (t :thread/untitled)
   :actions-label #(t :thread/actions-label %)
   :copy-id-label #(t :thread/copy-id-label %)
   :copy-id (t :thread/copy-id)
   :copy-reference-label #(t :thread/copy-reference-label %)
   :copy-reference (t :thread/copy-reference)
   :copied (t :thread/copied)
   :generate-title (t :thread/generate-title)
   :generating-title (t :thread/generating-title)
   :title-generation-unavailable (t :thread/title-generation-unavailable)
   :title-generation-failed (t :thread/title-generation-failed)
   :archive-label #(t :thread/archive-label %)
   :archive (t :thread/archive)
   :archive-all #(t :thread/archive-all %)
   :archive-only (t :thread/archive-only)
   :archiving (t :thread/archiving)
   :delete-label #(t :thread/delete-label %)
   :delete-thread (t :thread/delete-thread)
   :delete-title (t :thread/delete-title)
   :delete-message #(t :thread/delete-message %)
   :delete (t :thread/delete)
   :deleting (t :thread/deleting)
   :cancel (t :common/cancel)
   :new-in-folder-label #(t :thread/new-in-folder-label %)
   :new-conversation (t :thread/new-conversation)
   :model-label (t :thread/model-label)
   :runner-label (t :thread/runner-label)
   :select-model (t :thread/select-model)
   :create (t :thread/create)
   :creating (t :thread/creating)
   :count-label #(t :thread/count-label %1 %2)
   :message-count #(t :thread/message-count %)
   :new (t :thread/new)
   :filter-title (t :thread/filter-title)
   :filter-title-label (t :thread/filter-title-label)
   :empty-title (t :thread/empty-title)
   :empty-hint (t :thread/empty-hint)
   :preview-timing #(t :thread/preview-timing %1 %2)
   :status-active (t :thread/status-active)
   :status-unread (t :thread/status-unread)
   :status-waiting-user (t :thread/status-waiting-user)
   :status-failed (t :thread/status-failed)
   :status-idle (t :thread/status-idle)
   :tags (t :tag/label)
   :tags-empty (t :tag/none)
   :edit-tags (t :tag/edit)
   :done-tags (t :common/close)
   :add-tag (t :tag/add)
   :new-tag (t :tag/new)
   :new-tag-placeholder (t :tag/new-placeholder)
   :create-tag (t :tag/create)
   :creating-tag (t :tag/creating)
   :remove-tag-label #(t :tag/remove-label %)
   :rename-tag (t :tag/rename)
   :delete-tag (t :tag/delete)
   :delete-tag-question #(t :tag/delete-question %)
   :confirm-delete (t :tag/confirm-delete)
   :cancel-delete (t :tag/cancel-delete)
   :color-label (t :tag/color)
   :color-name (fn [color] (t (keyword "tag" (str "color-" (name color)))))
   :tag-error-label (t :tag/error)
   :tag-limit-note (t :tag/limit-note)
   :filter-by-tag (t :tag/filter-by)
   :clear-tag-filter (t :tag/filter-clear)
   :no-tag-match (t :tag/no-match)})

(rf/reg-view* id
              (fn [{:keys [root-path t] :as opts}]
                (let [context (chat/scope-context root-path)
                      state @(rf/subscribe [selector/state context (:directory-bot-names opts)])]
                  (render (merge state opts context
                                 {:dispatch (:dispatch (rf/capture-frame))
                                  :copy (when t (selector-copy t))})))))

(defn directory [{:keys [t mobile? bot-work] :as options} render-directory]
  [render (assoc options :copy (selector-copy t) :render-directory render-directory
                 :thread-rows (selector/rows-in-order (mapcat :rows (vals bot-work))) :delete-pending nil
                 :thread-preview-enabled? (not mobile?) :show-row-meta? false
                 :row-actions-on-hover? (not mobile?))])

(def panel (rf/view id))
