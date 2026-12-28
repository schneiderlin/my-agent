(ns com.zihao.markdown-rendering.math-scan-test
  (:require
   [clojure.string :as str]
   [clojure.test :refer [deftest is testing]]
   [com.zihao.markdown-rendering.math-scan :as math-scan]))

(defn- at
  "Scans the formula a Markdown inline run would find at `pos`."
  ([source] (at source 0))
  ([source pos] (math-scan/inline source pos (count source))))

(defn- block
  [source]
  (math-scan/block (vec (str/split-lines source))))

(deftest inline-dollar-formulas
  (is (= {:tex "x_i" :display? false :markup "$" :length 5} (at "$x_i$")))
  (is (= "x + y" (:tex (at "$x + y$"))) "inner spaces are TeX, not delimiters")
  (is (= "\\alpha_1 + x" (:tex (at "$\\alpha_1 + x$"))))
  (is (= "x" (:tex (at "文字$x$之后" 2))) "CJK text needs no space around the island")
  (is (= "3" (:tex (at "共 $3$ 个" 2))) "a bare number is still TeX")
  (is (= "x" (:tex (at "$x$和$y$"))) "adjacent formulas close at the first `$`"))

(deftest inline-dollar-that-is-not-math
  (testing "currency and counts keep their literal dollars"
    (is (nil? (at "费用 $5 到 $10 之间" 3)))
    (is (nil? (at "$5/$10")))
    (is (nil? (at "US$1.5M")))
    (is (nil? (at "五个 $")))
    (is (nil? (at "$ x $")) "a space just inside the markers is not a formula")
    (is (nil? (at "$5 和 $x$"))) "no unescaped `$` may survive inside a formula")
  (testing "escapes stay literal"
    (is (= "x" (:tex (at "\\$5 and $x$" 8))))
    (is (nil? (at "\\$5 and $")) "an escaped dollar never opens a formula")
    (is (= "a\\$b" (:tex (at "$a\\$b$"))) "TeX may escape its own dollar"))
  (testing "a dollar inside a long run is not a delimiter"
    (is (nil? (at "$$$x$$$")))
    (is (nil? (at "$a$$b$")))
    (is (nil? (at "$$")))
    (is (nil? (at "$ $"))))
  (testing "inline formulas stay on one line"
    (is (nil? (at "$x\n+y$")))))

(deftest inline-display-formulas
  (is (= {:tex "x^2" :display? true :markup "$$" :length 7} (at "$$x^2$$")))
  (is (= "\\boxed{x+1}." (:tex (at "$$ \\boxed{x+1}. $$")))
      "display islands are trimmed inside their markers")
  (is (= "\\begin{aligned} a&=b\\\\ c&=d \\end{aligned}"
         (:tex (at "$$\\begin{aligned} a&=b\\\\ c&=d \\end{aligned}$$"))))
  (is (nil? (at "$$unclosed")))
  (is (nil? (at "$$$$")))
  (is (nil? (at "$$x\ny$$")))
  (is (= "x" (:tex (at "a$$x$$b" 1)))))

(deftest inline-bracket-formulas
  (is (= {:tex "x_i" :display? false :markup "\\(" :length 7} (at "\\(x_i\\)")))
  (is (= {:tex "\\frac{1}{2}" :display? true :markup "\\[" :length 15}
         (at "\\[\\frac{1}{2}\\]")))
  (is (nil? (at "\\\\(x\\)")) "an escaped backslash does not open a bracket formula")
  (is (nil? (at "\\(x")))
  (is (nil? (at "\\(x\n\\)")))
  (is (= "x" (:tex (at "\\[ x \\]"))) "bracket bodies are trimmed"))

(deftest inline-html-stays-text
  (is (= "<script>alert(1)</script>"
         (:tex (at "$<script>alert(1)</script>$")))
      "TeX is text; the island never becomes HTML"))

(deftest block-display-formulas
  (is (= {:tex "x^2" :lines 1 :markup "$$"} (block "$$x^2$$")))
  (is (= {:tex "\\begin{aligned}\na&=b\\\\\nc&=d\n\\end{aligned}" :lines 6 :markup "$$"}
         (block "$$\n\\begin{aligned}\na&=b\\\\\nc&=d\n\\end{aligned}\n$$")))
  (is (= {:tex "\\frac{1}{2}" :lines 3 :markup "\\["} (block "\\[\n\\frac{1}{2}\n\\]")))
  (is (= {:tex "x" :lines 2 :markup "$$"} (block "$$x\n$$"))
      "a marker with body text on its own line still opens a block"))

(deftest block-formulas-that-are-not-blocks
  (testing "an unterminated marker leaves the paragraph alone"
    (is (nil? (block "$$unclosed")))
    (is (nil? (block "$$\nno close")))
    (is (nil? (block "$$   ")))
    (is (nil? (block "$$$x$$$"))))
  (testing "trailing text keeps a marker inline"
    (is (nil? (block "$$x$$ after")))
    (is (nil? (block "$$x$$$$"))))
  (testing "a non-marker first line never opens a block"
    (is (nil? (block "text $$x$$")))
    (is (nil? (block "$$$")))
    (is (nil? (block "")))))

(deftest block-closes-at-the-first-marker
  (is (= {:tex "a" :lines 3 :markup "$$"} (block "$$\na\n$$\nb\n$$"))
      "a later marker does not extend the formula")
  (is (nil? (block "$$\na\n\\$\\$"))
      "an escaped closing marker never closes the block")
  (is (= {:tex "a\n\nb" :lines 5 :markup "$$"} (block "$$\na\n\nb\n$$")))
  (is (= {:tex "x" :lines 3 :markup "$$"} (block "  $$\n  x\n  $$"))))

(deftest opens?-recognizes-only-display-starts
  (is (= ["$$" "$$"] (math-scan/opens? "$$")))
  (is (= ["$$" "$$"] (math-scan/opens? "   $$x")))
  (is (= ["\\[" "\\]"] (math-scan/opens? "\\[x")))
  (is (nil? (math-scan/opens? "text $$")))
  (is (nil? (math-scan/opens? "\\\\(x")))
  (is (nil? (math-scan/opens? "* $$"))))
