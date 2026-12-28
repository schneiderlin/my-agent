(ns com.zihao.my-agent-minimal-ui.tokens
  "Minimal: plain surfaces, readable text and space instead of rules."
  (:require [com.zihao.design-system.interface :as theme]
            [com.zihao.my-agent-minimal-ui.tokens.core :as core]))

(def palette
  {:color/canvas "#fafafa"
   :color/surface "#ffffff"
   :color/surface-muted "#f5f5f5"
   :color/surface-subtle "#fafafa"
   :color/surface-inverse "#292929"
   :color/surface-inverse-strong "#171717"
   :color/text "#252525"
   :color/text-muted "#686868"
   :color/text-inverse "#ffffff"
   :color/text-inverse-muted "#d4d4d4"
   :color/border "#e6e6e6"
   :color/border-strong "#c6c6c6"
   :color/border-inverse "rgb(255 255 255 / 42%)"
   :color/accent "#333333"
   :color/accent-hover "#171717"
   :color/accent-contrast "#ffffff"
   :color/accent-muted "#ededed"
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
   :color/focus "#525252"
   :color/overlay "rgb(37 40 32 / 42%)"
   :color/overlay-strong "rgb(30 32 27 / 72%)"
   :color/selection "#333333"
   :color/selection-text "#ffffff"})

(def ^:private mono
  (str "Agent Cascadia Mono, Cascadia Mono, SFMono-Regular, Menlo, Consolas, \"Liberation Mono\", "
       "\"PingFang SC\", \"Noto Sans SC\", \"Microsoft YaHei UI\", \"Microsoft YaHei\", monospace"))

(def ^:private swiss
  (str "Agent Geist, Agent Noto Sans SC, Geist, \"IBM Plex Sans\", \"Helvetica Neue\", Arial, \"Source Han Sans SC\", "
       "\"Noto Sans SC\", \"PingFang SC\", \"Microsoft YaHei UI\", sans-serif"))

(def ^:private kai
  (str "Agent LXGW WenKai, LXGW WenKai, \"LXGW WenKai Screen\", KaiTi, Kaiti SC, STKaiti, "
       "\"Noto Serif SC\", \"PingFang SC\", \"Microsoft YaHei\", serif"))

(def ^:private technical (str "Agent Sarasa Mono SC, Sarasa Mono SC, \"Sarasa Fixed SC\", "
                              (:font/family-mono core/scale)))

(def typography
  {:id :typography :default "native"
   :variants
   (array-map
    "native" {}
    "editorial" {:font/family-reading core/editorial-family
                 :font/settings-heading-family core/editorial-family
                 :font/family-mono mono :font/family-log mono
                 :type/reading-size "16px" :type/reading-line-height "1.8"
                 :type/reading-letter-spacing "0.02em"}
    "swiss" {:font/family-reading swiss :font/settings-heading-family swiss
             :font/family-log mono :type/settings-title-weight 400
             :type/reading-heading-weight 400
             :type/reading-size "16px" :type/reading-line-height "1.6"}
    "humanist" {:font/family-reading (str "Agent Lora, Lora, \"Source Serif 4\", \"Palatino Linotype\", " kai)
                :type/reading-size "16px" :type/reading-line-height "1.85"}
    "compact" {:font/family-reading (str "Agent Noto Sans SC, " core/sans-family)
               :type/reading-size "14px" :type/reading-line-height "1.55"}
    "gentle" {:font/family-reading kai
              :type/reading-size "17px" :type/reading-line-height "1.75"
              :type/reading-letter-spacing "0.02em"}
    "technical" {:font/family-reading technical :font/family-mono technical
                 :font/family-log technical :type/reading-line-height "1.65"})})

(defn resolve-theme [selections]
  (theme/resolve-variants (merge core/scale palette) [typography] selections))

(defn font-stylesheets [selections]
  (case (:typography selections)
    "editorial" ["noto-serif-sc" "cascadia-mono"]
    "swiss" ["geist" "noto-sans-sc" "cascadia-mono"]
    "humanist" ["lora" "wenkai"]
    "compact" ["noto-sans-sc"]
    "gentle" ["wenkai"]
    "technical" ["sarasa"]
    []))

(defn theme-attrs
  ([] (theme-attrs nil))
  ([selections]
   (let [{:keys [tokens]} (resolve-theme selections)]
     {:data-web-ui-system "my-agent"
      :data-theme "light"
      :data-theme-id "minimal"
      :data-theme-fallback false
      :style (merge (theme/theme-style tokens) (theme/role-style core/role-contract nil))})))
