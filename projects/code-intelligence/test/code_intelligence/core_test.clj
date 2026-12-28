(ns code-intelligence.core-test
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is]]
            [code-intelligence.core :as ci]))

(defn- file [path text] {:path path :text text :blob (str (hash text))})

(defn- lookup [scope files line token]
  (let [{:keys [path text]} (first files)
        col (inc (str/index-of (nth (str/split-lines text) (dec line)) token))]
    (ci/query {:scope scope :snapshot "worktree" :files files :path path :line line :column col})))

(deftest javac-rejects-recovery-symbols
  (let [source (file "X.java" (str "class Base { void send(String s) {}\r\n void send(Integer i) {} }\r\n"
                                   "class X extends Base { int field;\r\n void run(int arg){\r\n"
                                   "\tint local = arg;\r\n\t/* 😀 */ send(\"ok\");\r\n"
                                   "send(null);\r\nsend(Missing.get());\r\n"
                                   "Runnable f = new Runnable(){ public void run(){ send(local); field++; } }; }}"))
        jump #(get-in (lookup "java" [source] %1 %2) [:targets 0 :line])]
    (is (= 4 (jump 5 "arg")))
    (is (= 1 (jump 6 "send")))
    (is (nil? (jump 7 "send")))
    (is (nil? (jump 8 "send")))
    (is (= 2 (jump 9 "send")))
    (is (= 5 (jump 9 "local")))
    (is (= 3 (jump 9 "field")))))

(deftest resolution-depends-on-the-complete-input-set
  (let [caller (file "X.java" "class X { int value = A.get(); }")
        a (file "main/A.java" "class A { static int get(){ return 0; } }")
        b (file "main/A.java" "class A {\n static int get(){ return 1; } }")
        other (assoc b :path "test/A.java")
        query #(lookup %1 (into [caller] %2) 1 "get")]
    (is (= 1 (get-in (query "one" [a]) [:targets 0 :line])))
    (is (= 2 (get-in (query "two" [b]) [:targets 0 :line])))
    (is (= (query "fresh" [b]) (query "one" [b])))
    (is (= #{"main/A.java" "test/A.java"} (set (map :path (:targets (query "one" [a other]))))))
    (is (= "unresolved" (:status (query "one" []))))
    (is (= 1 (get-in (with-redefs [ci/profile "changed"] (query "two" [a])) [:targets 0 :line])))))

(deftest clojure-binding-and-platform-identity
  (let [a (file "a.cljc" (str "(ns a (:require [b :as b :refer [run] :rename {run go}]))\n"
                              "(defn- f [{:keys [x]}]\n (let [x (inc x)]\n  (go x)))\n"
                              "(defmacro m [] nil)\n(m)\n(f {})\n(b/run 0)"))
        b (file "b.cljc" "(ns b)\n#?(:clj (defn run [x] x)\n   :cljs (defn run [x] x))")
        lines #(set (map :line (:targets (lookup "clj" [a b] %1 %2))))]
    (is (= #{2} (lines 3 "x)")))
    (is (= #{3} (lines 4 "x")))
    (is (= #{5} (lines 6 "m")))
    (is (= #{2} (lines 7 "f")))
    (is (= #{2 3} (lines 4 "go") (lines 8 "b/run")))
    (let [client (file "client.cljs" "(ns client (:require [b :as b]))\n(b/run 0)")]
      (is (= [3] (mapv :line (:targets (lookup "cljs" [client b] 2 "b/run")))))
      (is (= #{"b.cljs" "b.cljc"}
             (set (:need (ci/query {:discover true :files [client] :path "client.cljs" :line 2 :column 2}))))))))
