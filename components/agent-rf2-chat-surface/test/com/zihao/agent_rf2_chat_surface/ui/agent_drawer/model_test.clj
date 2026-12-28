(ns com.zihao.agent-rf2-chat-surface.ui.agent-drawer.model-test
  (:require
   [clojure.test :refer [deftest is]]
   [com.zihao.agent-rf2-chat-surface.ui.agent-drawer.model :as model]))

(deftest drawer-is-closed-until-opened-and-can-be-toggled
  (let [initial {:threads [{:id "thread-1"}]}
        opened (model/open initial)
        closed (model/toggle opened)]
    (is (false? (model/open? initial)))
    (is (true? (model/open? opened)))
    (is (false? (model/open? closed)))
    (is (= (:threads initial) (:threads closed)))))
