(ns com.zihao.agent-rf2-chat-surface.preferences-test
  (:require
   [clojure.test :refer [deftest is testing]]
   [com.zihao.agent-rf2-chat-surface.preferences :as preferences]))

(defn- enter
  [& {:as facts}]
  (merge {:key "Enter"} facts))

(deftest the-default-send-gesture-is-enter
  (testing "a surface that has not read the preference keeps the product default"
    (is (= "enter" (preferences/submit-shortcut {})))
    (is (= "enter" (preferences/submit-shortcut {:account-preferences {}})))
    (is (= "enter" (preferences/submit-shortcut
                    {:account-preferences {:enter-to-send? true}}))))
  (testing "only an explicit false selects the modifier gesture"
    (is (= "mod+enter" (preferences/submit-shortcut
                        {:account-preferences {:enter-to-send? false}})))))

(deftest enter-sends-in-enter-mode
  (let [shortcut (preferences/submit-shortcut {:account-preferences {:enter-to-send? true}})]
    (testing "Enter and Ctrl/Cmd+Enter both submit"
      (is (true? (preferences/submit-key? shortcut (enter))))
      (is (true? (preferences/submit-key? shortcut (enter :mod? true)))))
    (testing "Shift+Enter and Alt+Enter always start a new line"
      (is (false? (preferences/submit-key? shortcut (enter :shift? true))))
      (is (false? (preferences/submit-key? shortcut (enter :alt? true))))
      (is (false? (preferences/submit-key? shortcut (enter :shift? true :mod? true))))
      (is (false? (preferences/submit-key? shortcut (enter :shift? true :alt? true)))))
    (testing "an IME composition and an empty field never submit"
      (is (false? (preferences/submit-key? shortcut (enter :composing? true))))
      (is (false? (preferences/submit-key? shortcut (enter :blank? true)))))
    (testing "only Enter is a submit keystroke"
      (is (false? (preferences/submit-key? shortcut {:key "a"}))))))

(deftest modifier-enter-sends-in-modifier-mode
  (let [shortcut (preferences/submit-shortcut {:account-preferences {:enter-to-send? false}})]
    (testing "a bare Enter starts a new line instead of submitting"
      (is (false? (preferences/submit-key? shortcut (enter)))))
    (testing "Ctrl/Cmd+Enter submits"
      (is (true? (preferences/submit-key? shortcut (enter :mod? true)))))
    (testing "the never-submit keystrokes hold in this mode too"
      (is (false? (preferences/submit-key? shortcut (enter :mod? true :shift? true))))
      (is (false? (preferences/submit-key? shortcut (enter :mod? true :alt? true))))
      (is (false? (preferences/submit-key? shortcut (enter :mod? true :composing? true))))
      (is (false? (preferences/submit-key? shortcut (enter :mod? true :blank? true)))))))

(deftest a-surface-without-the-shortcut-reads-the-default-gesture
  (is (true? (preferences/submit-key? nil (enter))))
  (is (false? (preferences/submit-key? nil (enter :shift? true)))))
