(ns com.zihao.re-frame-component.ui.reference-chip)

(defn reference-chip
  "Render one inline reference. A caller supplying `:on-click` owns navigation;
  without it the chip is just a span, including inside cloned token templates."
  [{:keys [label attrs on-click]}]
  [(if on-click :button :span)
   (cond-> (merge {:data-component "re-frame-reference-chip"
                   :data-reference-chip ""} attrs)
     on-click (assoc :type "button" :on-click on-click))
   label])
