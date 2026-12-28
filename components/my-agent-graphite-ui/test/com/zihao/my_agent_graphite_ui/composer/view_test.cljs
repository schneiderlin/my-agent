(ns com.zihao.my-agent-graphite-ui.composer.view-test
  (:require [cljs.test :refer [deftest is use-fixtures]]
            [com.zihao.agent-rf2-chat-surface.interface.composer :as composer]
            [com.zihao.my-agent-graphite-ui.shared-attrs :as style]
            [com.zihao.my-agent-graphite-ui.composer.view :as view]
            [com.zihao.re-frame-runtime.interface.view-test-support :as vt]
            [re-frame.adapter.reagent :as reagent]
            [re-frame.test-support :as ts]))

(use-fixtures :each (ts/make-reset-runtime-fixture {:adapter reagent/adapter}))

(def context (composer/context [:chat :nested]))

(defn- render-input []
  (vt/render (view/panel {:root-path [:chat :nested] :t str})))

(deftest running-thread-stops-in-its-own-scope
  (with-redefs [style/recipe-attrs (constantly {})]
    (vt/with-view-test {:subs {[composer/state context] {:active-thread-id "t" :running? true}}}
      (vt/click! (vt/by-role (render-input) :button {:name :composer/stop}))
      (is (= [[composer/cancel context]] (vt/dispatched-events))))))

(deftest blur-and-send-read-the-live-editor-value
  (with-redefs [style/recipe-attrs (constantly {})]
    (vt/with-view-test {:subs {[composer/state context]
                               {:active-thread-id "t" :value-key ["t" 0] :can-send? true}}}
      (let [ui (render-input)
            editor (vt/by-component ui view/token-input)
            send (vt/by-role ui :button {:name :composer/send})
            draft ["最新" {:type "skill" :value "quality"}]
            checkpoint [composer/checkpoint context "t" draft]]
        (is (vt/disabled? send))
        (vt/invoke! editor :on-change ["最"] nil)
        (is (not (vt/disabled? send)))

        (reset! (:handle (vt/props editor))
                {:api #js {:getText (fn [_] "最新$quality") :getValue #(clj->js draft)}})
        (vt/invoke! editor :on-blur)
        (is (= [checkpoint] (vt/dispatched-events)))

        (vt/click! send)
        (is (= [checkpoint [composer/submit context {:text "最新$quality" :draft draft}]]
               (vt/dispatched-events)))))))

(deftest paste-uploads-only-images
  (with-redefs [style/recipe-attrs (constantly {})]
    (vt/with-view-test {:subs {[composer/state context] {:active-thread-id "t" :can-upload? true}}}
      (let [editor (vt/by-component (render-input) view/token-input)
            image #js {:type "image/png"}
            files #js [image #js {:type "text/plain"}]]
        (vt/invoke! editor :on-paste #js {:clipboardData #js {:files files}})
        (is (= [[composer/upload context {:files [image]}]] (vt/dispatched-events)))))))
