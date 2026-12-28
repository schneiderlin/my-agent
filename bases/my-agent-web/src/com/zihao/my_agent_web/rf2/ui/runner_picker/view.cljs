(ns com.zihao.my-agent-web.rf2.ui.runner-picker.view
  (:require
   [com.zihao.my-agent-web.rf2.ui.runner-picker.model :as model]
   [com.zihao.my-agent-web.rf2.ui.design-system :as ds]))

(defn- runner-option
  [t runner]
  (let [id (:id runner)
        online? (model/selectable? runner)]
    {:value id
     :label (str (:display-name runner) " · " (model/short-id id) " · "
                 (t (if online? :agent/online :agent/offline)))
     :keywords [id]
     :disabled (not online?)}))

(defn picker
  [{:keys [id label runners selected-id on-select t default-open?]}]
  [ds/combobox
   {:id id
    :label label
    :show-label? true
    :items (mapv (partial runner-option t) runners)
    :value selected-id
    :default-open? default-open?
    :placeholder (t :runner/select)
    :attrs {:data-component "runner-picker"
            :data-action "runner-picker/select"}
    :on-select on-select}])
