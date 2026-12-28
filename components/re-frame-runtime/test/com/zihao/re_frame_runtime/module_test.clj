(ns com.zihao.re-frame-runtime.module-test
  (:require
   [clojure.test :refer [deftest is]]
   [com.zihao.re-frame-runtime.module :as module]))

(deftest module-file-plan-generates-canonical-feature-shape
  (is (= {:app-ns "demo.app"
          :module-id "task-board"
          :root-ns "demo.app.ui.task-board"
          :files [{:kind :event
                   :filename "event.cljs"
                   :ns "demo.app.ui.task-board.event"
                   :role "registered local state transitions"}
                  {:kind :sub
                   :filename "sub.cljs"
                   :ns "demo.app.ui.task-board.sub"
                   :role "registered local reads and render data"}
                  {:kind :view
                   :filename "view.cljs"
                   :ns "demo.app.ui.task-board.view"
                   :role "registered views and pure render helpers"}
                  {:kind :stories
                   :filename "stories.cljs"
                   :ns "demo.app.ui.task-board.stories"
                   :role "story variants and workspaces"}
                  {:kind :paths
                   :filename "paths.cljs"
                   :ns "demo.app.ui.task-board.paths"
                   :role "module app-db path helpers"}
                  {:kind :fixtures
                   :filename "fixtures.cljs"
                   :ns "demo.app.ui.task-board.fixtures"
                   :role "sample state and args"}
                  {:kind :model
                   :filename "model.cljc"
                   :ns "demo.app.ui.task-board.model"
                   :role "pure data shaping"}]}
         (module/module-file-plan {:app-ns "demo.app"
                                   :module-id :task_board}))))

(deftest module-file-plan-can-be-narrowed
  (is (= ["view.cljs" "stories.cljs"]
         (mapv :filename
               (:files (module/module-file-plan
                        {:app-ns "demo.app"
                         :module-id :button
                         :file-kinds [:view :stories]}))))))

(deftest module-file-plan-rejects-unknown-kind
  (is (thrown-with-msg?
       clojure.lang.ExceptionInfo
       #"Unknown re-frame2 module file kind"
       (module/module-file-plan {:app-ns "demo.app"
                                 :module-id :button
                                 :file-kinds [:view :backend]}))))
