(ns com.zihao.agent-model.interface.opencode-go)

;; https://opencode.ai/inference/go/v1/models, 2026-11-20. No runtime fetch.
(def catalog
  (mapv (fn [[id label context output images? efforts protocol replay? restriction]]
          {:model id :label label :context-window context :max-output-tokens output
           :supports-images images? :effort-options efforts :protocol protocol
           :reasoning-replay (true? replay?) :restriction restriction})
        [["deepseek-v4.1-flash" "DeepSeek V4.1 Flash 1017" 1000000 384000 true ["low" "high" "max"] :chat true :global]
         ["deepseek-v4-pro" "DeepSeek V4 Pro" 1000000 384000 false ["high" "max"] :chat true :global]
         ["glm-5.3" "GLM-5.3" 1000000 131072 false ["low" "high" "max"] :chat true]
         ["grok-4.7" "Grok 4.7" 500000 500000 true ["low" "medium" "high" "xhigh"] :responses]
         ["muse-spark-1.2-contributor" "Muse Spark 1.2 Contributor" 1048576 131072 true ["minimal" "low" "medium" "high" "xhigh"] :responses false :training-and-regions]
         ["muse-spark-1.3-contributor" "Muse Spark 1.3 Contributor" 1048576 131072 true ["minimal" "low" "medium" "high" "xhigh"] :responses false :training-and-regions]
         ["glm-5.3-flash" "GLM-5.3-Flash" 1000000 131072 true ["low" "high" "max"] :chat true]
         ["gpt-5.6-luna" "GPT-5.6 Luna" 1050000 128000 true ["none" "low" "medium" "high" "xhigh" "max"] :responses]
         ["gpt-6-luna" "GPT-6 Luna" 1050000 128000 true ["none" "low" "medium" "high" "xhigh" "max"] :responses]
         ["claude-haiku-5-5" "Claude Haiku 5.5" 1000000 128000 true ["low" "medium" "high" "xhigh" "max"] :messages]
         ["hy3" "Hy3" 256000 128000 false ["none" "low" "high"] :chat]
         ["hy4-preview" "Hy4 preview" 1024000 64000 false ["none" "high"] :chat]
         ["kimi-k2.7-code" "Kimi K2.7 Code" 262144 262144 true [] :chat true]
         ["kimi-k3" "Kimi K3" 1048576 1048576 true ["max"] :chat true]
         ["mimo-v2.6-flash" "MiMo-V2.6-Flash" 1048576 131072 true [] :chat true]
         ["mimo-v2.6-pro" "MiMo-V2.6-Pro" 1048576 131072 true [] :chat true]
         ["minimax-m3" "MiniMax-M3" 1000000 131072 true [] :messages]
         ["minimax-m3.1-flash" "MiniMax M3.1 Flash" 1000000 512000 true ["low" "medium" "high" "xhigh" "max"] :chat true]
         ["longcat-2.0" "LongCat-2.0" 1000000 131072 false [] :chat]
         ["step-5-preview" "Step 5 Preview" 1000000 65536 true ["low" "medium" "high"] :chat true]
         ["beam-free" "Beam Free" 1048576 131072 false ["low" "medium" "high" "xhigh" "max"] :chat true :regions]
         ["qwen3.8-max" "Qwen3.8 Max" 1000000 131072 true ["low" "medium" "xhigh"] :messages]
         ["qwen3.8-flash" "Qwen3.8 Flash" 1000000 131072 true ["low" "medium" "xhigh"] :messages]
         ["qwen3.7-plus" "Qwen3.7 Plus" 1000000 65536 true [] :messages]
         ["kimi-k3.1-pro" "Kimi K3.1 Pro" 1048576 1048576 true ["low" "high" "max"] :chat true]
         ["iceman-contributor-free" "Iceman Contributor Free" 262144 131072 false [] :chat false :training]
         ["gemini-4-argon" "Gemini 4 Argon" 1048576 65536 true ["low" "medium" "high"] :interactions]
         ["hy4" "Hy4" 1048576 65536 true ["none" "high"] :chat]
         ["longcat-2.5-free" "LongCat 2.5 Free" 1000000 262144 true [] :chat true :global]
         ["hy4-flash-free" "Hy4 flash Free" 1048576 65536 true ["none" "high"] :chat]
         ["qwen4-max" "Qwen4 Max" 1000000 262144 true ["low" "high" "xhigh"] :messages]]))
