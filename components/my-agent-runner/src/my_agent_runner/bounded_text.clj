(ns my-agent-runner.bounded-text
  "The single bounded-text boundary.

   Every surface that hands text to a caller - a shell window, a file read, a
   cell's stdout - gets its text bounded here and only here. Bounding keeps the
   head and the tail, inserts one marker where content was removed, and reports
   the dropped byte count as data, so a caller can ask for the rest instead of
   believing the marker is the whole story.

   Byte accounting, not character accounting: a UTF-8 character is up to four
   bytes, so a character budget would let a CJK or emoji stream through at four
   times the intended size. `processes` keeps raw bytes for cursor reads and
   never formats text; this namespace is the only place that shapes a result."
  (:import [java.util Arrays]))

(def default-byte-limit
  "32 KiB: a screen of log lines plus the marker."
  (* 32 1024))

(def tool-return-bytes
  "Budget for one tool return. Separate from the collect budget on purpose: what
   a caller reads once and what a stream is allowed to accumulate are different
   limits."
  50000)

(def truncation-marker
  "The marker is part of the returned text, because that text is the only thing
   the model reads."
  "\n[... output truncated ...]\n")

(def ^:private chunk-chars 1024)

(defn- marker-bytes []
  (alength (.getBytes truncation-marker "UTF-8")))

(defn collector
  "Collect at most `byte-limit` bytes of UTF-8 text, including the marker."
  ([] (collector default-byte-limit))
  ([byte-limit]
   (let [budget (max (+ (marker-bytes) 8) (long byte-limit))]
     (atom {:budget budget
            :side-limit (quot (- budget (marker-bytes)) 2)
            :text "" :retained-bytes 0 :total-bytes 0 :truncated false}))))

(defn- continuation? [bytes i]
  (= 0x80 (bit-and 0xC0 (bit-and 0xFF (aget bytes i)))))

(defn- prefix [bytes limit]
  (let [n (alength bytes)
        end (loop [i (min n limit)]
              (if (and (< i n) (pos? i) (continuation? bytes i))
                (recur (dec i)) i))]
    {:text (String. (Arrays/copyOfRange bytes 0 end) "UTF-8") :bytes end}))

(defn- suffix [bytes limit]
  (let [n (alength bytes)
        start (loop [i (max 0 (- n limit))]
                (if (and (< i n) (continuation? bytes i))
                  (recur (inc i)) i))]
    {:text (String. (Arrays/copyOfRange bytes start n) "UTF-8")
     :bytes (- n start)}))

(defn- append-chunk [{:keys [budget side-limit] :as state} chunk]
  (let [n (alength (.getBytes chunk "UTF-8"))
        state (update state :total-bytes + n)]
    (if (:truncated state)
      (let [tail (suffix (.getBytes (str (:tail state) chunk) "UTF-8") side-limit)]
        (assoc state :tail (:text tail)
               :retained-bytes (+ (:head-bytes state) (:bytes tail))))
      (let [text (str (:text state) chunk)
            retained (+ (:retained-bytes state) n)]
        (if (<= retained budget)
          (assoc state :text text :retained-bytes retained)
          (let [bytes (.getBytes text "UTF-8")
                head (prefix bytes side-limit)
                tail (suffix bytes side-limit)]
            {:budget budget :side-limit side-limit
             :head (:text head) :head-bytes (:bytes head)
             :tail (:text tail) :retained-bytes (+ (:bytes head) (:bytes tail))
             :total-bytes (:total-bytes state) :truncated true}))))))

(defn- append-range! [sink source offset length]
  ;; Never convert or concatenate an entire caller-owned string/char array.
  ;; Candidate strings and encoded arrays stay bounded even after truncation.
  (locking sink
    (loop [offset offset remaining length]
      (when (pos? remaining)
        (let [n (min chunk-chars remaining)
              chunk (if (string? source)
                      (subs source offset (+ offset n))
                      (String. source (int offset) (int n)))]
          (swap! sink append-chunk chunk)
          (recur (+ offset n) (- remaining n))))))
  nil)

(defn append! [sink text]
  (append-range! sink text 0 (count text)))

(defn writer [sink]
  (reify java.io.Writer
    ;; Jolt dispatches java.io.Writer overloads through one variadic method.
    (write [_ & args]
      (let [[source offset length] args]
        (if (number? source)
          (append! sink (str (char source)))
          (append-range! sink source (or offset 0)
                         (or length (if (string? source)
                                      (count source) (alength source)))))))
    (flush [_] nil)
    (close [_] nil)))

(defn snapshot
  "Dropped bytes count original input omitted, not the inserted marker."
  [sink]
  (let [{:keys [text head tail retained-bytes total-bytes truncated]} @sink]
    {:text (if truncated (str head truncation-marker tail) text)
     :truncated truncated
     :total-bytes total-bytes
     :dropped-bytes (- total-bytes retained-bytes)}))

(defn bound
  "One complete text value, bounded: head, marker, tail, and the dropped count."
  ([text] (bound default-byte-limit text))
  ([byte-limit text]
   (let [sink (collector byte-limit)]
     (append! sink (or text ""))
     (snapshot sink))))
