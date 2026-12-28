(ns com.zihao.my-agent-graphite-ui.tokens-test
  (:require
   [clojure.string :as string]
   [clojure.test :refer [deftest is testing]]
   [com.zihao.design-system.interface :as theme]
   [com.zihao.my-agent-graphite-ui.tokens :as tokens]
   [com.zihao.my-agent-graphite-ui.tokens.core :as core]))

(deftest scoped-light-styles-are-self-contained
  (let [attrs (tokens/theme-attrs)
        resolved (merge core/scale tokens/palette)]
    (is (= "graphite" (:data-theme-id attrs)))
    (is (= "light" (:data-theme attrs)))
    (is (false? (:data-theme-fallback attrs)))
    (is (= core/palette-token-keys (set (keys tokens/palette))))
    (is (empty? (theme/validate-tokens core/token-contract resolved [])))
    (is (= (merge (theme/theme-style resolved) (theme/role-style core/role-contract nil))
           (:style attrs)))))

(deftest recipe-roles-reference-tokens-of-the-right-kind
  (doseq [[role {:keys [kind default]}] core/role-contract]
    (is (= kind (get core/token-contract default)) (str role))))

(defn- relative-luminance
  [hex-color]
  (let [channels (map #(Integer/parseInt (subs hex-color % (+ % 2)) 16) [1 3 5])
        linear (map (fn [channel]
                      (let [value (/ channel 255.0)]
                        (if (<= value 0.04045)
                          (/ value 12.92)
                          (Math/pow (/ (+ value 0.055) 1.055) 2.4))))
                    channels)]
    (reduce + (map * [0.2126 0.7152 0.0722] linear))))

(defn- contrast-ratio
  [foreground background]
  (let [lighter (max (relative-luminance foreground) (relative-luminance background))
        darker (min (relative-luminance foreground) (relative-luminance background))]
    (/ (+ lighter 0.05) (+ darker 0.05))))

(defn- contrast-at-least?
  [minimum palette foreground background]
  (>= (contrast-ratio (get palette foreground) (get palette background)) minimum))

(deftest selection-remains-visible-and-legible
  (let [palette tokens/palette]
    (is (contrast-at-least? 4.5 palette :color/selection-text :color/selection))
    (is (contrast-at-least? 3.0 palette :color/selection :color/accent-muted))))

(def ^:private generic-families
  #{"system-ui" "ui-sans-serif" "ui-serif" "ui-monospace" "ui-rounded"
    "math" "emoji" "sans-serif" "serif" "monospace" "cursive" "fantasy"})

(defn- font-families
  "A font stack as bare family names, in declaration order."
  [stack]
  (->> (string/split stack #",")
       (map #(-> % string/trim (string/replace #"^\"|\"$" "")))
       (remove string/blank?)
       vec))

(defn- family-index
  [families family]
  (.indexOf ^java.util.List families family))

(deftest font-stacks-keep-generic-families-behind-concrete-ones
  ;; `system-ui` always resolves, so on a zh-CN Windows it resolves to Microsoft
  ;; YaHei and swallows the Latin text that the concrete families after it exist
  ;; for. On macOS the same stack looks correct, which is exactly why this keeps
  ;; coming back. See docs/decisions/typography-font-stacks.md.
  (doseq [[token generic] [[:font/family-sans "sans-serif"]
                           [:font/family-display "serif"]
                           [:font/family-mono "monospace"]]]
    (let [stack (get core/scale token)
          families (font-families stack)
          concrete (remove generic-families families)]
      (testing (str token " ends on its generic family")
        (is (= generic (last families)) (str token ": " stack)))
      (testing (str token " names concrete families before system-ui")
        (is (or (not (some #{"system-ui"} families))
                (> (family-index families "system-ui")
                   (family-index families (last concrete))))
            (str token ": " stack)))
      (testing (str token " declares Chinese coverage")
        (is (some #(re-find #"(?i)pingfang|hiragino|yahei|songti|simsun|source han|noto (sans|serif) (sc|cjk)" %)
                  families)
            (str token ": " stack))))))
