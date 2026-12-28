(ns com.zihao.my-agent-graphite-ui.shared-attrs
  (:require
   [clojure.string :as str]
   #?(:cljs [com.zihao.design-system.interface.stylex :as stylex])))

(defn- class-items
  [value]
  (cond
    (nil? value) []
    (string? value) (remove str/blank? (str/split value #"\s+"))
    (sequential? value) (mapcat class-items value)
    :else [(str value)]))

(defn merge-ui-attrs
  "Merge attrs maps, concatenating :class values (strings, vectors, nils)."
  [& attrs-maps]
  (let [attrs-maps (remove nil? attrs-maps)
        class-name (str/join " " (mapcat (comp class-items :class) attrs-maps))]
    (cond-> (apply merge {} attrs-maps)
      (seq class-name) (assoc :class class-name))))

#?(:cljs
   (def recipe-attrs
     (memoize (fn [recipe & variants]
                (stylex/bridge-attrs (.-graphite (.-MyAgentStylex js/window)) recipe variants)))))

(defn attrs
  "Keep structural classes in static markup. The app also loads StyleX recipes."
  [class-name & recipes]
  (let [base {:class class-name}]
    #?(:clj base
       :cljs (if (and (first recipes) (exists? js/window) (.-MyAgentStylex js/window))
               (merge-ui-attrs base (apply recipe-attrs recipes))
               base))))
