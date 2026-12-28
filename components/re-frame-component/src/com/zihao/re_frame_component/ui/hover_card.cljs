(ns com.zihao.re-frame-component.ui.hover-card)

(defonce ^:private loading? (atom false))

(defn- load!
  "Register the SDK elements once. Already mounted cards upgrade in place."
  []
  (when (and (exists? js/document)
             (not (.get js/customElements "ui-hover-card"))
             (compare-and-set! loading? false true))
    (let [script (js/document.createElement "script")]
      (set! (.-type script) "module")
      (set! (.-src script) "/re-frame-component/ui-sdk/hover-card.js")
      (set! (.-onerror script)
            (fn [error]
              (reset! loading? false)
              (.remove script)
              (js/console.error "re-frame-component: failed to load hover-card" error)))
      (.appendChild js/document.head script)))
  nil)

(defn hover-card [{:keys [trigger content]}]
  (load!)
  [:ui-hover-card {:data-component "re-frame-hover-card" :delay "300" :close-delay "160"}
   [:ui-hover-card-trigger trigger]
   [:ui-hover-card-content {:hidden true :keep-mounted "" :align "start" :collision-padding "12"}
    content]])
