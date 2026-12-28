(ns com.zihao.markdown-rendering.render-test
  (:require [clojure.test :refer [deftest is]]
            [com.zihao.markdown-rendering.interface :as markdown]))

(deftest link-rendering-is-host-overridable
  (let [tree [:p [:a {:href "file:///docs/guide.md"} [:strong "Guide"]]
                 [:a {:href "https://example.com/guide"} "Web"]]
        [_ _ local web] (markdown/render tree)
        [_ _ custom-local custom-web]
        (markdown/render tree
                         {:render-link (fn [{:keys [attrs children]}]
                                         (into [:button {:data-target (:href attrs)}] children))})]
    (is (= [:span {} [:strong {} "Guide"]] local))
    (is (= [:a {:href "https://example.com/guide"} "Web"] web))
    (is (= [:button {:data-target "file:///docs/guide.md"} [:strong {} "Guide"]] custom-local))
    (is (= :button (first custom-web)))))
