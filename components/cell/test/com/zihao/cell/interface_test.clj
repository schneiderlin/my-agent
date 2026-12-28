(ns com.zihao.cell.interface-test
  (:require [clojure.test :refer [deftest is]]
            [com.zihao.cell.interface :as cell]))

(def quote-price
  {:id :quote-price :requires [:rate]
   :schema {:input :int :output :int}
   :impl (fn [{:keys [rate] :as env} n]
           (is (= #{:rate :call} (set (keys env))))
           (* rate n))})

(defn- order [price]
  {:id :order :schema {:input :any :output :any}
   :impl (fn [{:keys [call]} n] (call :subtotal price n))})

(deftest synchronous-calls-preserve-child-contracts
  (let [root (order quote-price)]
    (is (= 12 (cell/invoke root {:rate 4 :secret true} 3)))
    (is (= 7 (cell/invoke root {} 3 {:overrides {:quote-price (constantly 7)}})))
    (doseq [[price input opts phase]
            [[quote-price 3 {} :resources]
             [quote-price nil {} :input]
             [quote-price 3 {:overrides {:quote-price (constantly nil)}} :output]
             [(assoc quote-price :execution :unknown) 3 {} :execution]]]
      (is (= {:cell :quote-price :path [:order :subtotal] :phase phase}
             (try (cell/invoke (order price) {} input opts)
                  (catch clojure.lang.ExceptionInfo e (ex-data e))))))))
