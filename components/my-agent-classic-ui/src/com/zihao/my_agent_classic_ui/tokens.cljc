(ns com.zihao.my-agent-classic-ui.tokens
  "Classic: warm paper, fine ink and botanical green."
  (:require [com.zihao.design-system.interface :as theme]
            [com.zihao.my-agent-classic-ui.tokens.core :as core]))

(def palette
  {:color/canvas "#eee7d8"
   :color/surface "#fffdf7"
   :color/surface-muted "#f7f2e7"
   :color/surface-subtle "#f8f4ea"
   :color/surface-inverse "#26382f"
   :color/surface-inverse-strong "#17251f"
   :color/text "#252820"
   :color/text-muted "#68675c"
   :color/text-inverse "#fffdf7"
   :color/text-inverse-muted "#b8c9bd"
   :color/border "#c9c0af"
   :color/border-strong "#8e897d"
   :color/border-inverse "rgb(255 253 247 / 42%)"
   :color/accent "#2f6848"
   :color/accent-hover "#265539"
   :color/accent-contrast "#fffdf7"
   :color/accent-muted "#dce8dc"
   :color/success "#2f6848"
   :color/success-muted "#dce8dc"
   :color/warning "#956822"
   :color/warning-muted "#efe0c1"
   :color/danger "#93483f"
   :color/danger-muted "#eedbd7"
   :color/info "#496873"
   :color/info-muted "#dce7ea"
   :color/review "#745b84"
   :color/review-muted "#e8deec"
   :color/focus "#2f6848"
   :color/overlay "rgb(37 40 32 / 42%)"
   :color/overlay-strong "rgb(30 32 27 / 72%)"
   :color/selection "#2f6848"
   :color/selection-text "#fffdf7"})

(def ^:private style
  (merge (theme/theme-style (merge core/scale palette))
         (theme/role-style core/role-contract nil)))

(defn theme-attrs []
  {:data-web-ui-system "my-agent"
   :data-theme "light"
   :data-theme-id "classic"
   :data-theme-fallback false
   :style style})
