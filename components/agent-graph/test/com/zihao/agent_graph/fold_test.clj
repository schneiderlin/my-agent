(ns com.zihao.agent-graph.fold-test
  (:require [clojure.test :refer [deftest is testing]]
            [com.zihao.agent-graph.fold :as fold]))

(defn- point [chat-id]
  {:chat-id chat-id :message-id ""})

(defn- chain [id premises conclusion created-at]
  {:id id :premises premises :conclusion conclusion
   :created-at created-at :provenance [(point "source")]})

(deftest repeated-node-keeps-first-definition-and-ordered-evidence
  (let [a {:chat-id "lesson" :message-id "first"}
        b {:chat-id "lesson" :message-id "second"}
        original {:id "z" :name "Light" :statement "The lamp is lit."
                  :aliases ["Glowing"] :provenance [a]}
        later (assoc original :name "Lamp" :statement "The light is on."
                     :aliases ["Glowing" "Lit"] :provenance [a b])
        nodes (:nodes (fold/fold-lines [original {:id "a"} later] []))]
    (is (= ["z" "a"] (mapv :id nodes)))
    (is (= (assoc original :aliases ["Glowing" "The light is on." "Lit"]
                           :provenance [a b])
           (first nodes)))))

(deftest chain-identity-ignores-premise-order
  (let [{:keys [chains]}
        (fold/fold-lines
          []
          [(chain "arg_1" ["a" "b"] "c" "1")
           (assoc (chain "arg_2" ["b" "a"] "c" "2") :provenance [(point "other")])])]
    (is (= ["arg_1"] (mapv :id chains)) "the first assertion names the derivation")
    (is (not (contains? (first chains) :aliases)))
    (is (= [(point "source") (point "other")] (:provenance (first chains)))
        "a second source unions into the same derivation")
    (is (= "a+b>c" (fold/chain-key ["b" "a"] "c")))))

(deftest fold-never-mutates-its-input-lines
  (let [node {:id "n_1" :name "n" :statement "s" :aliases []
              :created-at "1" :provenance [(point "source")]}
        repeated (assoc node :statement "another phrasing" :created-at "2"
                        :provenance [(point "other")])
        lines [node repeated]
        snapshot (vec lines)]
    (is (= "n_1" (:id (first (:nodes (fold/fold-lines lines []))))))
    (is (= snapshot lines))))

(deftest simplifier-drops-premise-supersets
  (testing "a->b, b->c already imply a->c and {a,b}->c more cheaply"
    (let [simplified (fold/simplify-chains
                       [(chain "arg_ab" ["a"] "b" "1")
                        (chain "arg_bc" ["b"] "c" "2")
                        (chain "arg_ac" ["a"] "c" "3")
                        (chain "arg_abc" ["a" "b"] "c" "4")])]
      (is (= ["arg_ab" "arg_bc"] (mapv :id simplified)))
      (is (= simplified (fold/simplify-chains simplified))))))

(deftest a-missing-joint-premise-prevents-pruning
  (let [rules [(chain "ab" ["a"] "b" "1")
               (chain "bcd" ["b" "c"] "d" "2")
               (chain "abd" ["a" "b"] "d" "3")]]
    (is (= rules (fold/simplify-chains rules)) "a implies b, but cannot establish c")))

(deftest simplifier-keeps-distinct-conclusions-and-line-order
  (let [simplified (fold/simplify-chains
                     [(chain "arg_bc" ["b"] "c" "2")
                      (chain "arg_ab" ["a"] "b" "1")])]
    (is (= ["arg_bc" "arg_ab"] (mapv :id simplified)))
    (is (= [] (fold/simplify-chains [])))
    (is (= [(chain "arg_ab" ["a"] "b" "1")]
           (fold/simplify-chains [(chain "arg_ab" ["a"] "b" "1")])))))
