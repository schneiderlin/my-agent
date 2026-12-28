(ns com.zihao.my-agent-minimal-ui.conversation.window-test
  (:require [clojure.test :refer [deftest is]]
            [com.zihao.my-agent-minimal-ui.conversation.window :as window]))

(deftest closing-a-still-mounted-group-releases-its-page-budget
  (is (= {"next" {:start 0 :limit 85} "default" {:start 0 :limit 96}}
         (window/group-pages [["closing" 36] ["next" 85] ["default" 120]]
                             {"closing" nil "next" 0}))))
