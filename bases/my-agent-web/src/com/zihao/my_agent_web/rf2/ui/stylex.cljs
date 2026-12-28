(ns com.zihao.my-agent-web.rf2.ui.stylex
  (:require
   [clojure.string :as str]))

(defn- hiccup-attrs
  [stylex-attrs]
  (cond-> (dissoc stylex-attrs :className)
    (:className stylex-attrs) (assoc :class (:className stylex-attrs))))

(defn attrs
  ([recipe]
   (attrs recipe []))
  ([recipe variants]
   (let [bridge (.-MyAgentStylex js/window)]
     (when-not bridge
       (throw (js/Error. "My Agent StyleX bridge was not loaded")))
     (hiccup-attrs
      (js->clj (.attrs bridge
                       (name recipe)
                       (clj->js (mapv name (remove nil? variants))))
               :keywordize-keys true)))))

(defn merge-attrs
  [attrs* recipe & variants]
  (let [recipe-attrs (attrs recipe variants)
        class-name (str/join
                    " "
                    (remove str/blank?
                            [(str (:class attrs*))
                             (str (:class recipe-attrs))]))]
    (cond-> (merge attrs* recipe-attrs)
      (seq class-name) (assoc :class class-name))))
