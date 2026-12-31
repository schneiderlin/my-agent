(ns com.zihao.agent-thread-directory.handle-test
  (:require [clojure.test :refer [deftest is testing]]
            [com.zihao.agent-thread-directory.interface.handle :as handle]))

(deftest a-handle-is-a-short-readable-name
  (is (= "parser-scan" (handle/slug "Parser Scan")))
  (is (= "code-review-2" (handle/slug "  code   review 2  ")))
  (is (= "" (handle/slug "!!!")))
  (is (= "" (handle/slug nil)))
  (testing "a title that is not latin still names the Thread"
    (is (= "重构代码" (handle/slug "重构代码"))))
  (testing "a long title is cut, without trailing punctuation"
    (is (= "abcdefghij-klmnopqrstuv" (handle/slug "abcdefghij-klmnopqrstuv-xyz")))
    (is (= handle/max-length (count (handle/slug (apply str (repeat 100 "a"))))))))

(deftest allocation-is-unique-and-deterministic
  (is (= "parser" (handle/allocate "Parser" #{})))
  (is (= "parser" (handle/allocate "parser" #{"other"})))
  (testing "a taken handle extends rather than collides"
    (is (= "parser-2" (handle/allocate "parser" #{"parser"})))
    (is (= "parser-3" (handle/allocate "parser" #{"parser" "parser-2"})))
    (is (= "parser-2" (handle/allocate "parser" #{"parser" "parser-3"}))
        "the first free number wins, so the result is reproducible"))
  (testing "an unusable request still produces a handle"
    (is (= "thread" (handle/allocate nil #{})))
    (is (= "thread" (handle/allocate "!!!" #{})))
    (is (= "thread-2" (handle/allocate "" #{"thread"})))))
