(ns com.zihao.agent-thread-directory.interface.handle
  "Stable, human-readable Thread handles.

   A Thread id is opaque, so anything that has to *name* a Thread — a model's
   tool argument, a reply address, a UI chip — needs a short stable handle. It is
   allocated once, when the Thread row is written, and never changes: a title can
   be renamed and a compaction can drop history, but the handle keeps pointing at
   the same Thread.

   Uniqueness is per account and is resolved by the writer inside the same
   transaction as the insert, so no caller's earlier read can produce a
   duplicate."
  (:require [clojure.string :as str]))

(def max-length
  "Long enough to stay readable, short enough that a `-2` suffix still reads as
   the same handle."
  24)

(def ^:private fallback "thread")

(defn slug
  "The handle-shaped form of `text`: letters, digits and single dashes, at most
   `max-length` characters. Empty when nothing usable survives."
  [text]
  (let [kept (-> (str text)
                 str/lower-case
                 (str/replace #"[^\p{L}\p{N}]+" "-")
                 (str/replace #"^-+|-+$" ""))
        cut (subs kept 0 (min max-length (count kept)))]
    (str/replace cut #"-+$" "")))

(defn allocate
  "`base` when this account does not hold it yet, else the first free `base-2`,
   `base-3`, … Deterministic on purpose: the same account state always produces
   the same handle."
  [base taken]
  (let [base (let [derived (slug base)]
               (if (str/blank? derived) fallback derived))]
    (if (contains? taken base)
      (first (remove taken (map #(str base "-" %) (iterate inc 2))))
      base)))
