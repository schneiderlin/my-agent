(ns com.zihao.design-system.theme-test
  (:require
   [clojure.test :refer [deftest is]]
   [com.zihao.design-system.interface :as theme]))

(deftest token-properties-preserve-values-and-namespace-segments
  (is (= "--web-ui-color-accent" (theme/token-name "color/accent")))
  (is (= {"--web-ui-color-accent" "#112233" "--web-ui-weight" 500}
         (theme/theme-style {:color/accent "#112233" :weight 500}))))

(deftest only-declared-variants-contribute-in-declaration-order
  (let [dimensions [{:id :a :default "plain" :variants {"plain" {:x 1 :y 2}}}
                    {:id :b :default "off" :variants {"off" {} "on" {:y 3}}}]]
    (is (= {:tokens {:x 1 :y 3 :z 4} :selections {:a "plain" :b "on"}}
           (theme/resolve-variants {:z 4} dimensions
                                   {:a "removed" :b "on" :extra {:z 5}})))
    (is (= {:x 1 :y 2} (:tokens (theme/resolve-variants {} dimensions nil))))))

(deftest roles-reference-bound-or-default-tokens
  (let [contract {:button-bg {:default :color/accent}
                  :panel-bg {:default :color/surface}}]
    (is (= {"--web-ui-role-button-bg" "var(--web-ui-color-danger)"
            "--web-ui-role-panel-bg" "var(--web-ui-color-surface)"}
           (theme/role-style contract {:button-bg :color/danger})))))

(deftest invalid-tokens-report-their-paths
  (let [contract {:font/body :font-family :color/accent :color}
        tokens {:font/body "Inter;position:fixed" :color/accent "#112233" :unexpected 1}]
    (is (= {[:tokens :font/body] :invalid-token-value
            [:tokens :unexpected] :unknown-token}
           (into {} (map (juxt :path :code)) (theme/validate-tokens contract tokens [:tokens]))))
    (is (= :invalid-tokens (:code (first (theme/validate-tokens contract nil [:tokens])))))))
