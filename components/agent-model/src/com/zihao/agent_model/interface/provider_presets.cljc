(ns com.zihao.agent-model.interface.provider-presets)

(def presets
  [{:id "kimi" :name "Kimi" :base-url "https://api.kimi.com/coding/v1"
    :protocol "openai-chat-completions"
    :initial-model {:name "Kimi K3.1 Pro" :remote-model "k3.1-pro"
                    :context-window 1000000 :max-output-tokens 20000
                    :supports-images true :reasoning-replay true
                    :effort-options ["low" "high" "max"] :default-effort "max"}}
   {:id "opencode-go" :name "OpenCode Go" :base-url "https://opencode.ai/inference/go/openai/v1"
    :protocol "openai-chat-completions"
    :initial-model {:name "OpenCode Go DeepSeek V4.1 Flash" :remote-model "deepseek-v4.1-flash"
                    :context-window 1000000 :max-output-tokens 384000
                    :supports-images true :reasoning-replay true
                    :effort-options ["low" "high" "max"] :default-effort "max"}}
   {:id "minimax" :name "MiniMax" :base-url "https://api.minimaxi.com/v1"
    :protocol "openai-chat-completions"
    :initial-model {:name "MiniMax M4" :remote-model "MiniMax-M4"
                    :context-window 1000000 :max-output-tokens 131072
                    :supports-images true :reasoning-replay true
                    :effort-options ["low" "medium" "high" "xhigh" "max"] :default-effort "low"}}])

(defn by-id [id]
  (some #(when (= id (:id %)) %) presets))

(defn matching-provider
  "Match the complete preset identity, not just a custom provider's display name."
  [preset providers]
  (let [identity-keys [:name :base-url :protocol]
        expected (select-keys preset identity-keys)]
    (some #(when (= expected (-> (select-keys % identity-keys)
                                 (update :protocol (fn [p] (some-> p name)))))
             %)
          providers)))
