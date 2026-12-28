(ns com.zihao.markdown-rendering.math-scan
  "TeX delimiter scanning for the browser Markdown projection.

   This namespace decides only where a formula starts and ends; it never reads
   TeX. Typesetting belongs to the shared `math-rendering` island, and rule
   ordering, container prefixes (`>` markers, list indentation) and the render
   tree belong to `parser.cljs`.

   Both entry points are pure and take plain strings, so every delimiter
   boundary is testable without a JavaScript runtime.

   Delimiters:

   - `$...$` — inline formula, on one line, no space just inside the markers.
   - `$$...$$` — display formula; a block when it starts a line, an inline
     display island when it appears inside a paragraph.
   - `\\(...\\)` / `\\[...\\]` — TeX's own delimiters, inline and display.

   A delimiter stays literal text when it is backslash-escaped, belongs to a
   longer run of dollars (`$$$`), is unclosed, is empty, or carries an
   unescaped copy of its own closing delimiter — the shapes where guessing
   would be worse than showing the source."
  (:require [clojure.string :as str]))

(def ^:private blanks
  "Whitespace on either side of an inline delimiter. U+3000 is included because
   authored Chinese text uses the ideographic space as a word separator."
  #{\space \tab \newline \return \formfeed \u3000})

(def ^:private newlines #{\newline \return})

(defn- blank? [ch] (contains? blanks ch))

(defn- newline? [ch] (contains? newlines ch))

(defn- char-code [ch] #?(:clj (int ch) :cljs (.charCodeAt ch 0)))

(defn- digit? [ch] (and ch (<= 0x30 (char-code ch) 0x39)))

(defn- previous [s index] (get s (dec index)))

(defn- escaped?
  "True when the character at `index` is preceded by an odd run of backslashes."
  [s index]
  (loop [i (dec index) n 0]
    (if (and (>= i 0) (= \\ (nth s i)))
      (recur (dec i) (inc n))
      (odd? n))))

(defn- run-width
  "Number of consecutive `ch` characters starting at `index`."
  [s index ch]
  (loop [i index]
    (if (= ch (get s i)) (recur (inc i)) (- i index))))

(defn- dollar-run?
  "True when `index` starts a standalone run of exactly two dollars.

   A run of three or more is never a delimiter, and a position inside a run is
   not a delimiter start."
  [s index]
  (and (= 2 (run-width s index \$))
       (not= \$ (previous s index))))

(defn- unescaped-at?
  [s index marker]
  (and (<= (+ index (count marker)) (count s))
       (= marker (subs s index (+ index (count marker))))
       (not (escaped? s index))))

(defn- contains-unescaped?
  [s marker]
  (loop [i 0]
    (if (> (+ i (count marker)) (count s))
      false
      (if (unescaped-at? s i marker)
        true
        (recur (inc i))))))

(defn- tex
  "One captured formula body, or nil when the capture is not a formula.

   An empty body, or a body holding an unescaped copy of its own closing
   delimiter, means the pair was punctuation rather than math."
  [body delimiter]
  (let [tex (str/trim body)]
    (when (and (seq tex) (not (contains-unescaped? tex delimiter)))
      tex)))

(defn- scan-inline-dollar
  [src pos end]
  (let [opening (get src (inc pos))]
    (when (and opening (not (blank? opening)))
      (loop [i (+ pos 2)]
        (when (< i end)
          (let [ch (nth src i)]
            (cond
              ;; Inline TeX stays on one line; a line break means the author
              ;; wrote prose with stray dollars.
              (newline? ch)
              nil

              ;; A closing `$` keeps the formula off the inside of a whitespace
              ;; run and away from a trailing digit: `费用 $5 到 $10 之间` stays
              ;; prices, while `共 $3$ 个` and `$x=3$` stay math.
              (and (= \$ ch)
                   (not (escaped? src i))
                   (= 1 (run-width src i \$))
                   (not (blank? (previous src i)))
                   (not (digit? (get src (inc i)))))
              (when-let [tex (tex (subs src (inc pos) i) "$")]
                {:tex tex :display? false :markup "$" :length (- (inc i) pos)})

              :else
              (recur (inc i)))))))))

(defn- scan-inline-dollars
  [src pos end]
  (loop [i (+ pos 2)]
    (when (< i end)
      (let [ch (nth src i)]
        (cond
          (newline? ch)
          nil

          (and (= \$ ch) (not (escaped? src i)) (dollar-run? src i))
          (when-let [tex (tex (subs src (+ pos 2) i) "$$")]
            {:tex tex :display? true :markup "$$" :length (- (+ i 2) pos)})

          :else
          (recur (inc i)))))))

(defn- scan-inline-bracket
  [src pos end open close display?]
  (loop [i (+ pos (count open))]
    (when (< i end)
      (cond
        (newline? (nth src i))
        nil

        (unescaped-at? src i close)
        (when-let [tex (tex (subs src (+ pos (count open)) i) close)]
          {:tex tex :display? display? :markup open
           :length (- (+ i (count close)) pos)})

        :else
        (recur (inc i))))))

(defn inline
  "Reads one formula whose opening delimiter starts at `pos`.

   Scans `src` in `[pos end)`, the window the Markdown layer bounds to one
   inline content run.

   Returns `{:tex, :display?, :markup, :length}` — trimmed TeX source, whether
   it renders as display, the opening delimiter, and the characters to consume —
   or nil when `pos` does not open a closed formula."
  [src pos end]
  (when (and (< pos end) (<= end (count src)))
    (let [width (when (and (= \$ (get src pos))
                           (not= \$ (previous src pos)))
                  (if (= \$ (get src (inc pos))) 2 1))]
      (cond
        (= 1 width)
        (scan-inline-dollar src pos end)

        (= 2 width)
        (scan-inline-dollars src pos end)

        (unescaped-at? src pos "\\(")
        (scan-inline-bracket src pos end "\\(" "\\)" false)

        (unescaped-at? src pos "\\[")
        (scan-inline-bracket src pos end "\\[" "\\]" true)))))

(defn opens?
  "The `[open close]` display delimiters when this line starts a display
   formula, or nil."
  [line]
  (let [line (str/triml line)]
    (cond
      (str/starts-with? line "$$") ["$$" "$$"]
      (str/starts-with? line "\\[") ["\\[" "\\]"])))

(defn- close-index
  "Index of the first closing delimiter in `line`, or nil."
  [line close]
  (loop [i 0]
    (when (<= (+ i (count close)) (count line))
      (if (and (unescaped-at? line i close)
               (or (not= "$$" close) (dollar-run? line i)))
        i
        (recur (inc i))))))

(defn- block-body
  [lines open close body]
  (loop [i 1 body body]
    (when (< i (count lines))
      (let [line (str/trimr (nth lines i))]
        (if-let [close-at (close-index line close)]
          (when (str/blank? (subs line (+ close-at (count close))))
            (let [body (cond-> body
                         (not (str/blank? (subs line 0 close-at)))
                         (conj (str/trimr (subs line 0 close-at))))]
              (when-let [tex (tex (str/join "\n" body) close)]
                {:tex tex :lines (inc i) :markup open})))
          (recur (inc i) (conj body line)))))))

(defn block
  "Reads a display formula that starts the first of `lines`.

   `lines` are the container-stripped source lines of the enclosing block, so
   blockquote markers and list indentation are already gone.

   Returns `{:tex, :lines, :markup}` — trimmed TeX source, how many lines the
   formula spans, and the opening delimiter — or nil when the first line does
   not open a closed formula (an unterminated `$$`, or a marker that is merely
   punctuation)."
  [lines]
  (when-let [first-line (first lines)]
    (when-let [[open close] (opens? first-line)]
      (let [first-line (str/triml first-line)
            rest-of-line (subs first-line (count open))]
        (if-let [close-at (close-index rest-of-line close)]
          ;; `$$x^2$$` alone on its line closes the formula there; trailing
          ;; text keeps it inline instead of swallowing the line.
          (when (str/blank? (subs rest-of-line (+ close-at (count close))))
            (when-let [tex (tex (subs rest-of-line 0 close-at) close)]
              {:tex tex :lines 1 :markup open}))
          (block-body lines open close
                      (if (str/blank? rest-of-line)
                        []
                        [(str/trimr rest-of-line)])))))))
