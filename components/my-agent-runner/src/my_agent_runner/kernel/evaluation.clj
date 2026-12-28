(ns my-agent-runner.kernel.evaluation
  "Advisory source inspection; execution remains owned by load-string.")

(defn top-level-form-count
  "Count readable forms without eval or user tagged readers; nil means unknown.
  Reader features that require evaluation context are deliberately not emulated."
  [code]
  (try
    (binding [*read-eval* false
              *data-readers* {}
              *default-data-reader-fn* (fn [tag _]
                                        (throw (ex-info "Unknown reader tag" {:tag tag})))]
      (let [reader (java.io.PushbackReader. (java.io.StringReader. code))
            eof (Object.)]
        (loop [n 0]
          (if (identical? eof (read {:eof eof} reader))
            n
            (recur (inc n))))))
    (catch Throwable _ nil)))

(defn result-note [form-count]
  (when (and form-count (> form-count 1))
    (str "[kernel: " form-count " top-level forms executed; only the last form's return value is shown. "
         "Use prn for intermediate values or return a vector/map of the results.]\n")))
