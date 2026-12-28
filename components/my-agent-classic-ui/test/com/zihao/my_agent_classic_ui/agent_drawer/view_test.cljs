(ns com.zihao.my-agent-classic-ui.agent-drawer.view-test
  (:require
   [cljs.test :refer [deftest is use-fixtures]]
   [com.zihao.agent-rf2-chat-surface.interface.drawer :as event]
   [com.zihao.my-agent-classic-ui.agent-drawer.view :as view]
   [com.zihao.re-frame-runtime.interface.view-test-support :as vt]
   [re-frame.adapter.reagent :as reagent]
   [re-frame.core :as rf]
   [re-frame.test-support :as ts]))

(use-fixtures :each (ts/make-reset-runtime-fixture {:adapter reagent/adapter}))

(deftest launcher-opens-the-scoped-drawer
  (vt/with-view-test {}
    (let [ui (vt/render [view/render {:open? false :root-path [:host-agent]
                                      :dispatch (:dispatch (rf/capture-frame))}])
          launcher (vt/by-role ui :button)]
      (is (false? (:aria-expanded (vt/props launcher))))
      (is (false? (:hidden (vt/props launcher))))
      (vt/click! launcher)
      (is (= [[event/open-id {:root-path [:host-agent]}]] (vt/dispatched-events))))))

(deftest open-drawer-removes-the-launcher-from-keyboard-navigation
  (vt/with-view-test {}
    (let [ui (vt/render [view/render {:open? true :root-path [:host-agent]}])
          launcher (vt/props (vt/by-role ui :button))]
      (is (true? (:aria-expanded launcher)))
      (is (true? (:hidden launcher))))))
