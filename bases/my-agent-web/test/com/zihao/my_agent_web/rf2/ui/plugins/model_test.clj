(ns com.zihao.my-agent-web.rf2.ui.plugins.model-test
  (:require [clojure.test :refer [deftest is testing]]
            [com.zihao.agent-rf2-chat-surface.interface :as chat]
            [com.zihao.my-agent-web.rf2.i18n :as i18n]
            [com.zihao.my-agent-web.rf2.ui.plugins.model :as model]))

(deftest plugin-target-follows-the-host-before-the-thread
  (let [local {:id "local" :online? false}
        remote {:id "remote" :online? true}
        db {:resources {chat/runner-catalogue-key {:data {:runners {"local" local "remote" remote}}}
                        chat/session-index-key {:data {:sessions {"t" {:runner-id "remote"}}}}}}
        browser (assoc db :active-thread-id "t")
        gui (assoc browser :rf2/native-host {:runner-id "local"})]
    (testing "never redirect an offline or missing local target to another machine"
      (is (= local (model/default-runner gui)))
      (is (nil? (model/default-runner (assoc-in gui [:rf2/native-host :runner-id] "missing")))))
    (is (= remote (model/default-runner browser)))
    (is (nil? (model/default-runner db)))
    (is (= remote (model/default-runner
                   (update-in db [:resources chat/runner-catalogue-key :data :runners] dissoc "local"))))))

(deftest search-preserves-plugin-identity-across-locales
  (let [known {:id "document-compare" :name "Document comparison" :version "1.0.0"}
        unknown {:id "future" :name "Other" :description "Future tool"}
        search #(model/search-plugins (i18n/translator :zh) [known unknown] %)
        localized (first (search ""))]
    (is (not= (:name known) (:name localized)))
    (is (= [localized] (search (:name localized))))
    (is (= [localized] (search "  COMPARISON ")))
    (is (= [localized] (search "document-compare")))
    (is (= [unknown] (search "future tool")))
    (is (empty? (search "absent")))
    (is (= (select-keys known [:id :version]) (select-keys localized [:id :version])))))
