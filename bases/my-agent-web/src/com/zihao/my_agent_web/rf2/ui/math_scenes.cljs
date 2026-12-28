(ns com.zihao.my-agent-web.rf2.ui.math-scenes
  (:require [com.zihao.agent-rf2-chat-surface.interface :as chat]
            [com.zihao.my-agent-web.rf2.ui.design-system :as ds]
            [com.zihao.my-agent-web.rf2.ui.learning-machine.event :as learning-event]
            [com.zihao.my-agent-web.rf2.ui.learning-machine.fixtures :as learning-fixtures]
            [com.zihao.my-agent-web.rf2.ui.learning-machine.view :as learning-view]
            [re-frame.core :as rf]
            [com.zihao.re-frame-playbook.interface :as pb]
            [reagent.core :as r]))

(def scene-id ::markdown)
(def learning-scene-id ::learning)

(defn- projection
  "A hand-built render tree, so the island contract is exercised on its own
   without the Markdown projection in between."
  [_revision tex]
  [:div
   [:p "设 " [:span {:data-math "inline"} tex] "，求其积分。"]
   [:div {:data-math "display"}
    "\\int_0^1 x^2\\,dx = \\left[\\frac{x^3}{3}\\right]_0^1 = \\frac13"]
   [:p [:code "$x_i$ stays code"]]])

(def ^:private authored-source
  "Authored message Markdown, so the state also covers the projection that finds
   formulas in text a model wrote."
  "设 $x_i$ 为第 i 个样本，求其积分：

$$
\\int_0^1 x^2\\,dx = \\left[\\frac{x^3}{3}\\right]_0^1 = \\frac13
$$

期望 $E[X]=\\frac32$，而 `` `$x_i$` `` 是代码、`费用 $5 到 $10` 是价格，都不是公式。")

(rf/reg-view* scene-id
 (fn [{:keys [state preview-theme]}]
   (r/with-let [revision (r/atom 0)]
     [ds/theme preview-theme
      [:div {:style {:max-width "720px" :min-width 0}}
       [:button {:type "button" :data-action "revise-formula"
                 :on-click #(swap! revision inc)} "修改公式"]
       (let [tree (projection @revision (if (even? @revision) "f(x)=x^2" "f(x)=\\alpha x^3"))]
         [ds/with-markdown
          (fn [presentation markdown _link]
            [:<>
             (markdown tree presentation)
             (case state
               :long (markdown [:div [:div {:data-math "display"}
                                      (str "S=" (apply str (repeat 24 "\\frac{a_i+b_i}{c_i}+")) "0")]] {})
               :invalid (markdown [:div [:span {:data-math "inline"} "\\frac{"]] {})
               :source (markdown (chat/markdown-tree authored-source) presentation)
               nil)])])]])))

(def learning-state
  (-> learning-fixtures/single-pending
      (assoc-in [:question :question] "计算随机变量的期望")
      (assoc-in [:question :prompt-hiccup]
                [:div
                 [:p "已知 " [:span {:data-math "inline"} "P(X=0)=\\frac14"]
                  " 且 " [:span {:data-math "inline"} "P(X=2)=\\frac34"] "。"]
                 [:p "求 " [:span {:data-math "inline"} "E[X]"] "。"]])
      (assoc-in [:question :options]
                (mapv (fn [id tex]
                        {:id id :label (str "$" tex "$")
                         :label-hiccup [:div [:p [:span {:data-math "inline"} tex]]]})
                      ["a" "b"]
                      ["E[X]=0\\cdot\\frac14+2\\cdot\\frac34=\\frac32"
                       "\\prod_{i=1}^{n}p_\\theta(y_i\\mid x_i)"]))))

(rf/reg-view* learning-scene-id
 (fn [{:keys [preview-theme]}]
   [ds/theme preview-theme
    [:div {:data-app "my-agent-web-rf2"}
     [learning-view/question-panel {}]]]))

(def scenes
  (concat
   (pb/module-scenes
   {:app-ns "my-agent-web" :module-id :markdown-math
    :component scene-id :title "Markdown math"
    :tags #{:markdown :math :chat}
    :states [[:default {}]
             [:source {:state :source}]
             [:long {:state :long}]
             [:invalid {:state :invalid}]]})
   (pb/module-scenes
    {:app-ns "my-agent-web" :module-id :markdown-math
     :component learning-scene-id :title "Markdown math"
     :tags #{:markdown :math :learning}
     :states [[:learning {} {:initial-events [[learning-event/initialize-id learning-state]]}]]})))
