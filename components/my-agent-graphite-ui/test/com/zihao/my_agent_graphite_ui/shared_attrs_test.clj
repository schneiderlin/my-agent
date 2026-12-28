(ns com.zihao.my-agent-graphite-ui.shared-attrs-test
  (:require
   [clojure.test :refer [deftest is]]
   [com.zihao.my-agent-graphite-ui.shared-attrs :as ui-attrs]))

(deftest internal-ui-attrs-merge-classes-and-attributes
  (is (= {:class "message assistant host-paper"
          :data-state "ready"
          :aria-label "Assistant message"}
         (ui-attrs/merge-ui-attrs
          {:class ["message" nil "assistant"]
           :data-state "loading"}
          {:class "host-paper"
           :data-state "ready"
           :aria-label "Assistant message"}))))
