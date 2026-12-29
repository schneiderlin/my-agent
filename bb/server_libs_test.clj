(ns server-libs-test
  {:clj-kondo/config '{:lint-as {babashka.fs/with-temp-dir clojure.core/let}}}
  (:require [babashka.fs :as fs]
            [clojure.test :refer [deftest is run-tests]]
            [server-build :as build]))

(deftest edits-recovery-and-classpath-order
  (fs/with-temp-dir [tmp {}]
    (let [work (fs/path tmp "work")
          a (fs/create-dirs (fs/path tmp "a"))
          b (fs/create-dirs (fs/path tmp "b"))
          external (fs/path tmp "outside.jar")
          run #(-> (build/build! work [a external b] :server/libs) :rebuilt)
          output #(fs/path work "out/libs/lib" (str % ".jar"))
          contents #(seq (fs/read-all-bytes (output %)))]
      (spit (fs/file a "a.clj") "one")
      (spit (fs/file b "b.clj") "two")
      (spit (fs/file external) "external")
      (is (= (mapv str [a b]) (run)))
      (is (empty? (run)))
      (let [inventory (fs/file work "out/libs/jvm-libraries.txt")]
        (fs/delete inventory)
        (is (empty? (run)))
        (is (= "lib/1.jar outside.jar\n" (slurp inventory))))
      (let [before (contents 0)]
        (spit (fs/file a "a.clj") "new")
        (is (= [(str a)] (run)))
        (is (not= before (contents 0))))
      (let [expected (contents 2)]
        (fs/delete (output 2))
        (is (empty? (run)))
        (is (= expected (contents 2)))
        (fs/delete-tree (fs/path work "objects"))
        (fs/delete (output 2))
        (is (= (mapv str [a b]) (run)))
        (is (= expected (contents 2)))
        (is (empty? (:rebuilt (build/build! work [b external] :server/libs))))
        (is (= expected (contents 0)))
        (is (not (fs/exists? (output 2))))
        (is (= "external" (slurp (fs/file (output 1)))))))))

(let [{:keys [fail error]} (run-tests)]
  (when (pos? (+ fail error)) (System/exit 1)))
