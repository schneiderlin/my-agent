(ns com.zihao.my-agent-graphite-ui.thread-title.view-test
  (:require [cljs.test :refer [deftest is use-fixtures]]
            [com.zihao.my-agent-graphite-ui.thread-title.view :as view]
            [com.zihao.agent-rf2-chat-surface.interface.thread-title :as event]
            [com.zihao.re-frame-component.interface :as component]
            [com.zihao.re-frame-runtime.interface.view-test-support :as vt]
            [re-frame.adapter.reagent :as reagent]
            [re-frame.core :as rf]
            [re-frame.test-support :as ts]))

(use-fixtures :each (ts/make-reset-runtime-fixture {:adapter reagent/adapter}))

(deftest title-input-updates-the-scoped-draft-and-submits-on-enter
  (vt/with-view-test {}
    (let [ui (vt/render [@#'view/thread-title-edit-controls
                         {:active-thread-id "t" :root-path [:chat]
                          :dispatch (:dispatch (rf/capture-frame))}])
          input (vt/by-component ui component/ime-safe-input)]
      (vt/invoke! input :on-value "你好")
      (vt/invoke! input :on-key-down #js {:key "Enter" :preventDefault (fn [])})
      (is (= [[event/set-draft {:root-path [:chat]} "你好"]
              [event/submit-edit {:root-path [:chat]} "t" "Enter"]]
             (vt/dispatched-events))))))
