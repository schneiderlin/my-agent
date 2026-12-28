(ns com.zihao.agent-rf2-chat-surface.host.model-test
  (:require
   [clojure.test :refer [deftest is testing]]
   [com.zihao.agent-rf2-chat-surface.host.model :as host]))

(deftest default-host-config
  (testing "missing host config normalizes to the Missionary session host"
    (let [db (host/ensure-host-config {})]
      (is (= :missionary (host/host-kind db)))
      (doseq [capability [:submit :cancel :rename-thread :attachments]]
        (is (true? (host/capability? db capability))))
      (is (false? (host/capability? db :truncate)))
      (is (false? (host/capability? db :unknown-capability))))))

(deftest configured-host-is-normalized
  (testing "explicit host config keeps its runtime identity and normalizes capabilities"
    (let [db (host/ensure-host-config
              {:rf2/host {:kind :custom-agent
                          :capabilities [:submit]}})]
      (is (= :custom-agent (host/host-kind db)))
      (is (true? (host/capability? db :submit)))
      (is (false? (host/capability? db :cancel))))))

(deftest image-upload-encoding-is-normalized-from-runtime-json
  (let [db (host/ensure-host-config
            {:rf2/host {:image-upload {:url "/api/upload-image"
                                       :encoding "base64-json"}}})]
    (is (= {:url "/api/upload-image"
            :encoding :base64-json}
           (host/image-upload db)))))
