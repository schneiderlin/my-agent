(ns com.zihao.my-agent-classic-ui.chat-surface.view-test
  (:require
   [cljs.test :refer [deftest is use-fixtures]]
   [com.zihao.my-agent-classic-ui.chat-surface.view :as view]
   [com.zihao.my-agent-classic-ui.conversation.view :as conversation-view]
   [com.zihao.my-agent-classic-ui.thread-title.view :as thread-title-view]
   [com.zihao.re-frame-runtime.interface.view-test-support :as vt]
   [re-frame.adapter.reagent :as reagent]
   [re-frame.test-support :as ts]))

(use-fixtures :each (ts/make-reset-runtime-fixture {:adapter reagent/adapter}))

(deftest surface-scopes-its-panels-and-keeps-the-host-composer
  (vt/with-view-test {}
    (let [scope [:scope :conversation]
          composer (fn [_] nil)
          ui (vt/render [view/render {:root-path scope
                                      :conversation {:item-renderer ::renderer}
                                      :composer-element [composer {:id ::host}]}])
          title (vt/props (vt/by-component ui thread-title-view/panel))
          conversation (vt/props (vt/by-component ui conversation-view/panel))]
      (is (= scope (:root-path title)))
      (is (= scope (:root-path conversation)))
      (is (= ::renderer (:item-renderer conversation)))
      (is (= ::host (:id (vt/props (vt/by-component ui composer))))))))
