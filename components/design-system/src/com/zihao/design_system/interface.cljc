(ns com.zihao.design-system.interface
  "Static design tokens and role styles shared by app visual systems."
  (:require [com.zihao.design-system.theme :as theme]))

(defn token-name
  "Builds a CSS custom-property name from a keyword or string token key.
  A namespace becomes a hyphenated segment, e.g. :color/bg -> --web-ui-color-bg."
  [token-key]
  (theme/token-name token-key))

(defn resolve-variants
  "Apply DS-owned token variants in order. Return the effective selections too,
  so controls and the rendered theme agree when a saved choice disappears."
  [base dimensions selections]
  (theme/resolve-variants base dimensions selections))

(defn theme-style
  "Turns a token map into CSS custom-property declarations for an inline style map."
  [resolved-tokens]
  (theme/theme-style resolved-tokens))

(defn role-style
  "Turn recipe roles into CSS references to their bound or default tokens."
  [role-contract bindings]
  (theme/role-style role-contract bindings))

(defn validate-tokens
  "Validates static token values against a map of token keys to kinds (:color,
  :scalar, :text, :font-family, :responsive-size, :easing or :elevation).
  Returns a vector of issues with :code, :path and :message. Each issue path
  starts with the supplied path vector."
  [contract tokens path]
  (theme/validate-tokens contract tokens path))
