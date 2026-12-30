(ns com.zihao.my-agent-graphite-ui.conversation.render
  (:require
   [com.zihao.agent-rf2-chat-surface.interface.conversation :as chat]
   [clojure.string :as str]
   [com.zihao.my-agent-graphite-ui.conversation.thread-error :as thread-error]
   [com.zihao.my-agent-graphite-ui.icons :as icons]
   [com.zihao.my-agent-graphite-ui.shared-attrs :as sx]
   [com.zihao.my-agent-graphite-ui.thread-attention.view :as attention-view]
   [com.zihao.agent-session-state.interface :as session-state]
   [com.zihao.markdown-rendering.interface :as markdown]
   [com.zihao.re-frame-component.interface :as component]))

(defn- step-token-info-text
  [step-usage]
  (when (and step-usage
             (or (get step-usage :input_tokens)
                 (get step-usage :output_tokens)))
    (str "In: " (get step-usage :input_tokens 0)
         " · Out: " (get step-usage :output_tokens 0)
         " · Cache: " (get step-usage :cache_read_tokens 0) "r/"
         (get step-usage :cache_creation_tokens 0) "w")))

(defn- status-label
  [status]
  (case status
    :running "Running"
    "running" "Running"
    :failed "Failed"
    "failed" "Failed"
    :completed "Completed"
    "completed" "Completed"
    :pending "Pending"
    "pending" "Pending"
    nil))

(defn- tool-header-text
  [tool]
  (str "Tool " (or tool "unknown")))

(defn- web-search-activity-text
  [{:keys [action-type display-text action]}]
  (let [target (or display-text
                   (:query action)
                   (:url action)
                   (:pattern action)
                   "web")]
    (case action-type
      "search" (str "Searched: " target)
      "open_page" (str "Opened: " target)
      "find_in_page" (str "Find in page: " target)
      (str "Web search: " target))))

(defn render-user-images
  "Render canonical conversation images with :asset-id and :alt. Wire/provider
   field names must be normalized at their projection boundary, not in the UI.
   An image may instead carry an inline :src (e.g. a data: URL), used directly
   without the asset-store round trip."
  ([images]
   (render-user-images images :user))
  ([images source]
   (when (seq images)
     [:div (if (= :tool source)
             (sx/attrs "user-images graphite-chat__tool-images" :folioUserImages :folioToolImages)
             (sx/attrs "user-images graphite-chat__user-images" :folioUserImages))
      (for [img images]
        ^{:key (str (or (:asset-id img) (:src img)) "-" (:alt img))}
        [:div (sx/attrs "user-image-thumb graphite-chat__user-image-thumb" :folioUserImageThumb)
         (let [alt (or (:alt img) "image")
               src (or (:src img)
                       (when-let [asset-id (:asset-id img)]
                         (str "/api/assets/" asset-id "/raw")))]
           (if src
             [:a {:class "user-image-link graphite-chat__user-image-link"
                  :href src
                  :target "_blank"
                  :rel "noopener noreferrer"
                  :aria-label (str "Open full-size image " alt)
                  :data-action "image/open-original"}
              [:img (merge (sx/attrs "graphite-chat__user-image" :folioUserImage) {:src src
                                                                                :alt alt
                                                                                :loading "lazy"})]]
             [:div (sx/attrs "user-image-fallback graphite-chat__user-image-fallback" :folioUserImageFallback)
              alt]))
         [:span (sx/attrs "user-image-name graphite-chat__user-image-name" :folioUserImageName)
          (or (:alt img) "image")]])])))

(defn- dispatch!
  [ctx id & args]
  (when-let [dispatch (:dispatch ctx)]
    (dispatch (into [id] args))))

(defn- with-action
  [attrs ctx id & args]
  (cond-> attrs
    (:dispatch ctx)
    (assoc :on-click #(apply dispatch! ctx id args))))

(defn- attr-value
  [value]
  (cond
    (keyword? value) (name value)
    (nil? value) ""
    :else (str value)))

(defn- thread-chip-hover-attrs
  "Pointer wiring for a Thread chip: opening the peek is the panel's business, so
   this only forwards its two callbacks."
  [snapshot on-thread-peek on-thread-peek-leave]
  #?(:cljs (cond-> {}
             (and on-thread-peek snapshot)
             (assoc :on-pointer-enter (fn [event]
                                        (on-thread-peek snapshot (.-currentTarget event))))
             on-thread-peek-leave
             (assoc :on-pointer-leave (fn [_event] (on-thread-peek-leave))))
     :clj {}))

(defn- disclosure-node
  "One disclosure: a band a person presses and the panel it shows.

   The browser mounts the shared component, which owns the press, the keyboard
   and the `data-open` hook. The JVM has no custom elements, so the same element
   tree comes back as data and the render contract stays provable without a DOM."
  [props]
  #?(:cljs (component/disclosure props)
     :clj (component/disclosure-markup props)))

(defn- message-actions-node
  [actions attrs]
  (when (seq actions)
    (into [:div.message-actions (or attrs {})] actions)))

(def ^:private action-views
  "Round action kinds, as the surface renders them.

   The session declares the available actions. The view picks icons and labels."
  {:regenerate {:icon :rotate-ccw :copy-key :regenerate}
   :branch {:icon :git-branch :copy-key :fork}
   :retry {:icon :rotate-ccw :copy-key :retry}})

(defn- item-actions
  "Render host-declared round actions as icon buttons with a copy-provided label."
  [actions ctx copy]
  (keep (fn [{:keys [id kind event disabled?]}]
          (when-let [{:keys [icon copy-key]} (action-views kind)]
            (let [label (get copy copy-key)]
              ^{:key id}
              [:button
               (sx/merge-ui-attrs {:type "button"
                                   :title label
                                   :aria-label label
                                   :data-action id
                                   :disabled (boolean disabled?)
                                   :on-click (fn [_]
                                               (when-let [dispatch (:dispatch ctx)]
                                                 (dispatch event)))}
                                  (sx/attrs "graphite-chat__action-button" :folioActionButton))
               (icons/icon icon {:size 14})])))
        actions))

(defn- assistant-phase-meta
  [phase]
  (case phase
    :commentary {:phase-value "commentary"
                 :badge-class ["assistant-phase-badge" "phase-commentary"]
                 :message-class ["message" "assistant" "phase-commentary"]
                 :label "Commentary"}
    "commentary" {:phase-value "commentary"
                  :badge-class ["assistant-phase-badge" "phase-commentary"]
                  :message-class ["message" "assistant" "phase-commentary"]
                  :label "Commentary"}
    :final_answer {:phase-value "final_answer"
                   :badge-class ["assistant-phase-badge" "phase-final-answer"]
                   :message-class ["message" "assistant" "phase-final-answer"]
                   :label "Final Answer"}
    "final_answer" {:phase-value "final_answer"
                    :badge-class ["assistant-phase-badge" "phase-final-answer"]
                    :message-class ["message" "assistant" "phase-final-answer"]
                    :label "Final Answer"}
    :bmad_catalog {:phase-value "bmad_catalog"
                   :badge-class ["assistant-phase-badge" "phase-bmad-catalog"]
                   :message-class ["message" "assistant" "phase-bmad-catalog"]
                   :label "BMAD Catalog"}
    "bmad_catalog" {:phase-value "bmad_catalog"
                    :badge-class ["assistant-phase-badge" "phase-bmad-catalog"]
                    :message-class ["message" "assistant" "phase-bmad-catalog"]
                    :label "BMAD Catalog"}
    {:phase-value nil
     :badge-class nil
     :message-class ["message" "assistant"]
     :label nil}))

(defn- user-action-menu
  [active-thread-id step-id ctx copy truncate-supported? truncate-disabled?]
  (when step-id
    [:details
     (sx/merge-ui-attrs {:class "message-action-menu"}
                        (sx/attrs "graphite-chat__user-action-menu" :folioUserActionMenu))
     [:summary
      (sx/merge-ui-attrs {:class "message-action-menu-trigger"
                          :title (:message-actions copy)
                          :aria-label (:message-actions copy)}
                         (sx/attrs "graphite-chat__user-action-trigger" :folioUserActionTrigger))
      (icons/icon :more-horizontal {:size 15})]
     [:div
      (sx/merge-ui-attrs {:class "message-action-menu-panel"}
                         (sx/attrs "graphite-chat__user-action-panel" :folioUserActionPanel))
      [:button
       (sx/merge-ui-attrs (with-action {:class "fork-btn"
                                        :type "button"
                                        :title (:fork copy)
                                        :data-action chat/fork-action
                                        :data-thread-id (attr-value active-thread-id)
                                        :data-step-id (attr-value step-id)}
                            ctx chat/fork-requested-id step-id)
                          (sx/attrs "graphite-chat__user-action-item" :folioUserActionItem))
       (:fork copy)]
      (when truncate-supported?
        [:button
         (sx/merge-ui-attrs (with-action {:class "truncate-btn"
                                          :type "button"
                                          :title (:truncate copy)
                                          :disabled truncate-disabled?
                                          :data-action chat/truncate-action
                                          :data-thread-id (attr-value active-thread-id)
                                          :data-step-id (attr-value step-id)}
                              ctx chat/truncate-requested-id step-id)
                            (sx/attrs "graphite-chat__user-action-item" :folioUserActionItem))
         (:truncate copy)])]]))

(def ^:private default-copy
  {:message-actions "Message actions"
   :fork "Fork from here"
   :regenerate "Regenerate from here"
   :retry "Try again"
   :truncate "Truncate from here"
   :truncate-title "Truncate conversation?"
   :truncate-message "Delete this user message and everything after it. Content already extracted to the knowledge graph will not be deleted."
   :cancel "Cancel"
   :confirm-truncate "Truncate"
   :truncating "Truncating…"
   :tool-details "Tool details"
   ;; A row that reports an event rather than naming a tool: what happened, with
   ;; the Thread or artifact as the detail beside it.
   :tool-event-spawned "Spawned"
   :tool-event-sent "Sent to"
   :tool-event-viewed "Viewed"
   :tool-event-rendered "Rendered"})

(defn- truncate-confirmation
  [pending? busy? ctx copy]
  (when pending?
    [:div
     (sx/merge-ui-attrs {:role "presentation"
                         :data-state (if busy? "busy" "confirm")}
                        (sx/attrs "graphite-chat__truncate-confirm-overlay" :folioTruncateOverlay))
     [:section
      (sx/merge-ui-attrs {:role "alertdialog"
                          :aria-modal "true"
                          :aria-labelledby "conversation-truncate-title"}
                         (sx/attrs "graphite-chat__truncate-confirm-panel" :folioTruncatePanel))
      [:h2
       (sx/merge-ui-attrs {:id "conversation-truncate-title"}
                          (sx/attrs "graphite-chat__truncate-confirm-title" :folioTruncateTitle))
       (:truncate-title copy)]
      [:p (sx/attrs "graphite-chat__truncate-confirm-message" :folioTruncateMessage)
       (:truncate-message copy)]
      [:div (sx/attrs "graphite-chat__truncate-confirm-actions" :folioTruncateActions)
       [:button
        (sx/merge-ui-attrs (with-action {:type "button" :disabled busy?}
                             ctx chat/truncate-cancelled-id)
                           (sx/attrs "graphite-chat__truncate-confirm-cancel" :folioTruncateCancel))
        (:cancel copy)]
       [:button
        (sx/merge-ui-attrs (with-action {:type "button" :disabled busy? :auto-focus true}
                             ctx chat/truncate-confirmed-id)
                           (sx/attrs "graphite-chat__truncate-confirm-submit" :folioTruncateSubmit))
        (if busy? (:truncating copy) (:confirm-truncate copy))]]]]))

#?(:cljs
   (defn- invoke-link-action!
     [action dom-event]
     (.preventDefault dom-event)
     (action dom-event))
   :clj
   (defn- invoke-link-action!
     [_action _dom-event]
     nil))

(def ^:private external-link-attrs
  "An external destination leaves the page whenever the host offers no native
   action for it, so the browser tab it opens must not control this one."
  {:target "_blank" :rel "noopener noreferrer"})

(defn- link-target
  [attrs]
  (let [target (:href attrs)]
    (when (and (string? target) (not (str/blank? target)))
      target)))

(defn markdown-link-node
  "Render one Markdown anchor. The destination's kind, not an upstream label,
   decides the element: a local destination the host cannot act on - and any
   destination the client refuses to classify - stays inert rather than
   becoming a live href."
  [{:keys [attrs children]} {:keys [resolve-action workspace-only?]}]
  (let [target (link-target attrs)
        classified (chat/destination-kind target)
        kind (if (and workspace-only? (not= :workspace-file classified)) :unknown classified)
        action (when resolve-action (resolve-action {:kind kind :target target}))
        interactive-local? (contains? #{:workspace-file :local-service} kind)
        external? (= :external kind)
        anchor-attrs (cond-> attrs
                       external? (merge external-link-attrs))
        on-click (when action #(invoke-link-action! action %))]
    (cond
      (and interactive-local? action)
      (into [:button (-> attrs
                         (dissoc :href :target :rel)
                         (assoc :type "button"
                                :on-click on-click))]
            children)

      interactive-local?
      (into [:span (-> attrs
                       (dissoc :href :target :rel)
                       (assoc :aria-disabled "true"))]
            children)

      (and (= :app-route kind) action)
      (into [:a (assoc anchor-attrs :on-click on-click)] children)

      (= :app-route kind)
      (into [:span (-> attrs
                       (dissoc :href :target :rel)
                       (assoc :aria-disabled "true"))]
            children)

      (and external? action)
      (into [:a (assoc anchor-attrs :on-click on-click)] children)

      (contains? #{:external :anchor :mailto} kind)
      (into [:a anchor-attrs] children)

      :else
      (into [:span (-> attrs
                       (dissoc :href :target :rel)
                       (assoc :aria-disabled "true"))]
            children))))

(def ^:private markdown-styles
  (delay
    {:markdown-code (sx/attrs "graphite-chat__markdown-code" :folioMarkdownCode)
     :markdown-code-block (sx/attrs "graphite-chat__markdown-code-block" :folioMarkdownCodeBlock)
     :markdown-content (sx/attrs "graphite-chat__markdown-content" :folioMarkdownContent)
     :markdown-emphasis (sx/attrs "graphite-chat__markdown-emphasis" :folioMarkdownEmphasis)
     :markdown-heading-1 (sx/attrs "graphite-chat__markdown-heading-1" :folioMarkdownHeading1)
     :markdown-heading-2 (sx/attrs "graphite-chat__markdown-heading-2" :folioMarkdownHeading2)
     :markdown-heading-3 (sx/attrs "graphite-chat__markdown-heading-3" :folioMarkdownHeading3)
     :markdown-heading-4 (sx/attrs "graphite-chat__markdown-heading-4" :folioMarkdownHeading4)
     :markdown-link (sx/attrs "graphite-chat__markdown-link" :folioMarkdownLink)
     :markdown-list-item (sx/attrs "graphite-chat__markdown-list-item" :folioMarkdownListItem)
     :markdown-ordered-list (sx/attrs "graphite-chat__markdown-ordered-list" :folioMarkdownOrderedList)
     :markdown-paragraph (sx/attrs "graphite-chat__markdown-paragraph" :folioMarkdownParagraph)
     :markdown-pre (sx/attrs "graphite-chat__markdown-pre" :folioMarkdownPre)
     :markdown-quote (sx/attrs "graphite-chat__markdown-quote" :folioMarkdownQuote)
     :markdown-rule (sx/attrs "graphite-chat__markdown-rule" :folioMarkdownRule)
     :markdown-strong (sx/attrs "graphite-chat__markdown-strong" :folioMarkdownStrong)
     :markdown-table (sx/attrs "graphite-chat__markdown-table" :folioMarkdownTable)
     :markdown-table-cell (sx/attrs "graphite-chat__markdown-table-cell" :folioMarkdownTableCell)
     :markdown-table-head (sx/attrs "graphite-chat__markdown-table-head" :folioMarkdownTableHead)
     :markdown-table-header (sx/attrs "graphite-chat__markdown-table-header" :folioMarkdownTableHeader)
     :markdown-unordered-list (sx/attrs "graphite-chat__markdown-unordered-list" :folioMarkdownUnorderedList)}))

(defn markdown-presentation [] @markdown-styles)

(defn markdown-hiccup
  ([tree presentation] (markdown-hiccup tree presentation nil))
  ([tree presentation resolve-action]
   (markdown/render tree {:presentation presentation
                          :render-link #(markdown-link-node % {:resolve-action resolve-action})})))

(defn- message-markdown [tree {:keys [resolve-link-action t]}]
  (markdown/render tree {:presentation (markdown-presentation)
                         :render-block (chat/copyable-block icons/icon t)
                         :render-link #(markdown-link-node % {:resolve-action resolve-link-action})}))

(defn- conversation-anchor-attrs
  "The two ids a row answers to, and the server's own step id when it has one.

   `data-item-id` is the item's identity (`chat/item-id`): what an
   upsert merges on and what a host points at to mean *this item*.
   `data-row-id` is where the row stands in the Thread (`session.row`), which is
   what a Thread reference lands on. They are separate facts and a tool row reads
   differently in each — its node id is the bare tool call, its row address is
   `<thread>/<turn>/<round>/assistant/tool/<call>`."
  [item]
  (cond-> {:data-item-type (attr-value (:type item))
           :data-item-id (chat/item-id item)}
    (chat/row-id item)
    (assoc :data-row-id (chat/row-id item))
    (:step-id item) (assoc :data-step-id (attr-value (:step-id item)))))

(defn- render-unknown-item
  [item]
  [:div (merge {:class "message"} (conversation-anchor-attrs item))
   [:div {:class "message-content"} (pr-str item)]])

(defn- user-content-node
  "Markdown content node for a user item whose projection has arrived. Returns
   nil when no projection is present, so the shared renderer keeps its
   plain-text fallback (e.g. the optimistic pre-upsert echo)."
  [item ctx]
  (when-let [tree (:content-hiccup item)]
    [:div
     (sx/merge-ui-attrs {:class "message-content"
                         :data-markdown "markdown"
                         :data-markdown-source (or (:content item) "")}
                        (sx/attrs "graphite-chat__user-content" :folioMessageContent (when (:mobile? ctx) :mobileFolioText)))
     (chat/user-references (message-markdown tree ctx) ctx)]))

(defn- render-sent-annotations
  "The annotations one sent message carried.

  `render-annotations` is the host's dock component (a cljs view that lists the
  annotations and jumps back to the passage each one marks); without it the
  renderer keeps this plain disclosure, so the pure Hiccup leaf never depends on
  a browser callback."
  [notes t render-annotations]
  (if render-annotations
    (render-annotations notes)
    (disclosure-node
     {:trigger-children
      (list
       (component/disclosure-chevron {:width 12 :height 12})
       (if t
         (t :annotation/sent-count (count notes))
         (str "Sent annotations · " (count notes))))
      :panel-children
      (for [{:keys [id quote comment]} notes]
        ^{:key id} [:div [:blockquote quote]
                    [:p {:style {:white-space "pre-wrap"}} comment]])})))

(defn- render-user-item
  [item {:keys [active-thread-id read-only? copy truncate-supported? truncate-disabled? t
                render-annotations on-open-thread] :as ctx}]
  (let [step-id (:step-id item)
        ;; The one chip rule, shared with the tool rows: the handle the press
        ;; opens, and the live title when this reader holds the Thread. A message
        ;; from a Thread that has no handle keeps its text and offers no chip.
        sender (chat/thread-chip (:thread-peeks ctx)
                                 (session-state/thread-reference-from-source (:source item)))
        {:keys [content images streaming? status]} item
        actions (cond-> (item-actions (:actions item) ctx copy)
                  (and (not read-only?) step-id
                       (not (contains? #{:pending "pending"} (:status item))))
                  (conj (user-action-menu active-thread-id step-id ctx copy
                                          truncate-supported? truncate-disabled?)))
        bubble-parts
        [(render-user-images images)
         (or (user-content-node item ctx)
             [:div (sx/merge-ui-attrs {:class "message-content"} (sx/attrs "graphite-chat__user-content" :folioMessageContent (when (:mobile? ctx) :mobileFolioText)))
              (chat/user-references (or content "") ctx)])
         (when-let [notes (seq (:annotations item))]
           (render-sent-annotations notes t render-annotations))
         (when (or streaming? status)
           [:div (sx/merge-ui-attrs {:class "message-status"
                                     :data-status (some-> status name)}
                                    (sx/attrs "graphite-chat__user-status" :folioMessageStatus))
            (if streaming? "Sending..." (or (status-label status) ""))])
         (message-actions-node actions (sx/attrs "graphite-chat__user-message-actions" :folioUserMessageActions (when (:mobile? ctx) :mobileFolioUserMessageActions)))]
        bubble
        (into [:div.message.user
               (sx/merge-ui-attrs (conversation-anchor-attrs item) (sx/attrs "graphite-chat__user-message" :folioUserMessage (when (:mobile? ctx) :mobileFolioUserMessage)))
               ;; The sender chip is inside the bubble but painted outside it: an
               ;; absolutely positioned child of the bubble anchors to the
               ;; bubble's own box, so it lines up with the bubble's left edge
               ;; without a wrapper reproducing the bubble's width or alignment.
               (when sender
                 ;; The pointer wiring belongs to the chip, not to the message:
                 ;; the peek opens where the reference is, and a reader hovering
                 ;; the bubble itself is reading, not asking who sent it.
                 [:div (sx/merge-ui-attrs (merge
                                           {:class "message-sender"}
                                           (thread-chip-hover-attrs
                                            (get (:thread-peeks ctx) (:thread sender))
                                            (:on-thread-peek ctx)
                                            (:on-thread-peek-leave ctx)))
                                          (sx/attrs "graphite-chat__user-sender"))
                  ;; The dot is the sending Thread's own state — running, or
                  ;; settled activity this browser has not read — read exactly as
                  ;; the list reads it, so a chip and a row cannot disagree.
                  (attention-view/indicator
                   false copy
                   (:attention (get (:thread-peeks ctx) (:thread sender))))
                  (chat/thread-reference sender "graphite-chat__user-sender-ref" on-open-thread
                                         (chat/from-source (:source item)))])]
              bubble-parts)]
    (if (:thread sender)
      ;; The wrapper only reserves the room the chip paints in; everything else
      ;; about the message stays the bubble's own layout.
      [:div (sx/merge-ui-attrs {:class "message-stack" :data-sender-thread (:thread sender)}
                               (sx/attrs "graphite-chat__user-stack"))
       bubble]
      bubble)))

(defn assistant-content-node
  ([item derived-error-text]
   (assistant-content-node item derived-error-text nil))
  ([item derived-error-text ctx]
   (let [content-text (or (:content item) "")
         tree (:content-hiccup item)
         content-attrs (fn [attrs style]
                         (sx/merge-ui-attrs
                          (cond-> (assoc attrs :class "message-content")
                            (and (not derived-error-text) (or tree (seq content-text)))
                            (assoc :data-reply-body (or (:reply-start-id item) (:id item) (:step-id item))))
                          style))]
     (cond
       derived-error-text
       [:div (content-attrs {} (sx/attrs "graphite-chat__message-content" :folioMessageContent (when (:mobile? ctx) :mobileFolioText))) derived-error-text]

       (:streaming? item)
       [:div
        (content-attrs {:data-markdown "plain"
                        :data-markdown-source content-text
                        :data-streaming "true"}
                       (sx/attrs "graphite-chat__message-content" :folioMessageContent (when (:mobile? ctx) :mobileFolioText)))
        content-text]

       tree
       [:div
        (content-attrs {:data-markdown "markdown"
                        :data-markdown-source content-text
                        :data-streaming "false"}
                       (sx/attrs "graphite-chat__markdown-content" :folioMarkdownContent (when (:mobile? ctx) :mobileFolioText)))
        (chat/assistant-body item (message-markdown tree ctx))]

       :else
       [:div
        (content-attrs {:data-markdown "plain-fallback"
                        :data-markdown-source content-text
                        :data-streaming "false"}
                       (sx/attrs "graphite-chat__message-content" :folioMessageContent (when (:mobile? ctx) :mobileFolioText)))
        content-text]))))

(defn- regenerate-button
  [active-thread-id step-id ctx]
  (when step-id
    [:button
     (sx/merge-ui-attrs (with-action {:class "regenerate-btn"
                                      :type "button"
                                      :title "Regenerate from here"
                                      :aria-label "Regenerate from here"
                                      :data-action chat/regenerate-action
                                      :data-thread-id (attr-value active-thread-id)
                                      :data-step-id (attr-value step-id)}
                          ctx chat/regenerate-requested-id step-id)
                        (sx/attrs "graphite-chat__action-button" :folioActionButton))
     (icons/icon :rotate-ccw {:size 14})]))

(defn- copy-step-button
  [active-thread-id step-id copied-step-reference ctx]
  (when step-id
    (let [copy-ref (chat/step-reference active-thread-id step-id)
          copied? (= copy-ref copied-step-reference)]
      [:button
       (sx/merge-ui-attrs (with-action {:type "button"
                                        :class ["copy-step-id-btn" (when copied? "copied")]
                                        :title "Copy step reference"
                                        :aria-label "Copy step reference"
                                        :data-action chat/copy-step-reference-action
                                        :data-thread-id (attr-value active-thread-id)
                                        :data-step-id (attr-value step-id)
                                        :data-step-reference (attr-value copy-ref)
                                        :data-state (if copied? "copied" "idle")}
                            ctx chat/copy-step-reference-requested-id step-id)
                          (sx/attrs "graphite-chat__action-button" :folioActionButton))
       (if copied?
         [:span (sx/merge-ui-attrs {:class "copy-feedback-icon-check"}
                                   (sx/attrs "graphite-chat__copy-confirmation-icon" :folioCopyConfirmationIcon))
          (icons/icon :check {:size 14})]
         [:span (sx/merge-ui-attrs {:class "copy-feedback-icon-copy"}
                                   (sx/attrs "graphite-chat__copy-icon" :folioCopyIcon))
          (icons/icon :copy {:size 14})])])))

(defn- retry-button
  [active-thread-id step-id ctx]
  [:button
   (sx/merge-ui-attrs (with-action {:class "retry-btn"
                                    :type "button"
                                    :data-action chat/retry-action
                                    :data-thread-id (attr-value active-thread-id)
                                    :data-step-id (attr-value step-id)}
                        ctx chat/retry-requested-id step-id)
                      (sx/attrs "graphite-chat__retry-button" :folioRetryButton))
   (or (get-in ctx [:copy :retry]) "Try Again")])

(defn- assistant-error-detail-node
  [lines]
  (when (seq lines)
    [:div (sx/attrs "assistant-error-detail graphite-chat__assistant-error-detail" :folioInlineErrorDetail)
     (into [:<>] (for [line lines] [:div line]))]))

(defn- error-detail-lines
  "The reader-safe lines shown under a failed item's message: the host's, or the
   item's own `:error-detail` (the wire field a host-less surface may still send)."
  [item presentation]
  (or (not-empty (:detail-lines presentation))
      (when-let [detail (some-> (:error-detail item) str str/trim not-empty)]
        [detail])))

(defn- render-assistant-item
  [item {:keys [active-thread-id copied-step-reference read-only? copy t known-message?] :as ctx}]
  (let [step-id (:step-id item)
        retryable-error? (chat/retryable-assistant-error? item)
        {:keys [content error receiving-assistant-output? step-usage]} item
        {:keys [phase-value badge-class message-class label]}
        (assistant-phase-meta (:phase item))
        assistant-attrs (cond-> (sx/merge-ui-attrs (assoc (conversation-anchor-attrs item)
                                                          :class message-class)
                                                   (sx/attrs "graphite-chat__assistant-message" :folioAssistantMessage))
                          step-id (assoc :data-step-id (attr-value step-id))
                          phase-value (assoc :data-phase phase-value))
        derived-error-text (chat/derived-assistant-error-text item)
        presentation (when (and error t known-message?)
                       (thread-error/presentation t known-message? item))
        localized-error (:text presentation)
        detail-lines (when localized-error
                       (error-detail-lines item presentation))
        actions (cond-> (if read-only? [] (item-actions (:actions item) ctx copy))
                  (and (not read-only?) step-id (not retryable-error?))
                  (conj (regenerate-button active-thread-id step-id ctx))
                  step-id
                  (conj (copy-step-button active-thread-id step-id
                                          copied-step-reference
                                          ctx)))]
    [:div assistant-attrs
     (when label
       [:div (sx/merge-ui-attrs {:class badge-class} (sx/attrs "graphite-chat__phase-badge" :folioPhaseBadge))
        label])
     (when-not localized-error
       ((or (:wrap-review-body item) identity)
        (or (assistant-content-node item derived-error-text ctx)
            [:div.message-content (or content "")])))
     (when-let [text (step-token-info-text step-usage)]
       [:div.step-token-info (sx/attrs "graphite-chat__token-info" :folioTokenInfo) text])
     (if localized-error
       [:div (sx/attrs "tool-result-error-message graphite-chat__assistant-error" :folioInlineError)
        localized-error
        (assistant-error-detail-node detail-lines)]
       (when (and error (not (and retryable-error? (not read-only?))))
         [:div (sx/attrs "tool-result-error-message graphite-chat__assistant-error" :folioInlineError)
          (if (string? error) error "Assistant failed")
          (assistant-error-detail-node (error-detail-lines item nil))]))
     ;; The shared retry button reuses this item's step id, so an item without one
     ;; (a round-level failure) retries through the host's actions instead.
     (when (and retryable-error? step-id (not read-only?))
       (retry-button active-thread-id step-id ctx))
     (when receiving-assistant-output?
       [:div (sx/attrs "message-status graphite-chat__assistant-status" :folioMessageStatus)
        "Thinking..."])
     (message-actions-node actions (sx/attrs "graphite-chat__message-actions" :folioMessageActions (when (:mobile? ctx) :mobileFolioMessageActions)))]))

(def ^:private tool-event-icon
  "One glyph per event kind. The verb says what happened; the glyph says what
   kind of thing it happened to."
  {:spawned :git-branch
   :sent :send
   :viewed :image
   :rendered :image})

(def ^:private tool-event-object
  "What the row names after its verb: a Thread for a collaboration event, the
   artifact itself for a media event. It is the reference, never the payload —
   what a message said or what a Thread was told to do reads in Details."
  {:spawned :thread
   :sent :thread
   :viewed :summary
   :rendered :summary})

(defn- tool-event-verb
  [copy event]
  (or (get copy (keyword (str "tool-event-" (name event))))
      ;; An event kind this surface does not know still has to say something.
      (name event)))

(defn- compact-tool-item
  [{:keys [tool arguments content-items success status duration-ms] :as item}]
  (let [text-content (->> content-items
                          (filter #(= "inputText" (:type %)))
                          (map :text)
                          (remove str/blank?)
                          (str/join "\n"))]
    (case (:type item)
      :tool item
      :codex-dynamic-tool
      {:type :tool
       :tool tool
       :arg arguments
       :result (when-not (str/blank? text-content) text-content)
       :status (if (and (= status :completed) (false? success))
                 :failed
                 status)
       :duration-ms duration-ms
       :step-id (:step-id item)
       :token-usage (:token-usage item)}
      :codex-code-mode
      {:type :tool
       :tool "Code Mode"
       :arg (:source item)
       :result (:output item)
       :status status
       :duration-ms duration-ms
       :step-id (:step-id item)}
      :codex-command
      {:type :tool
       :tool "command"
       :arg {:command (:command item)}
       :result (:output item)
       :status (if (and (= status :completed)
                        (some? (:exit-code item))
                        (not (zero? (:exit-code item))))
                 :failed
                 status)
       :duration-ms duration-ms
       :step-id (:step-id item)}
      :codex-file-change
      {:type :tool
       :tool "file_change"
       :arg {:file-path (:file-path item)}
       :ui-diff {:available? true
                 :enhanceable? false
                 :old ""
                 :new (:patch item)}
       :status status
       :duration-ms duration-ms
       :step-id (:step-id item)}
      nil)))

(defn- tool-step-attrs
  [item]
  (conversation-anchor-attrs item))

(defn embedded-activity-preview
  "Returns the compact live activity text for an embedded tool run. Backends
   may project either a ready-to-display string or the latest child item."
  [{:keys [latest-activity-preview latest-activity]}]
  (let [text (cond
               (string? latest-activity-preview) latest-activity-preview
               (#{:tool "tool"} (:type latest-activity)) (some-> (:tool latest-activity) tool-header-text)
               :else (:content latest-activity))]
    (not-empty (some-> text str str/trim))))

(defn- structured-user-error
  [user-error]
  [:div (sx/merge-ui-attrs {:class ["message" "user-error"]} (sx/attrs "graphite-chat__tool-error-record" :folioErrorRecord))
   [:div (sx/attrs "user-error-header graphite-chat__tool-error-label" :folioErrorLabel)
    "Environment Error"]
   [:div (sx/attrs "user-error-message graphite-chat__tool-error-text" :folioErrorText)
    (:message user-error)]
   (when (seq (:suggestion user-error))
     [:div (sx/attrs "user-error-suggestion graphite-chat__tool-error-suggestion" :folioErrorSuggestion)
      (:suggestion user-error)])])

(defn- tool-error-message
  [error]
  [:div (sx/attrs "tool-result-error-message graphite-chat__tool-error-text" :folioErrorText)
   (if (and (map? error) (seq (:message error)))
     (:message error)
     (str error))])

(defn- enum-keyword [value]
  (cond
    (keyword? value) value
    (string? value) (keyword value)
    :else nil))

(defn- render-syntax-segments
  [segments]
  (map-indexed
   (fn [index {:keys [text role]}]
     (let [role (enum-keyword role)]
       (with-meta
         (if role
           [:span (sx/merge-ui-attrs {:class (str "syntax-diff-" (name role))
                                      :data-diff-role (name role)}
                                     (sx/attrs (str "graphite-chat__syntax-diff-" (name role)) (case role
                                                                                              :add :folioSyntaxDiffAdd
                                                                                              :remove :folioSyntaxDiffRemove
                                                                                              :change :folioSyntaxDiffChange
                                                                                              :meta :folioSyntaxDiffMeta
                                                                                              :cyan :folioSyntaxDiffCyan
                                                                                              :muted :folioSyntaxDiffMuted
                                                                                              :line-number :folioSyntaxDiffLineNumber
                                                                                              nil)))
            text]
           [:span text])
         {:key index})))
   segments))

(defn- render-legacy-syntax-diff
  [syntax-diff]
  [:div (sx/merge-ui-attrs {:class "syntax-diff"
                            :data-diff-render "difftastic"}
                           (sx/attrs "graphite-chat__syntax-diff" :folioSyntaxDiff))
   [:div (sx/attrs "syntax-diff-head graphite-chat__syntax-diff-head" :folioSyntaxDiffHead)
    [:div "Before"]
    [:div "After"]]
   (for [[index row] (map-indexed vector (:rows syntax-diff))]
     (with-meta
       (case (enum-keyword (:kind row))
         :header
         [:div (sx/attrs "syntax-diff-header graphite-chat__syntax-diff-header" :folioSyntaxDiffHeader)
          (render-syntax-segments (:content row))]

         :ellipsis
         [:div (sx/attrs "syntax-diff-ellipsis graphite-chat__syntax-diff-ellipsis" :folioSyntaxDiffEllipsis)
          "…"]

         [:div (sx/attrs "syntax-diff-row graphite-chat__syntax-diff-row" :folioSyntaxDiffRow)
          [:pre (sx/attrs "syntax-diff-cell graphite-chat__syntax-diff-cell" :folioSyntaxDiffCell)
           (render-syntax-segments (:left row))]
          [:pre (sx/attrs "syntax-diff-cell graphite-chat__syntax-diff-cell" :folioSyntaxDiffCell)
           (render-syntax-segments (:right row))]])
       {:key index}))])

(defn- review-gap-button
  [request-key gap-id direction title icon-name ctx]
  [:button
   (sx/merge-ui-attrs
    (with-action {:type "button"
                  :title title
                  :aria-label title
                  :data-action chat/expand-diff-gap-action
                  :data-gap-id gap-id
                  :data-direction (name direction)}
      ctx chat/expand-diff-gap-requested-id
      request-key gap-id direction)
    (sx/attrs "graphite-chat__review-diff-gap-button" :folioReviewDiffGapButton))
   (icons/icon icon-name {:size 13})])

(defn- render-review-gap
  [{:keys [id hidden-count left-count leading? trailing?]} request-key ctx]
  (let [hidden-count (or hidden-count left-count 0)]
    [:div
     (sx/merge-ui-attrs {:class "review-diff-gap"
                         :data-diff-row "gap"
                         :data-gap-id id
                         :data-hidden-lines hidden-count}
                        (sx/attrs "graphite-chat__review-diff-gap" :folioReviewDiffGap))
     (when-not leading?
       (review-gap-button request-key id :tail
                          "Show 20 preceding lines" :arrow-up ctx))
     [:button
      (sx/merge-ui-attrs
       (with-action {:type "button"
                     :data-action chat/expand-diff-gap-action
                     :data-gap-id id
                     :data-direction "all"}
         ctx chat/expand-diff-gap-requested-id
         request-key id :all)
       (sx/attrs "graphite-chat__review-diff-gap-label" :folioReviewDiffGapLabel))
      (str hidden-count " unchanged lines")]
     (when-not trailing?
       (review-gap-button request-key id :head
                          "Show 20 following lines" :arrow-down ctx))]))

(defn- render-review-line
  [row]
  [:div
   (sx/merge-ui-attrs (cond-> {:class "syntax-diff-row"
                               :data-diff-row "line"}
                        (:changed? row) (assoc :data-changed "true")
                        (:expanded-context? row) (assoc :data-expanded-context "true"))
                      (sx/attrs "graphite-chat__syntax-diff-row" :folioSyntaxDiffRow))
   [:pre (sx/attrs "syntax-diff-cell graphite-chat__syntax-diff-cell" :folioSyntaxDiffCell)
    (render-syntax-segments (:left row))]
   [:pre (sx/attrs "syntax-diff-cell graphite-chat__syntax-diff-cell" :folioSyntaxDiffCell)
    (render-syntax-segments (:right row))]])

(defn- render-review-diff
  [review-diff ui-diff context request-key ctx]
  (let [renderer (or (enum-keyword (:renderer review-diff)) :plain)
        rows (chat/expanded-review-rows review-diff ui-diff context)
        has-gaps? (some #(= :gap (enum-keyword (:kind %))) (:rows review-diff))]
    [:div (sx/merge-ui-attrs {:class "syntax-diff"
                              :data-diff-render (name renderer)}
                             (sx/attrs "graphite-chat__syntax-diff" :folioSyntaxDiff))
     (when (or (seq (:header review-diff)) has-gaps?)
       [:div (sx/merge-ui-attrs {:class "review-diff-toolbar"}
                                (sx/attrs "graphite-chat__review-diff-toolbar" :folioReviewDiffToolbar))
        (when (seq (:header review-diff))
          [:div (sx/merge-ui-attrs {:class "review-diff-file"}
                                   (sx/attrs "graphite-chat__review-diff-file" :folioReviewDiffFile))
           (render-syntax-segments (:header review-diff))])
        (when has-gaps?
          [:button
           (sx/merge-ui-attrs
            (with-action {:type "button"
                          :data-action chat/toggle-all-diff-context-action
                          :data-context-state (if (:all? context) "expanded" "collapsed")}
              ctx chat/toggle-all-diff-context-requested-id request-key)
            (sx/attrs "graphite-chat__review-diff-toggle-all" :folioReviewDiffToggleAll))
           (if (:all? context) "Collapse unchanged lines" "Show all lines")])])
     [:div (sx/attrs "syntax-diff-head graphite-chat__syntax-diff-head" :folioSyntaxDiffHead)
      [:div "Before"]
      [:div "After"]]
     (for [[index row] (map-indexed vector rows)]
       (with-meta
         (case (enum-keyword (:kind row))
           :gap (render-review-gap row request-key ctx)
           (render-review-line row))
         {:key (or (:id row) index)}))]))

(defn- render-plain-diff
  [ui-diff]
  [:div (sx/attrs "diff-split graphite-chat__tool-diff" :folioToolDiff)
   [:div (sx/attrs "diff-pane graphite-chat__tool-data" :folioToolData)
    [:div (sx/attrs "diff-pane-header graphite-chat__tool-data-label" :folioToolDataLabel)
     "Before"]
    [:pre (sx/attrs "diff-line graphite-chat__tool-code" :folioToolCode)
     (or (:old ui-diff) "")]]
   [:div (sx/attrs "diff-pane graphite-chat__tool-data" :folioToolData)
    [:div (sx/attrs "diff-pane-header graphite-chat__tool-data-label" :folioToolDataLabel)
     "After"]
    [:pre (sx/attrs "diff-line graphite-chat__tool-code" :folioToolCode)
     (or (:new ui-diff) "")]]])

(defn render-diff
  "Render the host-neutral diff viewer. Hosts provide already-computed diff
   data, local context state, a stable request key, and optional dispatch in
   the UI attrs map."
  [ui-diff diff-enhancement diff-context request-key ctx]
  (let [status (enum-keyword (:status diff-enhancement))]
    [:div {:class "diff-enhancement"
           :data-syntax-status (name (or status :idle))}
     (when (= :pending status)
       [:div (sx/merge-ui-attrs {:class "diff-enhancement-status"
                                 :role "status"}
                                (sx/attrs "graphite-chat__diff-enhancement-status" :folioDiffEnhancementStatus))
        "Enhancing with Difftastic…"])
     (cond
       (and (= :ready status) (map? (:review-diff diff-enhancement)))
       (render-review-diff (:review-diff diff-enhancement)
                           ui-diff diff-context request-key ctx)

       (and (= :ready status) (map? (:syntax-diff diff-enhancement)))
       (render-legacy-syntax-diff (:syntax-diff diff-enhancement))

       :else
       (render-plain-diff ui-diff))]))

(defn- render-arg-block
  [{:keys [label kind text lang]} show-label?]
  (let [pre-attrs (sx/merge-ui-attrs {:style {:white-space "pre-wrap"
                                              :overflow-wrap "anywhere"}}
                                     (sx/attrs "graphite-chat__tool-code" :folioToolCode))
        body (case kind
               :code [:pre pre-attrs
                      [:code {:class (str "language-" (or lang "text"))} text]]
               ;; Prose a call carried — a task, a message — is not code: it wraps
               ;; at the panel's width and keeps its line breaks.
               :text [:div (sx/attrs "tool-arg-text graphite-chat__tool-arg-text" :folioToolArgText)
                      text]
               [:pre pre-attrs text])]
    [:div (sx/merge-ui-attrs {:class "tool-arg-block"
                              :data-arg-kind (name kind)}
                             (sx/attrs "graphite-chat__tool-arg-block"))
     (when show-label?
       [:div (sx/merge-ui-attrs {:class "tool-arg-block-label"} (sx/attrs "graphite-chat__tool-arg-block-label"))
        label])
     body]))

(defn- render-arg-blocks
  [arg-blocks]
  (let [show-labels? (or (> (count arg-blocks) 1)
                         (not= "Args" (:label (first arg-blocks))))]
    (into [:div (sx/attrs "tool-arg graphite-chat__tool-data" :folioToolData)]
          (map-indexed
           (fn [index block]
             (with-meta
               (render-arg-block block show-labels?)
               {:key index})))
          arg-blocks)))

(defn- render-kernel-records
  [records ctx]
  (when (seq records)
    [:section (sx/merge-ui-attrs {:data-kernel-records true
                                  :data-recording "best-effort"}
                                 (sx/attrs "graphite-chat__tool-content" :folioToolContent))
     [:div (sx/attrs "graphite-chat__tool-meta" :folioToolMeta)
      "Collected attachments · best-effort; this is not a complete audit log."]
     (for [{:keys [event-id attachment media]} (sort-by :ordinal records)
           :let [kind (if media "image" (:kind attachment))]]
       ^{:key event-id}
       (disclosure-node
        {:attrs (sx/merge-ui-attrs {:data-kernel-record-id event-id
                                    :data-kernel-record-kind kind}
                                   (sx/attrs "graphite-chat__tool-group" :folioToolGroup))
         :button-attrs (sx/merge-ui-attrs {:data-action "kernel/toggle-attachment"}
                                          (sx/attrs "graphite-chat__tool-group-summary" :folioToolGroupSummary))
         :panel-attrs (sx/attrs "graphite-chat__tool-group-items" :folioToolGroupItems)
         :trigger-children
         (list
          (component/disclosure-chevron (sx/attrs "graphite-chat__tool-group-glyph" :disclosureGlyph))
          (case kind
            "diff" (str "Diff · " (:resolved-path attachment))
            "process" (str "Process · " (:process-id attachment)
                           " · " (:operation attachment)
                           " · " (:status attachment))
            "image" (str "Image · " (:name media))
            "Attachment"))
         :panel-children
         (list
          (case kind
            "diff"
            [:div {:data-diff-truncated (boolean (:truncated attachment))}
             (when (:truncated attachment)
               [:div (sx/merge-ui-attrs {:role "status"} (sx/attrs "graphite-chat__tool-meta" :folioToolMeta))
                "Partial diff: attachment was truncated; omitted content is unavailable."])
             (render-diff {:available? true :enhanceable? false
                           :old (:old attachment) :new (:new attachment)}
                          nil nil nil ctx)]

            "process"
            [:pre (sx/attrs "graphite-chat__tool-code" :folioToolCode)
             (pr-str (select-keys attachment [:process-id :operation :status]))]

            "image"
            (render-user-images [{:asset-id (:id media) :alt (:name media)}])

            nil))}))]))

(defn- render-tool-detail-body
  [{:keys [tool arg result ui-diff diff-enhancement diff-context diff-request-key
           user-error tool-result-error token-usage kernel-records]} ctx]
  (cond-> [(render-arg-blocks (chat/tool-arg-blocks tool arg))]
    (and (map? user-error) (seq (:message user-error)))
    (conj (structured-user-error user-error))

    (and (some? user-error)
         (not (and (map? user-error) (seq (:message user-error)))))
    (conj (tool-error-message user-error))

    (and (map? tool-result-error) (seq (:message tool-result-error)))
    (conj (tool-error-message tool-result-error))

    (and tool-result-error
         (not (and (map? tool-result-error) (seq (:message tool-result-error)))))
    (conj (tool-error-message tool-result-error))

    (and (map? ui-diff) (:available? ui-diff))
    (conj (render-diff ui-diff diff-enhancement diff-context diff-request-key ctx))

    (and (seq result)
         (not user-error)
         (not tool-result-error)
         (not (and (map? ui-diff) (:available? ui-diff))))
    (conj [:div (sx/attrs "tool-result graphite-chat__tool-data" :folioToolData)
           [:pre (sx/attrs "graphite-chat__tool-code" :folioToolCode) result]])

    (seq kernel-records)
    (conj (render-kernel-records kernel-records ctx))

    token-usage
    (conj [:div (sx/attrs "tool-token-info graphite-chat__token-info" :folioTokenInfo)
           (str "tiktoken: in " (get token-usage :input-tokens 0)
                " - out " (get token-usage :output-tokens 0))])))

(defn- render-embedded-tool-item
  [item tool-item {:keys [on-inspect-subthread]}]
  (let [sub-thread-id (:sub-thread-id item)
        status (some-> (:status item) name)
        inspectable? (and (not (str/blank? sub-thread-id)) (some? on-inspect-subthread))
        activity (embedded-activity-preview item)
        preview (or activity
                    (case status
                      "pending" "Waiting to start"
                      "queued" "Waiting to start"
                      "running" "Starting…"
                      "failed" "Failed"
                      "completed" "Completed"
                      nil))]
    [:div (sx/merge-ui-attrs (assoc (tool-step-attrs item)
                                    :class ["message" "tool" "tool-compact"])
                             (sx/attrs "graphite-chat__compact-tool" :folioCompactTool))
     [:button
      (sx/merge-ui-attrs
       {:class "tool-embedded-trigger"
        :type "button"
        :data-action "inspect-subthread"
        :data-sub-thread-id sub-thread-id
        :data-status status
        :disabled (not inspectable?)
        :on-click (when inspectable?
                    (fn [_event]
                      (on-inspect-subthread
                       {:thread-id sub-thread-id
                        :tool (:tool tool-item)
                        :owner-tool-use-id (:tool-use-id item)})))}
       (sx/attrs "graphite-chat__embedded-tool-trigger" :folioEmbeddedToolTrigger))
      [:span (sx/attrs "tool-compact-label graphite-chat__tool-label" :folioToolLabel)
       (tool-header-text (:tool tool-item))]
      (when (and activity status)
        [:span (sx/attrs "tool-compact-meta graphite-chat__tool-meta" :folioToolMeta)
         (str " - " status)])
      (when preview
        [:span (sx/merge-ui-attrs {:class "tool-embedded-preview"
                                   :title preview}
                                  (sx/attrs "graphite-chat__embedded-tool-preview" :folioEmbeddedToolPreview))
         preview])
      (when inspectable?
        [:span (sx/merge-ui-attrs {:class "tool-embedded-open"
                                   :aria-hidden "true"}
                                  (sx/attrs "graphite-chat__embedded-tool-open" :folioEmbeddedToolOpen))
         "↗"])]]))

(defn- render-compact-tool-item
  [item {:keys [active-thread-id collapsed-tool-sections diff-enhancements diff-context
                read-only? on-open-thread copy]
         :as opts}]
  (let [tool-item (compact-tool-item item)
        diff-request-key (chat/diff-request-key active-thread-id tool-item)
        tool-item (assoc tool-item
                         :diff-request-key diff-request-key
                         :diff-enhancement
                         (chat/diff-enhancement active-thread-id diff-enhancements tool-item)
                         :diff-context
                         (chat/diff-context-for diff-context diff-request-key))
        step-id (chat/item-id item)
        {:keys [arg-summary result-preview error? pending? running? duration-label]}
        (chat/compact-summary tool-item)
        details-expanded? (boolean
                           (chat/tool-section-expanded?
                            collapsed-tool-sections
                            item
                            :details
                            error?))
        detail-section-key (chat/tool-section-key item :details)
        learner-answer? (contains? #{:learner-answer "learner-answer"}
                                   (:tool-kind tool-item))
        ;; An event row speaks in the conversation's voice: a glyph and a verb
        ;; say what happened, the Thread it happened to is the reference chip, and
        ;; the args are the detail under both. A log row names the tool that ran,
        ;; because a log row is one of many and has no story of its own.
        event (chat/item-event tool-item)
        summary-text (if learner-answer?
                       (or (:display-summary tool-item) arg-summary)
                       (str (tool-header-text (:tool tool-item))
                            (when (seq arg-summary)
                              (str " " arg-summary))))
        chip-node (when-let [ref (chat/tool-thread-ref tool-item)]
                    ;; A tool that names a Thread offers it: the spawn row opens
                    ;; what it made, a send row opens where it wrote, and a read
                    ;; or list row says which Thread it read. The chip is the same
                    ;; one a sender paints — one reference, one rule about which
                    ;; title wins — so the two directions cannot name the same
                    ;; Thread differently. Hovering it shows the same peek card;
                    ;; there is no origin to land on, because this row *is* the
                    ;; origin. Its dot is the same one the Thread list paints, so
                    ;; "did what I spawned finish" is answered here instead of by
                    ;; opening the list.
                    (let [thread-peek (get (:thread-peeks opts) (:thread ref))
                          chip (chat/thread-chip (:thread-peeks opts) ref)]
                      (when chip
                        [:span (merge (sx/merge-ui-attrs {:class "tool-thread-ref"}
                                                         (sx/attrs "graphite-chat__tool-thread-ref"))
                                      (thread-chip-hover-attrs
                                       thread-peek
                                       (:on-thread-peek opts)
                                       (:on-thread-peek-leave opts)))
                         (attention-view/indicator false copy (:attention thread-peek))
                         (chat/thread-reference chip "graphite-chat__tool-thread-ref" on-open-thread nil)])))
        ;; An event row names its reference, never its payload: a send shows who
        ;; it went to, a spawn shows what it created, and the words themselves
        ;; read in Details. A log row separates its trailing markers with a dash
        ;; because it is one inline sentence; an event row is a flex line whose
        ;; gaps already say where one part ends.
        meta-sep (if event "" " - ")
        meta-node (fn [text]
                    [:span (sx/attrs "tool-compact-meta graphite-chat__tool-meta" :folioToolMeta)
                     (str meta-sep text)])
        meta-nodes
        (list
         (when error? (meta-node "error"))
         (when pending? (meta-node "pending"))
         (when running? (meta-node "running..."))
         (when duration-label (meta-node duration-label))
         ;; An event row already said what it did; the committed receipt it would
         ;; preview here is transport, and stays in Details.
         (when (and (not event) (not error?) result-preview)
           (meta-node result-preview)))]
    (if (or (:sub-thread-id item)
            (contains? #{:subthread "subthread"} (:tool-kind item)))
      (render-embedded-tool-item item tool-item opts)
      (if learner-answer?
        [:div (sx/merge-ui-attrs (assoc (tool-step-attrs item)
                                        :class ["message" "tool" "tool-compact"
                                                "learner-answer"])
                                 (sx/attrs "graphite-chat__compact-tool" :folioCompactTool))
         [:div (sx/merge-ui-attrs {:class ["tool-content" "learner-answer-content"]}
                                  (sx/attrs "graphite-chat__tool-content" :folioToolContent))
          [:div (sx/attrs "tool-result graphite-chat__tool-data" :folioToolData)
           (or (message-markdown (:content-hiccup tool-item) opts)
               [:pre (sx/attrs "graphite-chat__tool-code" :folioToolCode)
                (:display-detail tool-item)])]]]
        (disclosure-node
         {:open? details-expanded?
        ;; Toggling stays the host's: the section key is the same one the row's
        ;; `data-action` used to carry, so a diff still requests its
        ;; enhancement the same way.
          :on-open-change (fn [_next]
                            (dispatch! opts
                                       chat/toggle-tool-section-requested-id
                                       detail-section-key item details-expanded?))
        ;; A closed row builds nothing: tool detail can be a diff or a whole
        ;; attachment list, and nobody asked for it yet.
          :keep-mounted? false
          :attrs (sx/merge-ui-attrs (cond-> (assoc (tool-step-attrs item)
                                                   :class (if event
                                                            ["message" "tool" "tool-event"]
                                                            ["message" "tool" "tool-compact"]))
                                      event (assoc :data-tool-event (name event))
                                      error? (assoc :data-error "true"))
                                    (if event (sx/attrs "graphite-chat__standalone-tool" :folioStandaloneTool) (sx/attrs "graphite-chat__compact-tool" :folioCompactTool)))
        ;; The chevron is the row's whole affordance, so the button carries the
        ;; words a person hears: a glyph alone would have no name.
          :button-attrs (sx/merge-ui-attrs {:class "tool-toggle"
                                            :title (or (:tool-details copy) "Tool details")
                                            :aria-label (or (:tool-details copy) "Tool details")}
                                           (sx/attrs "graphite-chat__tool-toggle" :folioToolToggle))
          :trigger-children
          (list (component/disclosure-chevron
                 (sx/attrs "graphite-chat__tool-toggle-glyph" :disclosureGlyph)))
          :body-children
          (list
           [:div (sx/attrs "tool-compact-top graphite-chat__tool-top" :folioToolTop)
            (when event
              [:span (sx/attrs "tool-event-glyph graphite-chat__standalone-tool-glyph" :folioStandaloneToolGlyph)
               (icons/icon (get tool-event-icon event :sparkles) {:size 13})])
            [:div (sx/attrs "tool-compact-summary graphite-chat__tool-summary" :folioToolSummary)
             (if event
               (list
                [:span (sx/attrs "tool-event-verb graphite-chat__standalone-tool-verb" :folioStandaloneToolVerb)
                 (tool-event-verb copy event)]
                (when (= :summary (get tool-event-object event))
                  (when (seq arg-summary)
                    [:span (sx/merge-ui-attrs {:class "tool-event-object"}
                                              (sx/attrs "graphite-chat__standalone-tool-object" :folioStandaloneToolObject))
                     arg-summary]))
                chip-node)
               (list
                [:span (sx/attrs "tool-compact-label graphite-chat__tool-label" :folioToolLabel)
                 summary-text]
                chip-node))
             meta-nodes]
          ;; Actions sit on the right and appear on hover or focus, the way a
          ;; message's own actions already do.
            (when (and (not read-only?) (not learner-answer?))
              [:span (sx/attrs "graphite-chat__tool-actions" :folioToolActions)
               (regenerate-button active-thread-id step-id opts)])]
           (render-user-images (:images tool-item) :tool))
          :panel-attrs (sx/attrs "tool-content graphite-chat__tool-content" :folioToolContent)
        ;; The panel's children are a flat run of nodes, never one node holding a
        ;; sequence of them: a detail body is already a list of whatever the tool
        ;; has to show, and handing that list over as a single child would read to
        ;; the renderer as an element whose head is a vector, not as hiccup.
          :panel-children
          (when details-expanded?
            (if-let [display-detail (:display-detail tool-item)]
              [[:div (sx/attrs "tool-result graphite-chat__tool-data" :folioToolData)
                (or (message-markdown (:content-hiccup tool-item) opts)
                    [:pre (sx/attrs "graphite-chat__tool-code" :folioToolCode) display-detail])]]
              (render-tool-detail-body tool-item opts)))})))))

(defn- auxiliary-record
  [{:keys [type status] :as item} label body]
  [:div
   (sx/merge-ui-attrs (cond-> (assoc (conversation-anchor-attrs
                                      (assoc item :type (or type :runtime)))
                                     :class "message")
                        status (assoc :data-status (attr-value status)))
                      (sx/attrs "graphite-chat__aux-record" :folioAuxRecord))
   [:div (sx/attrs "aux-record-label graphite-chat__aux-label" :folioAuxLabel) label]
   [:div (sx/attrs "aux-record-body graphite-chat__aux-body" :folioAuxBody) body]
   (when status
     [:div (sx/attrs "tool-token-info graphite-chat__aux-meta" :folioAuxMeta)
      (attr-value status)])])

(defn- render-kernel-process-notification
  [item]
  (auxiliary-record
   (assoc item :type :runtime)
   "Runner process notification"
   [:pre (sx/merge-ui-attrs {:data-message-source "kernel_process"}
                            (sx/attrs "graphite-chat__tool-code" :folioToolCode))
    (:content item)]))

(defn- render-agent-message
  [item]
  (auxiliary-record
   (assoc item :type :runtime)
   "Agent message · non-human source"
   [:div (sx/merge-ui-attrs {:data-message-source "agent_rlm"
                             :data-sender-agent-id (:sender-agent-id item)
                             :data-message-id (:message-id item)}
                            (sx/attrs "graphite-chat__aux-text" :folioAuxText))
    (when (:sender-agent-id item)
      [:div (sx/attrs "graphite-chat__aux-meta" :folioAuxMeta)
       (str "From " (:sender-agent-id item))])
    (when (:message-id item)
      [:code (sx/attrs "graphite-chat__aux-meta" :folioAuxMeta) (:message-id item)])
    [:div (:content item)]]))

(defn- render-runtime-record
  [{:keys [content checkpoint-id] :as item}]
  (auxiliary-record
   item
   "Runtime continuation"
   [:div
    (when checkpoint-id
      [:div (sx/attrs "aux-record-meta graphite-chat__aux-meta" :folioAuxMeta)
       (str "Checkpoint: " checkpoint-id)])
    [:div (sx/attrs "aux-record-text graphite-chat__aux-text" :folioAuxText)
     (or content "")]]))

(defn- render-image-generation-record
  [{:keys [revised-prompt codex-item-id saved-path] :as item}]
  (auxiliary-record
   item
   "Generated image"
   [:div
    (when-let [detail (or (not-empty (some-> revised-prompt str str/trim))
                          (not-empty (some-> codex-item-id str str/trim)))]
      [:div (sx/attrs "aux-record-text graphite-chat__aux-text" :folioAuxText) detail])
    (when-not (str/blank? (or saved-path ""))
      [:div (sx/attrs "aux-record-meta graphite-chat__aux-meta" :folioAuxMeta)
       (str "Saved to: " saved-path)])]))

(defn- render-user-error-record
  [{:keys [error user-error] :as item}]
  (let [err (or error user-error)]
    [:div
     (sx/merge-ui-attrs (assoc (conversation-anchor-attrs item)
                               :class ["message" "user-error"])
                        (sx/attrs "graphite-chat__error-record" :folioErrorRecord))
     [:div (sx/attrs "user-error-header graphite-chat__error-label" :folioErrorLabel)
      "Environment error"]
     [:div (sx/attrs "user-error-message graphite-chat__error-text" :folioErrorText)
      (:message err)]
     (when-not (str/blank? (or (:suggestion err) ""))
       [:div (sx/attrs "user-error-suggestion graphite-chat__error-suggestion" :folioErrorSuggestion)
        (:suggestion err)])]))

(defn- render-bmad-catalog-record
  [{:keys [selected-docs meta query] :as item}]
  [:div
   (sx/merge-ui-attrs (assoc (conversation-anchor-attrs item)
                             :class ["message" "bmad-catalog"])
                      (sx/attrs "graphite-chat__catalog-record" :folioCatalogRecord))
   [:div (sx/attrs "bmad-catalog-header graphite-chat__catalog-header" :folioCatalogHeader)
    [:span (sx/attrs "bmad-catalog-title graphite-chat__catalog-title" :folioCatalogTitle)
     "BMAD catalog suggestions"]
    (when-not (str/blank? (or query ""))
      [:span (sx/attrs "bmad-catalog-query graphite-chat__catalog-query" :folioCatalogQuery)
       query])]
   (if (seq selected-docs)
     [:div (sx/attrs "bmad-catalog-cards graphite-chat__catalog-list" :folioCatalogList)
      (for [doc selected-docs]
        ^{:key (:doc-id doc)}
        [:div (sx/attrs "bmad-doc-card graphite-chat__catalog-item" :folioCatalogItem)
         [:div (sx/attrs "bmad-doc-id graphite-chat__catalog-item-id" :folioCatalogItemId)
          (:doc-id doc)]
         [:div (sx/attrs "bmad-doc-meta graphite-chat__catalog-item-meta" :folioCatalogItemMeta)
          (str/join " · "
                    (keep (fn [value]
                            (some-> value str not-empty))
                          [(:module doc) (:phase doc)]))]
         (when-not (str/blank? (or (:reason doc) ""))
           [:div (sx/attrs "bmad-doc-reason graphite-chat__catalog-reason" :folioCatalogReason)
            (:reason doc)])])]
     [:div (sx/attrs "bmad-catalog-empty graphite-chat__catalog-empty" :folioCatalogEmpty)
      "No documents found for this query."])
   (when (seq meta)
     [:div (sx/attrs "bmad-catalog-meta graphite-chat__catalog-footer" :folioCatalogFooter)
      (str "rows=" (:row-count meta)
           " · model=" (:model meta)
           (when (:fallback meta) " · fallback"))])])

(defn default-render-item [{:keys [item] :as ctx}]
  (case (:type item)
    :assistant (render-assistant-item item ctx)
    :thinking
    (disclosure-node
     {:attrs (conversation-anchor-attrs item)
      :button-attrs (sx/merge-ui-attrs {:data-action "conversation/toggle-thinking"}
                                       (sx/attrs "graphite-chat__thinking-toggle" :folioToolGroupSummary))
      :trigger-children [(component/disclosure-chevron (sx/attrs "graphite-chat__thinking-glyph" :disclosureGlyph))
                         [:span.thinking-preview (re-find #"[^\r\n]+" (str/triml (:thinking item)))]
                         [:span.thinking-label (if-let [t (:t ctx)] (t :conversation/thinking) "Thinking")]]
      :panel-children [[:div.message-thinking (sx/attrs "graphite-chat__thinking" :folioThinking) (:thinking item)]]})

    :user
    (case (:source item)
      "kernel_process" (render-kernel-process-notification item)
      "agent_rlm" (render-agent-message item)
      (render-user-item item ctx))

    :runtime
    (render-runtime-record item)

    :auto-steer
    (auxiliary-record item "Auto-Steer" (:text item))

    :web-search-activity
    (auxiliary-record item
                      "Web search"
                      (web-search-activity-text item))

    :codex-image-generation
    (render-image-generation-record item)

    :user-error
    (render-user-error-record item)

    :bmad-catalog
    (render-bmad-catalog-record item)

    (:tool :codex-dynamic-tool :codex-command :codex-code-mode :codex-file-change)
    (render-compact-tool-item item ctx)

    (render-unknown-item item)))

(defn render-item
  [{:keys [item-renderer] :as ctx}]
  (or (when item-renderer
        (item-renderer ctx))
      (default-render-item ctx)))

(defn tool-group
  "A run of thinking and tool calls as one disclosure.

  Parameters:
  - `group-id` / `summary` — the group's identity and its counts.
  - `disclosure` — which state model this renderer is in:
    - `:open?` plus `:on-open-change` when the host owns the state, so a landing
      can open the group it names and a person's choice is never overruled;
    - `:default-open?` when the group only follows a display preference and the
      element keeps what a person did.
  - `rows` — the rendered tool rows, in order."
  [group-id {:keys [tool-count running-count pending-count error-count]}
   disclosure rows]
  (let [state (cond
                (pos? running-count) "running"
                (pos? pending-count) "pending"
                :else "completed")]
    (disclosure-node
     (merge
      {:attrs (sx/merge-ui-attrs (cond-> {:data-item-type "tool-group"
                                          :data-group-id group-id
                                          :data-state state}
                                   (pos? error-count) (assoc :data-has-errors "true"))
                                 (sx/attrs "graphite-chat__tool-group" :folioToolGroup))
       :button-attrs (sx/merge-ui-attrs (cond-> {:data-action "conversation/toggle-tool-group"}
                                          (:first-row-id disclosure) (assoc :data-window-row-id (:first-row-id disclosure)))
                                        (sx/attrs "graphite-chat__tool-group-summary" :folioToolGroupSummary))
       :panel-attrs (sx/attrs "graphite-chat__tool-group-items" :folioToolGroupItems)
       :trigger-children
       (list
        (component/disclosure-chevron (sx/attrs "graphite-chat__tool-group-glyph" :disclosureGlyph))
        [:span (sx/attrs "graphite-chat__tool-group-label" :folioToolGroupLabel)
         (str tool-count " tool call" (when (not= 1 tool-count) "s"))]
        (when (pos? running-count)
          [:span (sx/attrs "graphite-chat__tool-group-meta" :folioToolGroupMeta)
           (str running-count " running")])
        (when (and (zero? running-count) (pos? pending-count))
          [:span (sx/attrs "graphite-chat__tool-group-meta" :folioToolGroupMeta)
           (str pending-count " pending")])
        (when (pos? error-count)
          [:span (sx/attrs "graphite-chat__tool-group-meta" :folioToolGroupMeta)
           (str error-count " failed")]))
       :panel-children rows}
      (dissoc disclosure :first-row-id)))))

(defn- render-tool-group
  [{:keys [group-id items] :as group}
   {:keys [tool-groups-expanded?] :as item-context}]
  (tool-group group-id (chat/tool-group-summary group)
              {:default-open? (boolean tool-groups-expanded?)}
              (for [item items]
                (with-meta (render-item (assoc item-context :item item))
                  {:key (chat/item-key item)}))))

(defn empty-list
  [{:keys [empty-message active-thread-id t]}]
  (when-some [message (or empty-message (when (str/blank? (some-> active-thread-id str))
                                          (if t (t :conversation/select-thread) "Select a thread to view messages.")))]
    [:div (sx/merge-ui-attrs {:class "empty-hint" :data-state "empty"} (sx/attrs "graphite-chat__empty" :folioEmpty)) message]))

(defn- message-list
  [{:keys [items] :as model}]
  (let [display-items (-> items
                          chat/reorder-items-for-display
                          chat/group-consecutive-tool-items)
        item-context (dissoc model :items)]
    (if (seq display-items)
      (doall
       (for [item display-items]
         (with-meta
           (if (chat/tool-group? item)
             (render-tool-group item item-context)
             (render-item (assoc item-context :item item)))
           {:key (if (chat/tool-group? item)
                   (:group-id item)
                   (chat/item-key item))})))
      (empty-list model))))

(defn render
  [{:keys [active-thread-id loading? error on-scroll scroll-node-ref on-retry
           truncate-pending truncate-busy? render-messages has-items?
           thread-peek-layer mobile? row-actions-on-hover?]
    :as render-model}]
  (let [copy (merge default-copy (:copy render-model))
        render-model (assoc render-model :copy copy)
        state (cond
                loading? "loading"
                error "error"
                (or has-items? (seq (:items render-model))) "ready"
                :else "empty")]
    [:div
     (sx/merge-ui-attrs {:class "chat-scroll"
                         :on-scroll on-scroll
                         :ref scroll-node-ref
                         :data-module "conversation"
                         :data-state state
                         :data-active-thread-id (attr-value active-thread-id)
                 ;; A host that wants a row's actions only while it is being read
                 ;; says so here; a printed or exported render keeps them visible.
                         :data-row-actions (if row-actions-on-hover? "hover" "always")}
                        (sx/attrs "graphite-chat" :folioConversation (when mobile? :mobileFolioConversation)))
     (cond
       loading?
       [:div
        (sx/merge-ui-attrs {:class "conversation-loading"
                            :role "status"
                            :aria-live "polite"
                            :data-state "loading"}
                           (sx/attrs "graphite-chat__loading" :folioConversationLoading))
        [:div (sx/merge-ui-attrs {:class "conversation-loading-mark"
                                  :aria-hidden "true"}
                                 (sx/attrs "graphite-chat__loading-mark" :folioConversationLoadingMark))]
        [:div (sx/merge-ui-attrs {:class "conversation-loading-copy"}
                                 (sx/attrs "graphite-chat__loading-copy" :folioConversationLoadingCopy))
         "Loading conversation…"]
        [:div (sx/merge-ui-attrs {:class "conversation-loading-skeleton"
                                  :aria-hidden "true"}
                                 (sx/attrs "graphite-chat__loading-skeleton" :folioConversationLoadingSkeleton))
         (for [index (range 4)]
           ^{:key index}
           [:span (sx/merge-ui-attrs {:class "conversation-loading-line"
                                      :data-line (inc index)}
                                     (sx/attrs "graphite-chat__loading-line" :folioConversationLoadingLine))])]]

       error
       [:div
        (sx/merge-ui-attrs {:class "conversation-load-error"
                            :role "alert"
                            :data-state "error"}
                           (sx/attrs "graphite-chat__error" :folioConversationError))
        [:strong "Conversation unavailable"]
        [:span (str error)]
        (when on-retry
          [:button
           (sx/merge-ui-attrs {:type "button"
                               :data-action "conversation/retry-load"
                               :on-click on-retry}
                              (sx/attrs "graphite-chat__error-retry" :folioConversationErrorRetry))
           "Try again"])]

       :else
       ((or render-messages message-list) render-model))
     (truncate-confirmation truncate-pending truncate-busy? render-model copy)
     thread-peek-layer]))
