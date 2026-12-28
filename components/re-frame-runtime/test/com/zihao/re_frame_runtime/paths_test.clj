(ns com.zihao.re-frame-runtime.paths-test
  (:require
   [clojure.test :refer [deftest is]]
   [com.zihao.re-frame-runtime.paths :as paths]))

(deftest module-root-builds-default-and-instanced-paths
  (is (= [:ui :chooser]
         (paths/module-root :chooser)))
  (is (= [:pages :home :chooser]
         (paths/module-root [:pages :home] :chooser)))
  (is (= [:pages :home :chooser :instances "left"]
         (paths/module-root [:pages :home] :chooser "left"))))

(deftest child-path-skips-nil-segments
  (is (= [:ui :chooser :query]
         (paths/child-path [:ui] :chooser nil :query))))

(deftest module-state-helpers-read-and-update-by-path
  (let [path [:ui :chooser]
        db (paths/assoc-module {} path {:open? false})]
    (is (= {:open? false} (paths/read-module db path)))
    (is (= {:ui {:chooser {:open? true}}}
           (paths/update-module db path assoc :open? true)))))

(deftest path-helper-rejects-non-vector-roots
  (is (thrown-with-msg?
       clojure.lang.ExceptionInfo
       #"Expected an app-db path vector"
       (paths/child-path :ui :chooser))))

