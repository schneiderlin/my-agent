(ns com.zihao.my-agent-graphite-ui.admin-thread-index.view
  (:require
   [com.zihao.my-agent-graphite-ui.controls :as ds]
   [com.zihao.my-agent-graphite-ui.shell-style :as sx]
   [com.zihao.re-frame-component.interface :as rf-component]
   [reagent.core :as r]))

(defn- display-time
  [value]
  (when value
    (.toLocaleString (js/Date. value))))

(defn- tag-filter-field
  "Tag filters come from the accounts whose Threads appear in the console, so the
   chip carries the owner: two accounts may name one tag the same way."
  [t tag-catalogue draft*]
  (when (seq tag-catalogue)
    [:div (sx/attrs :adminThreadIndexField)
     [:span (t :tag/filter-by)]
     [:div (sx/merge-attrs {:data-region "admin-thread-tag-filters"}
                           :adminThreadIndexTagFilters)
      (for [tag tag-catalogue
            :let [selected? (boolean (some #{(:id tag)} (:tag-ids @draft*)))]]
        ^{:key (:id tag)}
        [:button (sx/merge-attrs
                  {:type "button"
                   :role "checkbox"
                   :aria-checked (str selected?)
                   :data-tag-id (:id tag)
                   :data-selected (str selected?)
                   :on-click (fn [_]
                               (swap! draft* update :tag-ids
                                      (fn [selected]
                                        (let [selected (vec (or selected []))]
                                          (if selected?
                                            (vec (remove #{(:id tag)} selected))
                                            (conj selected (:id tag)))))))}
                  :adminThreadIndexTagFilter
                  (when selected? :adminThreadIndexTagFilterSelected))
         (:name tag)
         [:span (sx/attrs :adminThreadIndexTagOwner)
          " · " (:owner-label tag)]])]]))

(defn- filter-form
  [t filters accounts tag-catalogue apply! reset!]
  (r/with-let [draft* (r/atom filters)]
    [:form (sx/merge-attrs
            {:data-region "admin-thread-filters"
             :on-submit (fn [event]
                          (.preventDefault event)
                          (apply! @draft*))}
            :adminThreadIndexFilters)
     [:label (sx/attrs :adminThreadIndexField)
      [:span (t :admin-threads/search)]
      [rf-component/ime-safe-input
       (sx/merge-attrs
        {:type "search"
         :value (:query @draft*)
         :on-value #(swap! draft* assoc :query %)
         :placeholder (t :admin-threads/search-placeholder)}
        :field)]]
     [:label (sx/attrs :adminThreadIndexField)
      [:span (t :admin-threads/account)]
      [:select (sx/merge-attrs
                {:value (:user-id @draft*)
                 :on-change #(swap! draft* assoc :user-id (.. % -target -value))}
                :field)
       [:option {:value ""} (t :admin-threads/all-accounts)]
       (for [account accounts]
         ^{:key (:user-id account)}
         [:option {:value (:user-id account)}
          (str (:account-label account)
               (when-not (:active account) (str " · " (t :admin/disabled))))])]]
     (for [[field label] [[:created-from :admin-threads/created-from]
                          [:created-to :admin-threads/created-to]
                          [:updated-from :admin-threads/updated-from]
                          [:updated-to :admin-threads/updated-to]]]
       ^{:key field}
       [:label (sx/attrs :adminThreadIndexField)
        [:span (t label)]
        [:input (sx/merge-attrs
                 {:type "date"
                  :value (get @draft* field)
                  :on-change #(swap! draft* assoc field (.. % -target -value))}
                 :field)]])
     [:label (sx/attrs :adminThreadIndexField)
      [:span (t :admin-threads/archive)]
      [:select (sx/merge-attrs
                {:value (:archive @draft*)
                 :on-change #(swap! draft* assoc :archive (.. % -target -value))}
                :field)
       [:option {:value "active"} (t :admin-threads/not-archived)]
       [:option {:value "archived"} (t :admin-threads/archived)]
       [:option {:value "all"} (t :admin-threads/all-archive-states)]]]
     [tag-filter-field t tag-catalogue draft*]
     [:div (sx/attrs :adminThreadIndexFilterActions)
      [ds/button {:label (t :admin-threads/apply)
                  :variant :primary
                  :data-action "admin-threads/apply"
                  :type "submit"}]
      [ds/button {:label (t :admin-threads/reset)
                  :data-action "admin-threads/reset"
                  :on-click reset!}]]]))

(defn- thread-table
  [t threads]
  [:div (sx/attrs :adminThreadIndexTableWrap)
   [:table (sx/attrs :adminThreadIndexTable)
    [:thead
     [:tr
      [:th (sx/attrs :adminThreadIndexTableHeader) (t :admin-threads/thread)]
      [:th (sx/attrs :adminThreadIndexTableHeader) (t :admin-threads/account)]
      [:th (sx/attrs :adminThreadIndexTableHeader) (t :admin-threads/account-status)]
      [:th (sx/attrs :adminThreadIndexTableHeader) (t :admin-threads/created-at)]
      [:th (sx/attrs :adminThreadIndexTableHeader) (t :admin-threads/updated-at)]]]
    [:tbody
     (for [thread threads]
       ^{:key (:thread-id thread)}
       [:tr {:data-thread-id (:thread-id thread)}
        [:td (sx/attrs :adminThreadIndexTableCell)
         [:a (sx/merge-attrs (:detail-link thread) :adminThreadIndexThreadLink)
          [:strong (:title thread)]
          [:span (:thread-id thread)]]
         (when (seq (:tags thread))
           [:span (sx/merge-attrs {:data-region "admin-thread-tags"}
                                  :adminThreadIndexTags)
            (for [tag (:tags thread)]
              ^{:key (:id tag)}
              [:span (sx/merge-attrs {:data-color (:color tag)}
                                     :adminThreadIndexTag)
               (:name tag)])])]
        [:td (sx/attrs :adminThreadIndexTableCell)
         [:span (sx/attrs :adminThreadIndexAccount)
          [:strong (:account-label thread)]
          [:span (:identity-value thread)]]]
        [:td (sx/attrs :adminThreadIndexTableCell)
         [:span (sx/merge-attrs
                 {:data-status (if (:account-active thread) "active" "disabled")}
                 :adminStatusPill
                 (if (:account-active thread)
                   :adminStatusPillActive
                   :adminStatusPillDisabled))
          (if (:account-active thread) (t :admin/active) (t :admin/disabled))]]
        [:td (sx/attrs :adminThreadIndexTableCell) (display-time (:created-at thread))]
        [:td (sx/attrs :adminThreadIndexTableCell) (display-time (:updated-at thread))]])]]])

(defn render
  [{:keys [status filters threads accounts tag-catalogue t icon admin-link
           apply-filters! reset-filters! previous! next!]}]
  (let [retry! #(apply-filters! filters)]
    [:div (sx/merge-attrs
           {:class "my-agent-web-scope"
            :data-page "admin-thread-index"
            :data-state (name status)}
           :accountPage)
     [:header (sx/attrs :accountMasthead)
      [:a (sx/merge-attrs admin-link :accountBrand)
       [:strong "My Agent"]
       [:span (str "/ " (t :admin-threads/title))]]
      [:span (sx/attrs :accountStatusMark) (t :admin/role)]
      [:a (sx/merge-attrs admin-link :accountBackLink)
       (icon :arrow-left {:size 14})
       (t :admin/title)]]
     [:main (sx/merge-attrs {} :accountCanvas :adminCanvas)
      [:article (sx/merge-attrs {:data-region "admin-thread-index"} :accountLedger :adminLedger)
       [:header (sx/merge-attrs {} :accountHeading :adminHeading)
        [:h1 (sx/merge-attrs {} :accountTitle :adminTitle) (t :admin-threads/title)]
        [:p (sx/attrs :accountIntro) (t :admin-threads/intro)]]
       ^{:key (pr-str filters)}
       [filter-form t filters accounts tag-catalogue apply-filters! reset-filters!]
       (case status
         :loading [:div (sx/attrs :adminThreadIndexState) (t :common/loading)]
         :forbidden [:div (sx/attrs :adminThreadIndexState) [:p {:role "alert"} (t :admin/forbidden)]]
         :error [:div (sx/attrs :adminThreadIndexState)
                 [:p {:role "alert"} (t :admin-threads/load-failed)]
                 [ds/button {:label (t :common/try-again) :on-click retry!}]]
         :empty [:div (sx/attrs :adminThreadIndexState) (t :admin-threads/empty)]
         [thread-table t threads])
       [:nav (sx/attrs :adminThreadIndexPagination)
        [ds/button {:label (t :admin-threads/previous)
                    :disabled? (nil? previous!)
                    :data-action "admin-threads/previous"
                    :on-click previous!}]
        [:span (t :admin-threads/page-size 25)]
        [ds/button {:label (t :admin-threads/next)
                    :disabled? (nil? next!)
                    :data-action "admin-threads/next"
                    :on-click next!}]]]]]))
