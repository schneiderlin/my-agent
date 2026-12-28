(ns com.zihao.design-system.interface.stylex
  "Read attributes from the current bundle's WebUiStylex bridge inside a UI brick.")

(defn- hiccup-attrs
  [stylex-attrs]
  (cond-> (dissoc stylex-attrs :className)
    (:className stylex-attrs) (assoc :class (:className stylex-attrs))))

(defn bridge-attrs [^js bridge recipe variants]
  (when-not bridge
    (throw (js/Error. "Web UI StyleX bridge was not loaded")))
  (hiccup-attrs
   (js->clj (.attrs bridge (name recipe) (clj->js (mapv name (remove nil? variants))))
            :keywordize-keys true)))

(defn recipe-attrs
  "DOM attributes for one recipe, plus optional variant recipes."
  [recipe & variants]
  (bridge-attrs (.-WebUiStylex js/window) recipe variants))
