(ns com.zihao.agent-rf2-chat-surface.markdown-test
  (:require
   [cljs.test :refer [deftest is testing]]
   [clojure.string :as str]
   [com.zihao.agent-rf2-chat-surface.markdown :as markdown]))

(defn- nodes
  [node]
  (tree-seq #(or (vector? %) (seq? %)) seq node))

(defn- projected-hiccup
  [content]
  (:content-hiccup (markdown/project {:type :assistant :content content})))

(defn- list-items
  [hiccup]
  (filter #(and (vector? %) (= :li (first %))) (nodes hiccup)))

(defn- paragraph-child?
  [node]
  (some #(and (vector? %) (= :p (first %))) node))

(deftest tight-list-items-drop-the-hidden-paragraph-wrapper
  (testing "a tight `-` list projects to `[:li {} text]`, not `[:li {} [:p {} ...]]`"
    (let [hiccup (projected-hiccup "- alpha\n- beta")
          items (list-items hiccup)]
      (is (= 2 (count items)))
      (is (not-any? paragraph-child? items))
      (is (= "alpha" (last (first items)))))
    (let [hiccup (projected-hiccup "1. one\n2. two")
          items (list-items hiccup)]
      (is (= 2 (count items)))
      (is (not-any? paragraph-child? items)))))

(deftest loose-list-items-keep-their-paragraphs
  (let [items (list-items (projected-hiccup "- alpha\n\n- beta"))]
    (is (= 2 (count items)))
    (is (every? paragraph-child? items)
        "only parser-hidden paragraphs are dropped; loose list paragraphs remain")))

(defn- math-islands
  "Formula islands in a projection, as `[data-math tex]` pairs."
  [hiccup]
  (keep (fn [node]
          (when (and (vector? node)
                     (map? (second node))
                     (contains? (second node) :data-math))
            [(:data-math (second node)) (last node)]))
        (nodes hiccup)))

(deftest authored-formulas-project-to-islands
  (testing "inline `$…$` becomes one island, adjacent CJK needs no spacing"
    (is (= [["inline" "x_i"]]
           (math-islands (projected-hiccup "设 $x_i$，求其积分。")))))
  (testing "emphasis wraps the island, not the other way round"
    (is (= [["inline" "x_i"]] (math-islands (projected-hiccup "**$x_i$**")))))
  (testing "TeX's own delimiters are formulas too"
    (is (= [["inline" "x_i"]] (math-islands (projected-hiccup "\\(x_i\\)"))))
    (is (= [["display" "\\frac{1}{2}"]]
           (math-islands (projected-hiccup "\\[\n\\frac{1}{2}\n\\]")))))
  (testing "a display formula on its own line splits the paragraphs around it"
    (is (= [:div
            [:p {} "before"]
            [:div {:data-math "display"} "x^2"]
            [:p {} "after"]]
           (projected-hiccup "before\n$$x^2$$\nafter"))))
  (testing "a display formula inside a paragraph stays an inline-positioned island"
    (is (= [:div
            [:blockquote
             {}
             [:p {}
              "[!IMPORTANT] Result "
              [:span {:data-math "display"} "\\boxed{x+1}."]
              " next"]]]
           (projected-hiccup "> [!IMPORTANT] Result $$ \\boxed{x+1}. $$ next")))))

(deftest authored-formulas-project-inside-inline-containers
  (testing "a link label tokenizes its own inline run and keeps its formulas"
    (is (= [["inline" "x"]]
           (math-islands (projected-hiccup "[see $x$ here](https://example.com)"))))
    (is (= [["inline" "x"] ["inline" "y"]]
           (math-islands (projected-hiccup "[$x$](https://example.com) 之后 $y$"))))
    (is (empty? (filter (fn [[_ tex]] (str/includes? tex "example"))
                        (math-islands (projected-hiccup "[a](https://e.com/$x$)"))))
        "a `$` in a destination is not text to scan"))
  (testing "table cells and headings project formulas too"
    (is (= [["inline" "n"]] (math-islands (projected-hiccup "## 共 $n$ 项"))))
    (is (= [["inline" "a"]] (math-islands (projected-hiccup "| k |\\n| - |\\n| $a$ |"))))))

(deftest authored-formulas-leave-code-and-prose-alone
  (testing "code spans and fences win over formulas"
    (is (empty? (math-islands (projected-hiccup "`$x$`"))))
    (is (empty? (math-islands (projected-hiccup "```tex\n$$\\alpha$$\n```")))))
  (testing "currency, escapes and unclosed markers stay literal"
    (is (empty? (math-islands (projected-hiccup "费用 $5 到 $10 之间"))))
    (is (= [["inline" "x"]] (math-islands (projected-hiccup "\\$5 and $x$"))))
    (is (empty? (math-islands (projected-hiccup "$$unclosed"))))
    (is (empty? (math-islands (projected-hiccup "$ x $")))))
  (testing "raw HTML inside a formula stays text"
    (is (= [["inline" "<script>alert(1)</script>"]]
           (math-islands (projected-hiccup "$<script>alert(1)</script>$"))))))

(defn- anchor-attrs
  [hiccup]
  (->> (nodes hiccup)
       (filter #(and (vector? %) (= :a (first %))))
       (map second)))

(deftest machine-local-file-destinations-survive-the-parser
  (testing "a `file:` destination keeps its href for the link classifier"
    (doseq [destination ["file:///Users/demo/report.md" "file:/Users/demo/report.md"]]
      (is (= [destination]
             (map :href (anchor-attrs (projected-hiccup (str "[doc](" destination ")")))))
          "markdown-it refuses `file:` by default, which would leave raw text")))
  (testing "every other refused scheme still never becomes an anchor"
    (doseq [destination ["javascript:alert(1)" "vbscript:msgbox(1)"
                         "data:text/html,x"]]
      (is (empty? (anchor-attrs (projected-hiccup (str "[x](" destination ")"))))
          destination))))
