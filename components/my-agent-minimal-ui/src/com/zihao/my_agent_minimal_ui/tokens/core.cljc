(ns com.zihao.my-agent-minimal-ui.tokens.core
  "Minimal scales and recipe roles.")

(def sans-family
  (str "-apple-system, BlinkMacSystemFont, \"Segoe UI Variable Text\", "
       "\"Segoe UI\", \"PingFang SC\", \"Hiragino Sans GB\", "
       "\"Noto Sans SC\", \"Source Han Sans SC\", \"Microsoft YaHei UI\", "
       "\"Microsoft YaHei\", \"WenQuanYi Micro Hei\", "
       "system-ui, ui-sans-serif, sans-serif"))

(def display-family sans-family)

(def editorial-family
  (str "Georgia, \"Agent Noto Serif SC\", \"Times New Roman\", \"Noto Serif SC\", \"Source Han Serif SC\", "
       "\"Songti SC\", \"Noto Serif CJK SC\", \"PingFang SC\", \"Noto Sans SC\", "
       "\"Microsoft YaHei UI\", \"Microsoft YaHei\", serif"))

(def scale
  {;; Latin first, Chinese fallbacks declared: browsers fall back per glyph, so one
   ;; stack serves both languages. Concrete families come before the generic
   ;; `system-ui` / `ui-*` families, because on a zh-CN Windows `system-ui` resolves
   ;; to Microsoft YaHei and would short-circuit every choice after it.
   ;; See docs/decisions/typography-font-stacks.md.
   :font/family-sans sans-family
   :font/family-display display-family
   :font/family-reading sans-family
   :font/family-log sans-family
   :type/reading-size "15px"
   :type/reading-line-height "1.68"
   :type/reading-letter-spacing "0em"
   :type/reading-heading-weight 600
   :font/settings-heading-family display-family
   :type/settings-title-weight 500
   :font/family-mono (str "ui-monospace, SFMono-Regular, Menlo, Consolas, \"Liberation Mono\", "
                          "\"PingFang SC\", \"Noto Sans SC\", \"Microsoft YaHei UI\", "
                          "\"Microsoft YaHei\", monospace")
   :type/micro-size "10px"
   :type/micro-line-height "1.35"
   :type/micro-weight 700
   :type/micro-letter-spacing "0.08em"
   :type/caption-size "11px"
   :type/caption-line-height "1.4"
   :type/caption-weight 500
   :type/body-small-size "12px"
   :type/body-small-line-height "1.5"
   :type/body-small-weight 400
   :type/body-size "15px"
   :type/body-line-height "1.7"
   :type/body-weight 400
   :type/body-large-size "15px"
   :type/body-large-line-height "1.7"
   :type/body-large-weight 400
   :type/label-size "12px"
   :type/label-line-height "1.35"
   :type/label-weight 650
   :type/heading-small-size "16px"
   :type/heading-small-line-height "1.25"
   :type/heading-small-weight 600
   :type/heading-size "20px"
   :type/heading-line-height "1.2"
   :type/heading-weight 600
   :type/display-size "clamp(28px, 4vw, 42px)"
   :type/display-line-height "1.06"
   :type/display-weight 600
   :type/display-letter-spacing "-0.025em"
   :type/code-small-size "10px"
   :type/code-small-line-height "1.4"
   :type/code-size "12px"
   :type/code-line-height "1.45"
   :space-0 "0"
   :space-half "2px"
   :space-1 "4px"
   :space-1-half "6px"
   :space-2 "8px"
   :space-3 "12px"
   :space-4 "16px"
   :space-5 "20px"
   :space-6 "24px"
   :space-8 "32px"
   :space-10 "40px"
   :space/workbench-row-inset-reduction "0px"
   :space/workbench-divider-width "0px"
   :space/workbench-selection-edge "0px"
   :style/workbench-divider-line "solid"
   :style/workbench-divider-strength "100%"
   :style/workbench-focus-strength "0%"
   :style/workbench-selection-fill "0%"
   :radius/control "6px"
   :radius/panel "8px"
   :radius/dialog "10px"
   :radius-pill "999px"
   :radius-circle "50%"
   :elevation/menu "0 10px 24px rgb(23 37 31 / 16%)"
   :elevation/panel "0 2px 6px rgb(28 31 27 / 14%)"
   :elevation/dialog "0 26px 80px rgb(18 21 17 / 42%)"
   :elevation/focus "0 0 0 2px var(--web-ui-color-surface), 0 0 0 3px var(--web-ui-color-focus)"
   :motion/fast "120ms"
   :motion/normal "180ms"
   :motion/ease-standard "cubic-bezier(0.2, 0, 0, 1)"})

(def palette-token-keys
  "Colors each palette must supply without inheriting values from an outer scope."
  #{:color/canvas
    :color/surface
    :color/surface-muted
    :color/surface-subtle
    :color/surface-inverse
    :color/surface-inverse-strong
    :color/text
    :color/text-muted
    :color/text-inverse
    :color/text-inverse-muted
    :color/border
    :color/border-strong
    :color/border-inverse
    :color/accent
    :color/accent-hover
    :color/accent-contrast
    :color/accent-muted
    :color/success
    :color/success-muted
    :color/warning
    :color/warning-muted
    :color/danger
    :color/danger-muted
    :color/info
    :color/info-muted
    :color/review
    :color/review-muted
    :color/focus
    :color/overlay
    :color/overlay-strong
    :color/selection
    :color/selection-text})

(def token-contract
  (into {}
        (map (fn [token-key]
               [token-key (cond
                            (= "color" (namespace token-key)) :color
                            (= "font" (namespace token-key)) :font-family
                            (= :type/display-size token-key) :responsive-size
                            (= :motion/ease-standard token-key) :easing
                            (= :style/workbench-divider-line token-key) :text
                            (= "elevation" (namespace token-key)) :elevation
                            :else :scalar)]))
        (concat (keys scale) palette-token-keys)))

(def role-contract
  "Recipe aliases for semantic tokens."
  {:button-primary-bg {:kind :color :default :color/accent}
   :button-primary-fg {:kind :color :default :color/accent-contrast}
   :button-danger-bg {:kind :color :default :color/danger}
   :panel-surface {:kind :color :default :color/surface}
   :control-radius {:kind :scalar :default :radius/control}
   :body-font-family {:kind :font-family :default :font/family-sans}})
