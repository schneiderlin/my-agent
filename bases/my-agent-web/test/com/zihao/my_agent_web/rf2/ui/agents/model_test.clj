(ns com.zihao.my-agent-web.rf2.ui.agents.model-test
  (:require [clojure.test :refer [deftest is]]
            [com.zihao.my-agent-web.rf2.ui.agents.model :as model]))

(deftest copying-only-preserves-configurable-tools
  (let [tools [{:id "read"}]
        draft (model/copy-draft {:id "learn-teach" :builtin true :name "Tutor"
                                 :prompt " Teach by example. " :tool-ids ["read" "ask_user_question"]}
                                tools)]
    (is (= {:mode :copy :source-id "learn-teach" :name "Tutor"
            :prompt " Teach by example. " :tool-ids ["read"]}
           draft))
    (is (= {:body {:name "Tutor copy" :prompt " Teach by example. " :tool-ids ["read"]}}
           (model/validate tools (assoc draft :name " Tutor copy "))))
    (is (= {:error :agents/tools-unavailable}
           (model/validate tools (update draft :tool-ids conj "ask_user_question"))))))

(deftest invalid-agent-response-is-specific-to-session-selection
  (is (model/rejected-agent? {:http-status 422 :response-body {:error {:code "invalid_agent"}}}))
  (is (not (model/rejected-agent? {:http-status 422 :response-body {:error {:code "invalid_model"}}}))))
