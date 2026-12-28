(ns com.zihao.my-agent-web.rf2.ui.knowledge.model
  (:require
   [clojure.string :as str]))

(defn extract-control-model
  [{:keys [thread-id slots-status slots pending?]}]
  (let [configured? (and (seq (:extractor slots))
                         (seq (:auditor slots)))
        state (cond
                pending? :pending
                (= :error slots-status) :error
                (not= :ready slots-status) :loading
                (not configured?) :unconfigured
                :else :ready)]
    {:state state
     :configured? (boolean configured?)
     :disabled? (or pending?
                    (str/blank? thread-id)
                    (not= :ready slots-status)
                    (not configured?))}))
