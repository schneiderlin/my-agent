(ns com.zihao.my-agent-graphite-ui.tokens
  "Graphite: neutral grays and restrained color for professional tools."
  (:require [com.zihao.design-system.interface :as theme]
            [com.zihao.my-agent-graphite-ui.tokens.core :as core]))

(def palette
  {:color/canvas "#e7e9eb"
   :color/surface "#f7f8f9"
   :color/surface-muted "#edf0f2"
   :color/surface-subtle "#f1f3f4"
   :color/surface-inverse "#2b3036"
   :color/surface-inverse-strong "#1c2126"
   :color/text "#24292f"
   :color/text-muted "#59636e"
   :color/text-inverse "#f7f8f9"
   :color/text-inverse-muted "#bcc6cf"
   :color/border "#7b8793"
   :color/border-strong "#59636e"
   :color/border-inverse "rgb(247 248 249 / 45%)"
   :color/accent "#39647d"
   :color/accent-hover "#2c5065"
   :color/accent-contrast "#f7f8f9"
   :color/accent-muted "#dce6ec"
   :color/success "#376e59"
   :color/success-muted "#dce9e2"
   :color/warning "#805913"
   :color/warning-muted "#eee4cd"
   :color/danger "#8e454b"
   :color/danger-muted "#efdee0"
   :color/info "#416b80"
   :color/info-muted "#dce7ed"
   :color/review "#6b5b7d"
   :color/review-muted "#e7e0ed"
   :color/focus "#244b65"
   :color/overlay "rgb(36 41 47 / 42%)"
   :color/overlay-strong "rgb(28 33 38 / 72%)"
   :color/selection "#39647d"
   :color/selection-text "#f7f8f9"})

(def ^:private style
  (merge (theme/theme-style (merge core/scale palette))
         (theme/role-style core/role-contract nil)))

(defn theme-attrs []
  {:data-web-ui-system "my-agent"
   :data-theme "light"
   :data-theme-id "graphite"
   :data-theme-fallback false
   :style style})
