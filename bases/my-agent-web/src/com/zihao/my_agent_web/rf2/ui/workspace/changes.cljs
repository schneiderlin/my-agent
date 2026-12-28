(ns com.zihao.my-agent-web.rf2.ui.workspace.changes
  (:require [clojure.string :as str]
            [com.zihao.design-system.interface.controls :as ds]
            [com.zihao.my-agent-web.rf2.ui.chat-link :as chat-link]
            [com.zihao.my-agent-web.rf2.ui.native-host.runtime :as native]
            [com.zihao.my-agent-web.rf2.ui.stylex :as sx]
            [com.zihao.my-agent-web.rf2.ui.workspace.source :as source]
            [com.zihao.my-agent-web.ui.icons :as icons]
            [com.zihao.re-frame-component.interface :as rfc]
            [reagent.core :as r]))

(defn target [{:keys [layout-mode active-thread-id active-thread workdirs]} native-state]
  (let [runner-id (:runner-id active-thread)
        workdir (chat-link/active-workdir-path active-thread workdirs)]
    (when (and (= :desktop layout-mode) (:available? native-state)
               (:workspace-changes? native-state) (native/available?)
               (string? runner-id) (not (str/blank? runner-id))
               (= runner-id (:runner-id native-state))
               (string? active-thread-id) (not (str/blank? active-thread-id))
               (string? workdir) (not (str/blank? workdir)))
      (cond-> {:runner-id runner-id :thread-id active-thread-id :workdir workdir}
        (:workspace-unpushed? native-state) (assoc :range "unpushed")))))

(defn request! [payload]
  (.then (if (or (:handle payload) (:job payload))
           (native/request! :workspace-definition (merge {:job (str (random-uuid))} payload))
           (native/request! :workspace-changes payload))
         #(js->clj % :keywordize-keys true)))

(defn- patch-lines [patch]
  (loop [[line & more] (str/split-lines patch), old nil, new nil, rows []]
    (if (nil? line)
      rows
      (if-let [[_ a b] (re-find #"^@@ -(\d+)(?:,\d+)? \+(\d+)(?:,\d+)? @@" line)]
        (recur more (js/Number a) (js/Number b) (conj rows [:meta nil nil line]))
        (let [kind (when (some? old) ({\+ :add \- :delete \space :context} (first line)))
              lhs (when (#{:delete :context} kind) old)
              rhs (when (#{:add :context} kind) new)]
          (recur more (if lhs (inc old) old) (if rhs (inc new) new)
                 (cond-> rows (some? old) (conj [(or kind :meta) lhs rhs line]))))))))

(defn patch-view [{:keys [patch too-large?]} t & [opts]]
  (let [rows (when-not (str/blank? patch) (patch-lines patch))]
    (cond
      too-large? [:p (t :changes/too-large)]
      (empty? rows) [:p (t :changes/no-patch)]
      opts [source/code-view (mapv (fn [[kind _ _ :as row]]
                                    (if (= kind :meta) row (update row 3 subs 1))) rows)
            (assoc opts :t t)]
      :else
      (into [:pre.workspace-change-patch {:tab-index 0}]
            (map-indexed (fn [i [kind old new text]]
                           ^{:key i}
                           [:span {:data-diff-line (name kind)}
                            [:span.workspace-change-number {:aria-hidden true} old]
                            [:span.workspace-change-number {:aria-hidden true} new]
                            [:code text]]))
            rows))))

(defn- file-card [{:keys [path status]} load-file! t]
  (r/with-let [result* (r/atom nil)]
    [rfc/disclosure
     {:attrs {:class "workspace-change-file"}
      :button-attrs {:class "workspace-change-trigger"}
      :on-open-change (fn [open?]
                        (when (and open? (or (nil? @result*) (= :error @result*)))
                          (reset! result* :loading)
                          (-> (load-file! path)
                              (.then #(reset! result* %))
                              (.catch #(reset! result* :error))))
                        true)
      :trigger-children [(rfc/disclosure-chevron (sx/attrs :disclosureGlyph))
                         [:span.workspace-change-status status] [:span path]]
      :panel-children
      [(let [result @result*]
         (cond
           (or (nil? result) (= :loading result)) [:p {:role "status"} (t :changes/loading)]
           (= :error result) [:p {:role "status"} (t :changes/error)]
           (:missing-worktree? result) [:p (t :changes/worktree-missing)]
           (:stale-worktree? result) [:p (t :changes/worktree-stale)]
           (or (:missing? result) (not (:available? result))) [:p (t :changes/unavailable)]
           (:too-large? result) [:p (t :changes/too-large)]
           (:unpushed result) [patch-view (:unpushed result) t]
           :else
           (into [:div]
                 (for [side [:staged :unstaged] :let [patch (get result side)] :when patch]
                   ^{:key (name side)}
                   [:section [:h3 (t (if (= side :staged) :changes/staged :changes/unstaged))]
                    [patch-view patch t]]))))]}]))

(defn panel [{:keys [t unpushed? load-list! load-file!]}]
  (r/with-let [range* (r/atom (if unpushed? "unpushed" "uncommitted"))
               control-id (str (random-uuid))
               result* (r/atom nil)
               revision* (r/atom 0)
               refresh! (fn []
                          (let [revision (swap! revision* inc)
                                finish! #(when (= revision @revision*) (reset! result* %))]
                            (reset! result* :loading)
                            (-> (load-list! @range*)
                                (.then finish!)
                                (.catch #(finish! :error)))))
               _ (refresh!)]
    (let [{:keys [files available? too-large? missing-worktree? scope] :as result} @result*
          selected @range*]
      [:section.workspace-changes {:data-region "workspace-changes" :aria-label (t :command/changes)}
       [:header
        (when unpushed?
          [rfc/segmented-control
           {:id control-id :value selected
            :attrs {:class "workspace-change-range" :aria-label (t :changes/range)}
            :item-attrs {:class "workspace-change-range-item"}
            :items [{:value "unpushed" :label (t :changes/unpushed)}
                    {:value "uncommitted" :label (t :changes/uncommitted)}]
            :on-change (fn [value] (reset! range* value) (refresh!))}])
        [ds/button {:label (t :changes/refresh) :on-click refresh! :disabled? (= :loading result)}]]
       (cond
         (= :loading result) [:p {:role "status"} (t :changes/loading)]
         (= :error result) [:p {:role "status"} (t :changes/error)]
         missing-worktree? [:p (t :changes/worktree-missing)]
         (not available?) [:p (t :changes/unavailable)]
         too-large? [:p (t :changes/too-large)]
         (empty? files) [:div.workspace-changes-empty {:role "status"}
                         [:span.workspace-changes-empty-icon {:aria-hidden true}
                          (icons/icon :check {:size 24})]
                         [:h2 (t :changes/empty-title)]
                         [:p (t (if (= selected "unpushed") :changes/empty-unpushed :changes/empty))]]
         :else (for [{:keys [path] :as file} files]
                 ^{:key (str @revision* ":" path)} [file-card file #(load-file! selected % scope) t]))])))

(defn workspace-panel [target t]
  (if target
    ^{:key (pr-str target)}
    [panel {:t t :unpushed? (= "unpushed" (:range target))
            :load-list! #(request! (assoc target :range %))
            :load-file! #(request! (assoc target :range %1 :path %2 :scope %3))}]
    [:section.workspace-changes [:p (t :changes/unavailable)]]))
