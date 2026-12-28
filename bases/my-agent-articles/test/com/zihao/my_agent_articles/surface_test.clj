(ns com.zihao.my-agent-articles.surface-test
  (:require [clojure.test :refer [deftest is]]
            [com.zihao.agent-rf2-chat-surface.interface :as chat]
            [com.zihao.my-agent-classic-ui.interface.article :as article]
            [com.zihao.my-agent-articles.surface :as surface]))

(defn- expanded-context-row? [node]
  (and (vector? node)
       (map? (second node))
       (= "true" (:data-expanded-context (second node)))))

(deftest diff-demo-expands-from-pre-generated-source
  (let [state (chat/conversation-expand-diff-gap-requested
               {} surface/diff-request-key "gap-tail" :tail)
        rendered (article/conversation-diff
                  surface/ui-diff surface/diff-fixture
                  (get (chat/conversation-diff-context state)
                       surface/diff-request-key)
                  surface/diff-request-key nil)]
    (is (some expanded-context-row? (tree-seq coll? seq rendered)))))
