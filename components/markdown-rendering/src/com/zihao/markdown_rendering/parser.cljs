(ns com.zihao.markdown-rendering.parser
  "Local Markdown projection. Raw HTML is text; only parser-owned tags/attrs render.

   Formula delimiters are projected as `{:data-math ...}` islands for the
   shared `math-rendering` component. Both rules are registered behind code
   spans and fences, so `` `$x$` `` and fenced TeX stay code."
  (:require ["markdown-it" :as MarkdownIt]
            [clojure.string :as str]
            [com.zihao.markdown-rendering.math-scan :as math-scan]))

(declare tokens->hiccup)

(defn- push-math!
  [state type content markup]
  (let [token (.push state type "math" 0)]
    (set! (.-content token) content)
    (set! (.-markup token) markup)
    token))

(defn- math-inline-rule
  "Inline ruler rule: one formula starting at `state.pos`, else no match.

  `state.posMax` bounds the scan to the current inline run, and `silent` is the
  parser asking whether a formula starts here without emitting a token."
  [state silent]
  (if-let [{:keys [tex display? markup length]}
           (math-scan/inline (.-src state) (.-pos state) (.-posMax state))]
    (do
      (when-not silent
        (push-math! state (if display? "math_inline_display" "math_inline") tex markup))
      (set! (.-pos state) (+ (.-pos state) length))
      true)
    false))

(defn- block-lines
  "Source lines `start-line` to `end-line`, each with its container prefix
   (blockquote marker, list indentation) removed by the block state."
  [state start-line end-line]
  (mapv #(.getLines state % (inc %) 0 false) (range start-line end-line)))

(defn- math-block-rule
  "Block ruler rule: a display formula that starts `start-line`, else no match.

  The rule is registered to interrupt paragraphs, so `$$` on its own line ends
  the paragraph above it instead of continuing it."
  [state start-line end-line silent]
  (when (math-scan/opens? (.getLines state start-line (inc start-line) 0 false))
    (when-let [{:keys [tex lines markup]}
               (math-scan/block (block-lines state start-line end-line))]
      (when-not silent
        (let [token (push-math! state "math_block" tex markup)]
          (set! (.-map token) #js [start-line (+ start-line lines)])
          (set! (.-line state) (+ start-line lines))))
      true)))

(defn- validate-link
  "Parser-side destination policy. `file:` is the one scheme this projection
   keeps beyond markdown-it's default allowlist, because a machine-local file
   link is authored that way and the host renderer, not the parser, decides what
   it means. Everything else keeps the default refusal (`javascript:`,
   `vbscript:`, `data:`, …): the renderer fails closed on kinds it does not own,
   so a permissive parse stays a parse and never a capability."
  [url]
  (let [value (str/lower-case (str url))]
    (or (str/starts-with? value "file:")
        (not (re-find #"^(vbscript|javascript|file|data):" value)))))

(defonce ^:private parser
  (let [parser (MarkdownIt. #js {:html false :linkify true})]
    ;; Behind `fence`: a fenced TeX block is code, never a formula. The `alt`
    ;; chain lets a display formula terminate a paragraph.
    (.. parser -block -ruler
        (after "fence" "math_block" math-block-rule
               #js {:alt #js ["paragraph" "reference" "blockquote" "list"]}))
    ;; Before `escape`: markdown's escape rule would otherwise turn `\(` into a
    ;; literal paren. `\$` still escapes, because this rule declines it.
    (.. parser -inline -ruler
        (before "escape" "math_inline" math-inline-rule))
    (aset parser "validateLink" validate-link)
    parser))

(defn- attrs [token]
  (into {}
        (keep (fn [[key value]]
                (when (contains? #{"href" "title" "src" "alt" "start"} key)
                  [(keyword key) value])))
        (js->clj (.-attrs token))))

(defn- leaf [token]
  (case (.-type token)
    "inline" (tokens->hiccup (array-seq (.-children token)))
    "text" [(.-content token)]
    "code_inline" [[:code (.-content token)]]
    ("fence" "code_block")
    (let [lang (first (str/split (str/trim (or (.-info token) "")) #"\s+"))
          [start end] (.-map token)
          ;; markdown-it also emits a fence at EOF. Only an explicit closer
          ;; occupies an extra line beyond the opener and the body.
          closed? (and (= "fence" (.-type token))
                       (or (empty? (.-content token)) (str/ends-with? (.-content token) "\n"))
                       (= (- end start 2) (count (re-seq #"\n" (.-content token)))))]
      [(with-meta [:pre [:code {:class (str "language-" lang)} (.-content token)]]
         (when closed? {:fence-start start}))])
    "softbreak" ["\n"]
    "hardbreak" [[:br]]
    "image" [[:img (assoc (attrs token) :alt (.-content token))]]
    "hr" [[:hr]]
    ;; Formula islands. Inline display formulas sit inside a paragraph, where a
    ;; `:div` is not allowed, so every island host is a `:span`; the island
    ;; renders a display formula as its own block.
    "math_inline" [[:span {:data-math "inline"} (.-content token)]]
    "math_inline_display" [[:span {:data-math "display"} (.-content token)]]
    "math_block" [[:div {:data-math "display"} (.-content token)]]
    [(.-content token)]))

(defn- tokens->hiccup
  "Fold a markdown-it token stream into hiccup.

  `hidden` tokens are the parser's \"emit no block wrapper\" signal; markdown-it
  sets it on the paragraph tokens of a tight list. Skipping them keeps a tight
  `- a` item as `[:li {} \"a\"]` rather than `[:li {} [:p {} \"a\"]]`, which
  otherwise reintroduces paragraph margins inside every list item."
  [tokens]
  (first
   (reduce (fn [stack token]
             (if (.-hidden token)
               stack
               (case (.-nesting token)
                 1 (conj stack (with-meta [(keyword (.-tag token)) (attrs token)]
                                 (when (= "table_open" (.-type token))
                                   {:source (aget token "tableSource")})))
                 -1 (let [node (peek stack) stack (pop stack)]
                      (update stack (dec (count stack)) conj node))
                 (update stack (dec (count stack)) into (leaf token)))))
           [[]] tokens)))

(defn hiccup
  "Project Markdown source into the shared render tree."
  [source]
  (let [source (or source "")
        tokens (array-seq (.parse parser source #js {}))
        lines (delay (str/split source #"\r\n?|\n" -1))]
    (doseq [token tokens :when (= "table_open" (.-type token))]
      (let [[start end] (.-map token)]
        (aset token "tableSource" (str/join "\n" (subvec @lines start end)))))
    (into [:div] (tokens->hiccup tokens))))
