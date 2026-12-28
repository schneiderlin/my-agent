(ns com.zihao.my-agent-web.rf2.ui.thread-list.model-options
  (:require [clojure.string :as str]))

(defn items [t options]
  (mapv (fn [{:keys [value label]}]
          {:value value :label (or label value (t :thread/default-model)) :keywords [value]})
        options))

(defn effort-label [t effort]
  (if (contains? #{"minimal" "low" "medium" "high" "xhigh" "max"} effort)
    (t (keyword "thread.reasoning-effort" effort))
    (str/capitalize (str effort))))
