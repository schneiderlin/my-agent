(ns my-agent-runner.apply-patch-test
  (:require [babashka.fs :as fs]
            [clojure.test :refer [deftest is run-tests]]
            [my-agent-runner.apply-patch :as patch]))

(defn- update-text [original body]
  (let [patch-text (str "*** Begin Patch\n*** Update File: example\n" body "\n*** End Patch")]
    (patch/patched-text! original (first (patch/parse! patch-text)))))

(deftest preflight-before-any-file-change
  (let [dir (fs/create-temp-dir)
        file #(str (fs/path dir %))
        apply! #(patch/apply-patch! (str dir) (str "*** Begin Patch\n" % "\n*** End Patch"))]
    (try
      (doseq [name ["a" "b" "c"]] (spit (file name) "old"))
      (let [body (str "*** Update File: a\n@@\n-old\n+new\n*** Delete File: b\n"
                      "*** Add File: nested/new\n+new\n*** Update File: c\n@@\n-")]
        (is (thrown-with-msg? Exception #"c:\nmissing" (apply! (str body "missing\n+fixed"))))
        (is (= ["old" "old" "old"] (mapv #(slurp (file %)) ["a" "b" "c"])))
        (is (not (fs/exists? (file "nested"))))
        (is (thrown? Exception (apply! "*** Update File: a\n*** Move to: b\n*** Delete File: ./b")))
        (is (= 4 (apply! (str body "old\n+fixed"))))
        (is (= "fixed" (slurp (file "c")))))
      (finally (fs/delete-tree dir)))))

(deftest strongest-match-wins-and-context-keeps-original-spelling
  (is (= " x\nx  \ny" (update-text " x\nx  \nx" "@@\n-x\n+y")))
  (is (= " x\ny" (update-text " x\nx  " "@@\n-x\n+y")))
  (is (= "—\ny" (update-text "—\n  -" "@@\n--\n+y")))
  (is (= "  “a” — b\nnew\n" (update-text "  “a” — b\nold\n" "@@\n \"a\" - b\n-old\n+new"))))

(deftest hunks-only-look-forward-in-the-original
  (is (thrown-with-msg? Exception #"missing.*example" (update-text "x" "@@ missing\n-x\n+y")))
  (is (thrown? Exception (update-text "x\nsection" "@@ section\n-x\n+y")))
  (is (thrown? Exception (update-text "a\nb" "@@\n-b\n+c\n@@\n-a\n+d")))
  (is (thrown? Exception (update-text "a" "@@\n-a\n+b\n@@\n-b\n+c")))
  (is (= "a\nb\nc\nd" (update-text "a\nc\na" "@@ a\n+b\n@@\n-a\n+d\n*** End of File"))))

(defn -main [& _]
  (let [{:keys [fail error]} (run-tests 'my-agent-runner.apply-patch-test)]
    (when (pos? (+ fail error)) (System/exit 1))))
