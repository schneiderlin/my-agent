(ns com.zihao.my-agent-web.rf2.ui.providers.native-form)

(defn values
  "Snapshots the submitting form's named controls as a keyword-keyed map."
  [submit-event]
  (reduce (fn [result [field value]]
            (assoc result (keyword field) value))
          {}
          (into-array (js/FormData. (.-currentTarget submit-event)))))
