(ns com.zihao.design-system.test-runner
  (:require
   [clojure.test :as test]
   [com.zihao.design-system.theme-test]))

(defn -main [& _]
  (let [{:keys [fail error]}
        (test/run-tests 'com.zihao.design-system.theme-test)]
    (when (pos? (+ fail error))
      (System/exit 1))))
