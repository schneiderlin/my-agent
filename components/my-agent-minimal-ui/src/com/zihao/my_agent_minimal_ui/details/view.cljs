(ns com.zihao.my-agent-minimal-ui.details.view
  (:require [clojure.string :as str]
            [com.zihao.my-agent-minimal-ui.shell-style :as sx]
            [com.zihao.re-frame-component.interface :as component]))

(defn- attr-value
  [value]
  (cond
    (keyword? value) (name value)
    (nil? value) ""
    :else (str value)))

(defn- bool-attr
  [value]
  (str (boolean value)))

(defn- percent-text
  [value]
  (when (number? value)
    (str (.toFixed value 1) "%")))

(defn- field-row
  [label value data-field]
  (when-not (str/blank? (str (or value "")))
    [:div (sx/attrs :detailInlineList)
     [:span label]
     [:strong {:data-field data-field} (str value)]]))

(defn- detail-section
  [section-id title & body]
  [:section (sx/merge-attrs {:data-section (attr-value section-id)} :detailSection)
   [:div (sx/attrs :detailSectionHeader) title]
   (into [:div (sx/attrs :detailSectionBody)] body)])

(defn- resource-error-message
  [error]
  (or (:message error)
      (get-in error [:response-body :error])
      "Thread details could not be loaded."))

(defn- status-label
  [t status]
  (if-let [message-key ({:running :thread/status-active
                         :idle :thread/status-idle
                         :failed :thread/status-failed} status)]
    (t message-key)
    (if status
      (str/capitalize (name status))
      "Unknown")))

(def ^:private labelled-efforts
  #{"minimal" "low" "medium" "high" "xhigh" "max"})

(defn- effort-label
  [t effort]
  (when effort
    (let [effort (name effort)]
      (if (contains? labelled-efforts effort)
        (t (keyword "thread.reasoning-effort" effort))
        (str/capitalize effort)))))

(defn- session-section
  [{:keys [t session]}]
  (detail-section
   :session
   "Session"
   [:div (sx/attrs :detailStack)
    (field-row "Thread" (:title session) "session-title")
    (field-row "ID" (:id session) "session-id")
    (field-row "Status" (status-label t (:status session)) "session-status")]))

(defn- runtime-label
  [t runtime]
  (case (:kind runtime)
    :dsh (t :thread/runtime-dsh)
    :agy (t :thread/runtime-agy)
    :builtin (t :thread/runtime-builtin)
    (if-let [k (:kind runtime)]
      (str/capitalize (name k))
      (t :thread/runtime-builtin))))

(defn- agent-section
  [{:keys [t agent runtime binding]}]
  (let [runtime (or runtime {:kind :builtin})]
    (detail-section
     :agent
     (t :agent/agent)
     [:div (sx/merge-attrs {:data-read-only "true"} :detailForm)
      [:div (sx/attrs :detailStack)
       (field-row (t :agent/agent) (or (:name agent) (:id agent)) "agent-id")
       (field-row (t :thread/runtime-label) (runtime-label t runtime) "runtime-kind")
       (field-row (t :agent/runner) (:runner-id binding) "runner-id")
       (when-let [workdir (:workdir binding)]
         [:div (sx/attrs :detailStack)
          [:div (sx/attrs :detailMeta) (t :folder/label)]
          [:div (sx/merge-attrs {:data-field "workdir-path"} :detailPath)
           workdir]])]
      [:p (sx/attrs :detailMeta)
       "The agent binding is fixed when this thread is created."]])))

(defn- model-section
  [{:keys [t runtime model]}]
  (let [runtime (or runtime {:kind :builtin})
        external? (not= :builtin (:kind runtime))]
    (detail-section
     :model
     (t :thread/model-label)
     (if external?
       [:div (sx/attrs :detailStack)
        (cond
          (:preset-id runtime)
          (field-row (t :details/runtime-preset) (:preset-id runtime) "runtime-preset")

          (= :agy (:kind runtime))
          [:<>
           (if-let [runtime-model (:model runtime)]
             (field-row (t :thread/model-label) runtime-model "runtime-model")
             (field-row (t :thread/model-label)
                        (t :details/managed-by-runtime (runtime-label t runtime))
                        "model-managed"))
           (when-let [effort (effort-label t (:thought-level runtime))]
             (field-row (t :thread/reasoning-effort) effort "runtime-thought-level"))]

          :else
          (field-row (t :thread/model-label)
                     (t :details/managed-by-runtime (runtime-label t runtime))
                     "model-managed"))]
       [:div (sx/attrs :detailStack)
        (field-row "Model" (:label model) "model-label")
        (field-row "ID" (:id model) "model-id")
        (when-let [effort (effort-label t (:effort model))]
          (field-row (t :thread/reasoning-effort) effort "model-effort"))
        (when-let [max-output (:max-output-tokens model)]
          (field-row (t :providers/max-output-tokens)
                     (str max-output " tokens")
                     "model-max-output-tokens"))
        (:editor model)]))))

(defn- context-fill-style
  [{:keys [fill-percent]}]
  (when (number? fill-percent)
    (let [color (cond
                  (> fill-percent 90) "var(--web-ui-color-danger)"
                  (> fill-percent 70) "var(--web-ui-color-warning)"
                  :else "var(--web-ui-color-success)")]
      {:style {:width (str fill-percent "%")
               :background color}})))

(defn- context-window-section
  [{:keys [t context]}]
  (let [{:keys [used-label limit-label percent]} context]
    (detail-section
     :context-window
     (t :providers/context-window)
     [:div (sx/merge-attrs {:id "context-window-bar"} :detailMeter)
      (if (and used-label limit-label)
        [:div (sx/attrs :detailMeterContent)
         [:div (sx/attrs :detailMeterLabel)
          [:span {:data-field "context-usage"}
           (t :details/context-usage used-label limit-label)]
          (when-let [percent-label (percent-text percent)]
            [:span {:data-field "context-usage-percent"}
             (str " \u00b7 " percent-label)])]
         [:div (sx/attrs :detailMeterTrack)
          [:div (sx/merge-attrs (context-fill-style context)
                                :detailMeterFill)]]]
        [:div (sx/attrs :detailMeta)
         (t :details/context-usage-unavailable)])])))

(defn- statistics-section
  [{:keys [t locale-tag statistics]}]
  (when-let [{:keys [turns rounds total-tokens cache-hit last-request-input-tokens
                     input-tokens cached-input-tokens output-tokens]} statistics]
    (let [number-format (js/Intl.NumberFormat. locale-tag)
          percent-format (js/Intl.NumberFormat. locale-tag #js {:style "percent" :maximumFractionDigits 1})
          rows (cond-> [[:details/stat-turns (.format number-format turns)]
                        [:details/stat-rounds (.format number-format rounds)]]
                 (some? last-request-input-tokens)
                 (conj [:details/stat-last-request-input (.format number-format last-request-input-tokens)])
                 (some? input-tokens)
                 (conj [:details/stat-input-tokens (.format number-format input-tokens)]
                       [:details/stat-cached-input-tokens (.format number-format cached-input-tokens)]
                       [:details/stat-output-tokens (.format number-format output-tokens)])
                 (some? total-tokens) (conj [:details/stat-total-tokens (.format number-format total-tokens)])
                 (some? cache-hit) (conj [:details/stat-cache-hit (.format percent-format cache-hit)]))]
      (detail-section
       :session-statistics
       (t :details/session-statistics)
       (into [:dl (sx/attrs :detailStatistics)]
             (map (fn [[label value]]
                    [:div (sx/merge-attrs {:key (name label)} :detailStatisticRow)
                     [:dt (t label)]
                     [:dd (sx/attrs :detailStatisticValue) value]]))
             rows)
       [:div (sx/attrs :detailMeta)
        (t (if (some? total-tokens) :details/stat-scope :details/stat-usage-unavailable))]))))

(defn- collapsible-section
  "One section a person opens, and its body.

   The panel is a shared disclosure: the element owns the press, the keyboard and
   the `data-open` hook the chevron reads, while this module still owns which
   sections are open. A closed body stays mounted, so re-opening a section does
   not rebuild what is inside it."
  [section-id title expanded? body on-toggle]
  [component/disclosure
   {:open? expanded?
    :on-open-change (fn [_next]
                      (on-toggle section-id))
    :attrs (sx/merge-attrs
            {:data-section (attr-value section-id)
             :data-state (if expanded? "expanded" "collapsed")}
            :detailCollapsible)
    :button-attrs (sx/merge-attrs
                   {:data-action "details/toggle-section-requested"
                    :data-section (attr-value section-id)
                    :data-state (if expanded? "expanded" "collapsed")}
                   :detailCollapsibleTrigger)
    :panel-attrs (sx/merge-attrs
                  {:data-section (attr-value section-id)}
                  :detailCollapsiblePanel)
    ;; Expand on the left, the way a Thread list branch and a tool row do: what
    ;; opens a thing sits in one place, and the right edge stays for actions.
    :trigger-children (list (component/disclosure-chevron
                             (sx/attrs :disclosureGlyph))
                            [:span title])
    :panel-children (list body)}])

(defn- row-disclosure
  "One row of a section: the row is its own trigger, the panel holds what the row
   is.

   The row owns its open state — nobody else needs to know which tool is
   unfolded — so no `:open?` is passed and the element keeps what a person did."
  [row-attrs trigger-content panel-content]
  [component/disclosure
   {:attrs row-attrs
    :button-attrs (sx/attrs :detailRowTrigger)
    :panel-attrs (sx/attrs :detailRowPanel)
    :trigger-children (list (component/disclosure-chevron
                             (sx/attrs :disclosureGlyph))
                            trigger-content)
    :panel-children (list panel-content)}])

(defn- toolset-body
  [tools]
  [:div (sx/attrs :detailStack)
   (doall
    (for [[idx tool] (map-indexed vector tools)]
      ^{:key (or (:name tool) idx)}
      (row-disclosure
       (sx/merge-attrs
        {:data-tool-name (attr-value (:name tool))}
        :detailRowDisclosure)
       [:span (or (:name tool) "(unnamed tool)")]
       (when-not (str/blank? (str (or (:description tool) "")))
         (:description tool)))))])

(defn- skill-meta
  [skill]
  (->> [(:scope skill) (:source skill)]
       (remove #(str/blank? (str (or % ""))))
       (map str)
       (str/join " \u00b7 ")))

(defn- skills-body
  [skills]
  [:div (sx/attrs :detailStack)
   (doall
    (for [[idx skill] (map-indexed vector skills)]
      ^{:key (or (:path skill) (:name skill) idx)}
      (row-disclosure
       (sx/merge-attrs
        {:data-skill-name (attr-value (:name skill))}
        :detailRowDisclosure)
       [:span (or (:name skill) "(unnamed skill)")]
       [:div (sx/attrs :detailStack)
        (when-not (str/blank? (str (or (:description skill) "")))
          [:div (:description skill)])
        (when-not (str/blank? (str (or (:path skill) "")))
          [:div (sx/attrs :detailMeta) (:path skill)])
        (when-let [meta (skill-meta skill)]
          [:div (sx/attrs :detailMeta) meta])])))])

(defn- prompt-document-body
  [document]
  [:div (sx/attrs :detailStack)
   (when-not (str/blank? (str (or (:path document) "")))
     [:div (sx/attrs :detailMeta) (:path document)])
   [:pre (sx/attrs :detailCode) (:content document)]])

(defn- assistant-context-section
  [{:keys [tools skills prompt visible-section-ids expanded-sections]} on-toggle]
  (let [visible? #(contains? visible-section-ids %)
        expanded? #(contains? expanded-sections %)]
    (detail-section
     :assistant-context
     "Assistant Context"
     (if (seq visible-section-ids)
       [:div (sx/attrs :detailStack)
        (when (visible? :toolset)
          (collapsible-section
           :toolset "Toolset" (expanded? :toolset)
           (toolset-body tools) on-toggle))
        (when (visible? :skills)
          (collapsible-section
           :skills "Skills" (expanded? :skills)
           (skills-body skills) on-toggle))
        (when (visible? :system-prompt)
          (collapsible-section
           :system-prompt "System prompt" (expanded? :system-prompt)
           (prompt-document-body (:system prompt)) on-toggle))
        (when (visible? :agents-md)
          (collapsible-section
           :agents-md "AGENTS.md" (expanded? :agents-md)
           (prompt-document-body (:agents-md prompt)) on-toggle))
        (when (visible? :shell-instructions)
          (collapsible-section
           :shell-instructions "Shell instructions" (expanded? :shell-instructions)
           (prompt-document-body (:shell-instructions prompt)) on-toggle))]
       [:div (sx/attrs :detailEmpty)
        "No assistant context was recorded for this thread."]))))

(defn- empty-panel
  []
  [:div#panel-tab-details (sx/attrs :detailsContent)
   [:div (sx/attrs :detailBody)
    [:div (sx/merge-attrs {:data-state "empty"} :empty)
     "No active thread selected."]]])

(defn- loading-panel
  []
  [:div#panel-tab-details
   (sx/merge-attrs {:aria-busy true
                    :aria-label "Loading thread details"
                    :data-state "loading"}
                   :detailsContent)
   [:div (sx/attrs :detailSkeleton)
    (doall
     (for [[idx width] (map-indexed vector ["72%" "100%" "86%" "94%"])]
       ^{:key idx}
       [:div (sx/attrs :detailSkeletonSection)
        [:div (sx/attrs :detailSkeletonLabel)]
        [:div (sx/merge-attrs {:style {:width width}}
                              :detailSkeletonLine)]
        [:div (sx/merge-attrs {:style {:width "58%"}}
                              :detailSkeletonLine)]]))]])

(defn- load-error-panel
  "Thread detail load error without a retry action."
  [error]
  [:div#panel-tab-details (sx/attrs :detailsContent)
   [:div (sx/merge-attrs {:role "alert"
                          :data-state "error"}
                         :detailLoadError)
    [:strong "Couldn\u2019t load thread details"]
    [:span (resource-error-message error)]]])

(defn- ready-panel
  "Loaded thread details body."
  [{:keys [resource compact? on-toggle] :as render-model}]
  [:div#panel-tab-details (sx/attrs :detailsContent)
   (when (:reconnecting? resource)
     [:div (sx/merge-attrs {:role "status"
                            :data-state "reconnecting"}
                           :detailRefreshStatus)
      "Reconnecting to the session\u2026"])
   [:div (sx/attrs :detailBody)
    [session-section render-model]
    (:triggers render-model)
    [agent-section render-model]
    [model-section render-model]
    [context-window-section render-model]
    [statistics-section render-model]
    [:div {:hidden compact?}
     [assistant-context-section render-model on-toggle]]]])

(defn render
  "My Agent Web RF2 thread details."
  [{:keys [active-thread-id detail-loaded? resource] :as render-model}]
  [:aside
   (sx/merge-attrs
    {:id "thread-detail-panel"
     :data-module "details"
     :data-state (cond
                   (not active-thread-id) "empty"
                   (= :loading (:display-state resource)) "loading"
                   (= :error (:display-state resource)) "error"
                   (:reconnecting? resource) "reconnecting"
                   :else "ready")
     :data-active-thread-id (attr-value active-thread-id)
     :data-detail-loaded (bool-attr detail-loaded?)}
    :detailsPanel)
   (cond
     (not active-thread-id) [empty-panel]
     (= :loading (:display-state resource)) [loading-panel]
     (= :error (:display-state resource)) [load-error-panel (:error resource)]
     :else [ready-panel render-model])])
