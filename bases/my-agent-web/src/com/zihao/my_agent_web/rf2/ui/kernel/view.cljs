(ns com.zihao.my-agent-web.rf2.ui.kernel.view
  (:require [com.zihao.my-agent-web.rf2.ui.design-system :as ds]))

(defn profile-selector
  [{:keys [value on-change]}]
  [ds/profile-selector
   {:value (or value "tools")
    :options [{:value "tools" :label "Tools"}
              {:value "clojure_eval" :label "Jolt Kernel · Clojure"}]
    :on-change on-change}])
