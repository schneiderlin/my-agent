(ns server-aot-test
  {:clj-kondo/config '{:lint-as {babashka.fs/with-temp-dir clojure.core/let}}}
  (:require [babashka.fs :as fs]
            [babashka.process :as process]
            [clojure.string :as str]
            [clojure.test :refer [deftest is run-tests]]
            [server-build :as build]
            [server-libs :as libs]))

(deftest incremental-desktop-aot
  (fs/with-temp-dir [tmp {}]
    (let [src (fs/path tmp "src")
          entry (fs/file src "com/zihao/my_agent_missionary/desktop.clj")
          work (fs/path tmp "work")
          deps (filterv fs/regular-file? (remove keyword? (libs/classpath)))
          paths (into [src] deps)
          run #(build/build! work paths :server/aot)
          write! #(spit entry (str "(ns com.zihao.my-agent-missionary.desktop) (defn -main [] (print " % "))"))
          ;; No source directory at launch: the generated classes must work on their own.
          launch #(-> (process/shell {:out :string} "java" "-cp" (str/join ":" (cons % deps))
                                     "clojure.main" "-m" "com.zihao.my-agent-missionary.desktop") :out)]
      (fs/create-dirs (fs/parent entry))
      (write! 17)
      (let [{:keys [output reason]} (run)]
        (is (= :cold reason))
        (is (= "17" (launch output)))
        (build/build! work paths :server/libs)
        (let [combined (build/build! work paths :server/jars)]
          (is (= :verified (:aot combined) (:libs combined)))
          (is (empty? (:rebuilt combined)))
          (is (= "17" (launch (fs/path (:output combined) "lib/desktop.jar")))))
        (fs/delete output)
        (is (= :verified (:reason (run))))
        (is (= "17" (launch output)))
        (write! 29)
        (is (= "29" (launch (:output (run)))))
        (is (= :verified (:reason (run))))))))

(let [{:keys [fail error]} (run-tests)]
  (when (pos? (+ fail error)) (System/exit 1)))
