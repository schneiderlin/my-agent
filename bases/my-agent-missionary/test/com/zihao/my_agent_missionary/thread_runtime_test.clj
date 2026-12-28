(ns com.zihao.my-agent-missionary.thread-runtime-test
  (:require [clojure.test :refer [deftest is testing]]
            [com.zihao.my-agent-missionary.thread-runtime :as thread-runtime]))

(deftest runtime-defaults-and-accessors
  (testing "configs without :runtime default to :builtin"
    (is (= {:kind :builtin} (thread-runtime/runtime-of nil)))
    (is (= {:kind :builtin} (thread-runtime/runtime-of {:model-id "m"})))
    (is (= :builtin (thread-runtime/runtime-kind {:model-id "m"})))
    (is (false? (thread-runtime/external? {:model-id "m"})))
    (is (false? (thread-runtime/owns-model? {:model-id "m"})))
    (is (true? (thread-runtime/supports? {:model-id "m"} :supports-auto-title?)))
    (is (true? (thread-runtime/supports? {:model-id "m"} :supports-triggers?)))
    (is (nil? (thread-runtime/dsh-preset-id {:model-id "m"}))))
  (testing "frozen DSH runtime reports capabilities and preset"
    (let [config {:runtime (thread-runtime/freeze :dsh "standard")}]
      (is (= {:kind :dsh :preset-id "standard"} (thread-runtime/runtime-of config)))
      (is (= :dsh (thread-runtime/runtime-kind config)))
      (is (true? (thread-runtime/external? config)))
      (is (true? (thread-runtime/external? (:runtime config))))
      (is (true? (thread-runtime/owns-model? config)))
      (is (false? (thread-runtime/supports? config :supports-auto-title?)))
      (is (false? (thread-runtime/supports? config :supports-triggers?)))
      (is (false? (thread-runtime/supports? config :supports-bot?)))
      (is (false? (thread-runtime/supports? config :supports-sandbox?)))
      (is (= "standard" (thread-runtime/dsh-preset-id config)))))
  (testing "headless DSH runtime omits preset-id"
    (let [config {:runtime (thread-runtime/freeze :dsh nil)}]
      (is (= {:kind :dsh} (thread-runtime/runtime-of config)))
      (is (= :dsh (thread-runtime/runtime-kind config)))
      (is (nil? (thread-runtime/dsh-preset-id config)))))
  (testing "frozen Antigravity runtime reports capabilities, model, and thought level"
    (let [config {:runtime (thread-runtime/freeze :agy nil "gemini-4-neon" "high")}]
      (is (= {:kind :agy :model "gemini-4-neon" :thought-level "high"} (thread-runtime/runtime-of config)))
      (is (= :agy (thread-runtime/runtime-kind config)))
      (is (true? (thread-runtime/external? config)))
      (is (true? (thread-runtime/owns-model? config)))
      (is (true? (thread-runtime/supports? config :supports-images?)))
      (is (true? (thread-runtime/supports? config :mcp-tools?)))
      (is (true? (thread-runtime/supports? config :presets?)))
      (is (false? (thread-runtime/supports? config :supports-bot?)))
      (is (false? (thread-runtime/supports? config :supports-sandbox?)))
      (is (= "gemini-4-neon" (thread-runtime/agy-model config)))
      (is (= "high" (thread-runtime/agy-thought-level config)))
      (is (nil? (thread-runtime/dsh-preset-id config))))))

(deftest enabled-runtimes-and-property-parsing
  (is (= #{:builtin} (thread-runtime/enabled-kinds nil)))
  (is (= ["builtin"] (thread-runtime/enabled-ids nil)))
  (is (= #{:builtin :dsh} (thread-runtime/enabled-kinds #{:dsh})))
  (is (= ["builtin" "dsh"] (thread-runtime/enabled-ids ["dsh" "unknown"])))
  (is (= #{:dsh} (thread-runtime/parse-enabled-property "dsh, ignored")))
  (is (= #{:dsh :agy} (thread-runtime/parse-enabled-property "dsh, agy")))
  (is (= ["builtin" "dsh" "agy"] (thread-runtime/enabled-ids #{:agy :dsh})))
  (is (nil? (thread-runtime/parse-enabled-property ""))))

(deftest combination-validation-enforces-runtime-capabilities
  (testing "builtin allows any agent, bot, or environment, but rejects presets"
    (is (nil? (thread-runtime/validate-selection
               {:enabled-runtimes nil :runtime nil :agent-id "learn-teach"})))
    (is (nil? (thread-runtime/validate-selection
               {:enabled-runtimes #{:dsh} :runtime "builtin" :agent-id "custom-1"
                :bot-id "bot-1" :environment "server"})))
    (is (= :invalid_session
           (:code (thread-runtime/validate-selection
                   {:enabled-runtimes #{:dsh} :runtime "builtin" :agent-id "normal"
                    :preset-id "standard"})))))
  (testing "DSH must be enabled and only allows Normal on Native without Bot"
    (is (= :unsupported_execution
           (:code (thread-runtime/validate-selection
                   {:enabled-runtimes nil :runtime "dsh" :agent-id "normal"}))))
    (is (nil? (thread-runtime/validate-selection
               {:enabled-runtimes #{:dsh} :runtime "dsh" :agent-id "normal"
                :preset-id "standard"})))
    (is (= :unsupported_execution
           (:code (thread-runtime/validate-selection
                   {:enabled-runtimes #{:dsh} :runtime "dsh" :agent-id "learn-teach"}))))
    (is (= :unsupported_execution
           (:code (thread-runtime/validate-selection
                   {:enabled-runtimes #{:dsh} :runtime "dsh" :agent-id "custom-1"}))))
    (is (= :unsupported_execution
           (:code (thread-runtime/validate-selection
                   {:enabled-runtimes #{:dsh} :runtime "dsh" :agent-id "normal" :bot-id "b"}))))
    (is (= :unsupported_execution
           (:code (thread-runtime/validate-selection
                   {:enabled-runtimes #{:dsh} :runtime "dsh" :agent-id "normal" :environment "server"}))))
    (is (= :unsupported_execution
           (:code (thread-runtime/validate-selection
                   {:enabled-runtimes #{:dsh} :runtime "unknown" :agent-id "normal"})))))
  (testing "Antigravity must be enabled, allows Normal on Native, and rejects DSH preset-id"
    (is (= :unsupported_execution
           (:code (thread-runtime/validate-selection
                   {:enabled-runtimes #{:dsh} :runtime "agy" :agent-id "normal"}))))
    (is (nil? (thread-runtime/validate-selection
               {:enabled-runtimes #{:agy} :runtime "agy" :agent-id "normal"})))
    (is (= :unsupported_execution
           (:code (thread-runtime/validate-selection
                   {:enabled-runtimes #{:agy} :runtime "agy" :agent-id "learn-teach"}))))
    (is (= :unsupported_execution
           (:code (thread-runtime/validate-selection
                   {:enabled-runtimes #{:agy} :runtime "agy" :agent-id "normal" :bot-id "b"}))))
    (is (= :unsupported_execution
           (:code (thread-runtime/validate-selection
                   {:enabled-runtimes #{:agy} :runtime "agy" :agent-id "normal" :environment "server"}))))
    (is (= :invalid_session
           (:code (thread-runtime/validate-selection
                   {:enabled-runtimes #{:agy} :runtime "agy" :agent-id "normal" :preset-id "standard"}))))))
