(ns com.zihao.design-system.interface.telegram-desktop
  "Telegram Desktop's scoped visual system. Load its theme stylesheet with the host assets.")

(defn apply-theme!
  "Apply the default Telegram Desktop theme to a host element."
  [root]
  (.setAttribute root "data-web-ui-system" "telegram-desktop"))
