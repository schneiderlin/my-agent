(ns com.zihao.my-agent-web.rf2.ui.learning-machine.interaction-test
  (:require
   [cljs.test :refer [async deftest is testing]]
   [com.zihao.my-agent-web.rf2.ui.learning-machine.event :as event]
   [com.zihao.my-agent-web.rf2.ui.learning-machine.interaction :as interaction]))

(defn- key-event
  [{:keys [ctrl? meta? shift? alt? composing?]}]
  (let [prevented? (atom false)
        dom-event (js-obj "key" "Enter"
                          "ctrlKey" (boolean ctrl?)
                          "metaKey" (boolean meta?)
                          "shiftKey" (boolean shift?)
                          "altKey" (boolean alt?)
                          "isComposing" (boolean composing?))]
    (aset dom-event "preventDefault" #(reset! prevented? true))
    {:event dom-event
     :prevented? prevented?}))

(defn- press!
  [opts event]
  (let [dispatches (atom [])]
    ((interaction/submit-handler #(swap! dispatches conj %) opts) event)
    @dispatches))

(defn- key-event-with-key
  [{:keys [key]}]
  (let [prevented? (atom false)
        dom-event (js-obj "key" (or key "Enter")
                          "ctrlKey" false
                          "metaKey" false
                          "shiftKey" false
                          "altKey" false
                          "isComposing" false)]
    (aset dom-event "preventDefault" #(reset! prevented? true))
    {:event dom-event
     :prevented? prevented?}))

(deftest answer-submit-shortcut-matches-composer-shortcut
  (testing "Ctrl/Cmd+Enter submits from anywhere in the question surface"
    (doseq [modifier [{:ctrl? true} {:meta? true}]]
      (let [{:keys [event prevented?]} (key-event modifier)]
        (is (= [[event/submit-id]] (press! {} event)))
        (is @prevented?))))
  (testing "without a field shortcut only the modifier gesture submits"
    (let [{:keys [event prevented?]} (key-event {})]
      (is (empty? (press! {} event)))
      (is (false? @prevented?))))
  (testing "an answer field follows the account's gesture"
    (let [{:keys [event prevented?]} (key-event {})]
      (is (= [[event/submit-id]] (press! {:submit-shortcut "enter"} event)))
      (is @prevented?))
    (let [{:keys [event prevented?]} (key-event {})]
      (is (empty? (press! {:submit-shortcut "mod+enter"} event)))
      (is (false? @prevented?)))
    (let [{:keys [event prevented?]} (key-event {:meta? true})]
      (is (= [[event/submit-id]] (press! {:submit-shortcut "mod+enter"} event)))
      (is @prevented?)))
  (testing "Shift+Enter and Alt+Enter stay in the field in both modes"
    (doseq [opts [{:submit-shortcut "enter"} {:submit-shortcut "mod+enter"}]
            modifier [{:shift? true} {:alt? true}]]
      (let [{:keys [event prevented?]} (key-event modifier)]
        (is (empty? (press! opts event)))
        (is (false? @prevented?)))))
  (testing "another key never submits"
    (let [{:keys [event prevented?]} (key-event-with-key {:key "a"})]
      (is (empty? (press! {:submit-shortcut "enter"} event)))
      (is (false? @prevented?)))))

(deftest answer-submit-shortcut-does-not-consume-unavailable-enter
  (testing "IME composition"
    (let [{:keys [event prevented?]} (key-event {:ctrl? true :composing? true})]
      (is (empty? (press! {:submit-shortcut "enter"} event)))
      (is (false? @prevented?))))
  (testing "read-only question"
    (let [{:keys [event prevented?]} (key-event {:meta? true})]
      (is (empty? (press! {:read-only? true :submit-shortcut "enter"} event)))
      (is (false? @prevented?)))))

(deftest conversation-scroll-dispatches-user-direction-and-distance
  (let [dispatches (atom [])
        node (js-obj "scrollHeight" 1200
                     "scrollTop" 700
                     "clientHeight" 500)
        dom-event (js-obj "currentTarget" node)]
    (interaction/conversation-scrolled! #(swap! dispatches conj %) dom-event)
    (set! (.-scrollTop node) 350)
    (interaction/conversation-scrolled! #(swap! dispatches conj %) dom-event)
    ;; The dock collapse grows the viewport and can clamp this node to its new
    ;; bottom. That synthetic upward movement must remain distinguishable from
    ;; the user's later downward scroll.
    (set! (.-scrollHeight node) 800)
    (set! (.-scrollTop node) 300)
    (interaction/conversation-scrolled! #(swap! dispatches conj %) dom-event)
    (set! (.-scrollTop node) 200)
    (interaction/conversation-scrolled! #(swap! dispatches conj %) dom-event)
    (set! (.-scrollTop node) 295)
    (interaction/conversation-scrolled! #(swap! dispatches conj %) dom-event)
    (is (= [[event/conversation-scrolled-id
             {:direction nil :distance-from-bottom 0}]
            [event/conversation-scrolled-id
             {:direction :up :distance-from-bottom 350}]
            [event/conversation-scrolled-id
             {:direction :up :distance-from-bottom 0}]
            [event/conversation-scrolled-id
             {:direction :up :distance-from-bottom 100}]
            [event/conversation-scrolled-id
             {:direction :down :distance-from-bottom 5}]]
           @dispatches))))

(deftest question-dock-wheel-chains-to-conversation-at-its-boundary
  (let [conversation (js-obj "scrollTop" 500)
        dock (js-obj "scrollTop" 0
                     "scrollHeight" 600
                     "clientHeight" 400
                     "style" (js-obj))
        dispatches (atom [])
        prevented? (atom false)
        dom-event (js-obj "currentTarget" dock
                          "deltaY" -3
                          "deltaMode" 1)]
    (aset dock "getAttribute" (fn [_] "false"))
    (aset dock "getBoundingClientRect" (fn [] (js-obj "height" 600)))
    (aset dom-event "preventDefault" #(reset! prevented? true))
    (interaction/relay-wheel-at-boundary!
     conversation #(swap! dispatches conj %) dom-event)
    (is @prevented?)
    (is (= 500 (.-scrollTop conversation))
        "collapse preview does not move the conversation")
    (is (= "380px" (.. dock -style -height)))
    (is (empty? @dispatches))

    (dotimes [_ 2]
      (interaction/relay-wheel-at-boundary!
       conversation #(swap! dispatches conj %) dom-event))
    (is (= [[event/collapse-question-id]] @dispatches))
    (is (= "50px" (.. dock -style -height)))

    (reset! prevented? false)
    (set! (.-scrollTop dock) 100)
    (interaction/relay-wheel-at-boundary!
     conversation #(swap! dispatches conj %) dom-event)
    (is (false? @prevented?))
    (is (= 500 (.-scrollTop conversation))
        "the dock keeps wheel input while it can still scroll itself")))

(deftest unfinished-question-collapse-preview-returns-to-full-height
  (async done
    (let [conversation (js-obj "scrollTop" 500)
          dock (js-obj "scrollTop" 0
                       "scrollHeight" 400
                       "clientHeight" 400
                       "style" (js-obj))
          dom-event (js-obj "currentTarget" dock
                            "deltaY" -1
                            "deltaMode" 1)]
      (aset dock "getAttribute" (fn [_] "false"))
      (aset dock "getBoundingClientRect" (fn [] (js-obj "height" 400)))
      (aset dom-event "preventDefault" (fn []))
      (interaction/relay-wheel-at-boundary! conversation (fn [_]) dom-event)
      (is (not= "" (.. dock -style -height)))
      (js/setTimeout
       (fn []
         (is (= "" (.. dock -style -height)))
         (done))
       340))))
