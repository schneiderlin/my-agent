(ns com.zihao.my-agent-graphite-ui.conversation.view-test
  (:require
   [cljs.test :refer [deftest is testing]]
   [com.zihao.agent-rf2-chat-surface.session.model :as session]
   [com.zihao.re-frame-runtime.interface.flow :as runtime]
   [com.zihao.agent-rf2-chat-surface.ui.conversation.model :as model]
   [com.zihao.my-agent-graphite-ui.conversation.view :as view]))

(deftest transcript-follows-growth-without-overriding-the-reader
  (let [row #js {}
        node #js {:scrollHeight 1000 :clientHeight 400 :children #js [row]
                  :style #js {:overflowAnchor ""} :querySelector (constantly nil)}
        top (atom 0)
        pending (atom nil)
        idle (atom nil)
        scroll (atom nil)
        mutate (atom nil)
        resize (atom nil)
        observed (atom #{})
        globals js/globalThis
        overrides {"MutationObserver" (fn [callback]
                                        (reset! mutate callback)
                                        #js {:observe (fn [& _]) :disconnect (fn [])})
                   "ResizeObserver" (fn [callback]
                                      (reset! resize callback)
                                      #js {:observe #(swap! observed conj %)
                                           :unobserve #(swap! observed disj %)
                                           :disconnect #(reset! observed #{})})
                   "requestAnimationFrame" (fn [callback] (reset! pending callback) 1)
                   "cancelAnimationFrame" (fn [_] (reset! pending nil))
                   "setTimeout" (fn [callback _] (reset! idle callback) 2)
                   "clearTimeout" (fn [_] (reset! idle nil))}
        originals (into {} (map (fn [k] [k (aget globals k)])) (keys overrides))
        state (atom {:following? true :wrapper #js {:firstElementChild node}})
        klass @#'view/scroll-follow-class
        ^js component (new klass #js {:argv [nil {:active-thread-id "t1"} state]})
        frame! (fn [] (when-let [callback @pending] (reset! pending nil) (callback)))
        grow! (fn [height] (set! (.-scrollHeight node) height))
        layout! (fn [] (when (contains? @observed row) (@resize #js [])) (frame!))
        scroll! (fn [position] (set! (.-scrollTop node) position) (@scroll nil))]
    (js/Object.defineProperty node "scrollTop"
                              #js {:get #(deref top)
                                   :set #(reset! top (min % (- (.-scrollHeight node) (.-clientHeight node))))})
    (set! (.-addEventListener node) (fn [_ listener] (reset! scroll listener)))
    (set! (.-removeEventListener node) (fn [& _]))
    (try
      (doseq [[k v] overrides] (aset globals k v))
      (.componentDidMount component)
      (testing "a burst is followed even when the earlier programmatic scroll event arrives late"
        (grow! 1120)
        (@mutate #js [#js {:target node :type "childList"}])
        (grow! 1300)
        (@mutate #js [#js {:target row :type "characterData"}])
        (@scroll nil)
        (frame!)
        (is (= 900 @top)))
      (testing "late height changes without DOM mutations are followed"
        (scroll! 900)
        (grow! 1450)
        (layout!)
        (is (= 1050 @top)))
      (testing "scrolling up before a queued follow keeps the reader in place until they return"
        (scroll! 1050)
        (grow! 1550)
        (@mutate #js [#js {:target row :type "characterData"}])
        (scroll! 750)
        (frame!)
        (grow! 1700)
        (layout!)
        (is (= 750 @top))
        (scroll! 1300)
        (grow! 1820)
        (layout!)
        (is (= 1420 @top)))
      (testing "a windowed tail follows a new row even when native anchoring would move the viewport"
        (.componentWillUnmount component)
        (reset! state {:wrapper #js {:firstElementChild node}})
        (set! (.-props component) #js {:argv [nil {:active-thread-id "t1" :window {:tail? true}} state]})
        (.componentDidMount component)
        (frame!)
        (grow! 2000)
        ;; Replacing rows above the viewport can shift Chrome's anchor before
        ;; the next follow frame, even though the reader never scrolled up.
        (when-not (= "none" (.. node -style -overflowAnchor))
          (scroll! 1370))
        (layout!)
        (is (= 1600 @top))
        (scroll! 1100)
        (@idle)
        (grow! 2150)
        (layout!)
        (is (= 1100 @top))
        (is (= "" (.. node -style -overflowAnchor)))
        (scroll! 1750)
        (@idle)
        (grow! 2320)
        (layout!)
        (is (= 1920 @top))
        (is (= "none" (.. node -style -overflowAnchor)))
        ;; Clearing a multiline draft grows the viewport and clamps the offset.
        (set! (.-clientHeight node) 480)
        (scroll! 1920)
        (grow! 2420)
        (layout!)
        (is (= 1940 @top)))
      (finally
        (.componentWillUnmount component)
        (doseq [[k v] originals] (aset globals k v))))))

(deftest a-window-response-does-not-override-newer-scroll-input
  (let [key (session/chat-key "t1")
        events (atom [])
        top-of-row (atom 200)
        node #js {:scrollTop 150 :scrollHeight 700 :clientHeight 250 :style #js {}}
        row #js {:getAttribute #(case % "data-row-id" "visible" "data-window-start" "0" "data-window-end" "1" nil)
                 :getBoundingClientRect #(let [top (- @top-of-row (.-scrollTop node))]
                                           #js {:top top :bottom (+ top 100) :height 100})}
        top-model {:active-thread-id "t1" :session-key key :dispatch #(swap! events conj %)
                   :window {:top ["visible"] :start 0 :total 1 :tail? true
                            :request (session/chat-window nil)}}
        state (atom {:node node :thread-id "t1" :following? false})
        klass @#'view/scroll-follow-class
        old-argv [nil top-model state]
        ^js component (new klass #js {:argv old-argv})]
    (set! (.-querySelectorAll node) (fn [_] #js [row]))
    (set! (.-querySelector node) (fn [_] #js {:children #js [row] :querySelectorAll (fn [_] #js [])}))
    (set! (.-getBoundingClientRect node) (fn [] #js {:top 0 :bottom 250}))
    (@#'view/request-window! top-model node state)
    (let [anchored {:start 0 :limit 48}]
      (is (= [[runtime/set-window-id key anchored]] @events))
      ;; The reader moves again before the new window changes the measured layout.
      (set! (.-scrollTop node) 180)
      (reset! top-of-row 465)
      (set! (.-props component) #js {:argv [nil (assoc top-model :window {:request anchored}) state]})
      (.componentDidUpdate component #js {:argv old-argv})
      (is (= 180 (.-scrollTop node)))
      (is (nil? (:pending-window @state))))))

(defn- nodes
  [node]
  (tree-seq #(or (vector? %) (seq? %)) seq node))

(deftest only-completed-assistant-content-uses-the-markdown-projection
  (let [source "**raw** <script>"
        item {:type :assistant :content source}
        projected (assoc item :content-hiccup [:div [:strong "projected"]])]
    (doseq [[input mode visible absent]
            [[projected "markdown" "projected" source]
             [(assoc projected :streaming? true) "plain" source "projected"]
             [item "plain-fallback" source "projected"]]]
      (testing mode
        (let [node (view/assistant-content-node input nil)
              content (nodes node)]
          (is (= mode (:data-markdown (second node))))
          (is (some #{visible} content))
          (is (not-any? #{absent} content))
          (is (not-any? #(contains? % :dangerouslySetInnerHTML) (filter map? content))))))))

(deftest render-uses-host-item-renderer-when-provided
  (is (= [:article "item-1"]
         (view/render-item {:item {:type :assistant :id "item-1"}
                            :item-renderer (fn [{:keys [item]}] [:article (:id item)])}))))

(deftest code-mode-item-renders-source-and-final-output
  (let [source "const value = ALL_TOOLS.length;\ntext(value);"
        output "Script completed\n7"
        [_ {:keys [panel-children]}]
        (view/render-item {:item {:type :codex-code-mode :codex-item-id "ctc-1"
                                  :status :completed :source source :output output}
                           :collapsed-tool-sections #{"ctc-1::details"}})
        rendered-values (set (filter string? (nodes panel-children)))]
    (is (contains? rendered-values source))
    (is (contains? rendered-values output))))

(deftest command-item-exposes-its-id-without-a-step-id
  (let [[_ {:keys [attrs]}] (view/render-item {:item {:type :codex-command
                                                      :codex-item-id "command-1"
                                                      :status :completed :command "pwd"}})]
    (is (= "command-1" (:data-item-id attrs)))))

(deftest localized-error-replaces-the-server-message-but-keeps-raw-detail
  (let [item {:type :assistant :error true :content "Model round failed"
              :error-detail "InvalidArgument { message: rejected }"}
        localized (nodes (view/render-item {:item item
                                            :t {:thread-error/model_failed "localized failure"}
                                            :known-message? #{:thread-error/model_failed}}))]
    (is (some #{"localized failure"} localized))
    (is (some #{(:error-detail item)} localized))
    (is (not-any? #{(:content item)} localized))
    (is (some #{(:content item)} (nodes (view/render-item {:item item}))))))

(deftest retryable-failure-needs-a-step-id-for-inline-retry
  (let [failure {:type :assistant :content "Model round failed" :error true :retryable true}
        retry? (fn [item]
                 (let [node (view/render-item {:item item :active-thread-id "t1"})]
                   (some #(= model/retry-action (:data-action %)) (filter map? (nodes node)))))]
    (is (retry? (assoc failure :step-id "s1")))
    (is (not (retry? failure)))))
