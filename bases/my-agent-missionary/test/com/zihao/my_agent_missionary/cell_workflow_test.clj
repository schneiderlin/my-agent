(ns com.zihao.my-agent-missionary.cell-workflow-test
  (:require [clojure.test :refer [deftest is]]
            [com.zihao.cell.interface :refer [hint]]
            [com.zihao.cell-missionary.interface :as cell]
            [com.zihao.my-agent-missionary.cell-workflow :as host]
            [missionary.core :as m]))

(def leaf
  {:id :measure :doc "Measure one reading."
   :execution :missionary/task
   :requires [:measure] :schema {:input :int :output :int}
   :impl (fn [{:keys [measure]} x] (measure x))})

(def parent
  {:id :report :doc "Report the measured value."
   :execution :missionary/task
   :requires [] :schema {:input :any :output :any}
   :impl (fn [{:keys [call]} x]
           (m/sp (hint "Wait for the reading" (m/? (call :reading leaf x)))))})

(deftest boundaries-check-the-actual-child-on-each-start
  (let [starts (atom 0)
        env {:measure (fn [x] (swap! starts inc) (m/sp (inc x)))}
        task (cell/task parent env 3)]
    (is (zero? @starts))
    (is (= [4 4] [(m/? task) (m/? task)]))
    (doseq [[input resources phase] [["3" env :input] [3 {} :resources]
                                     [3 {:measure (fn [_] (m/sp "4"))} :output]]]
      (is (= {:cell :measure :path [:report :reading] :phase phase}
             (try (m/? (cell/task parent resources input))
                  (catch clojure.lang.ExceptionInfo e (ex-data e))))))
    (is (= 2 @starts))))

(deftest declarations-are-resolved-only-when-called
  (let [declared (dissoc leaf :impl :requires)
        report (assoc parent :impl (fn [{:keys [call]} x] (call :reading declared x)))
        missing (cell/task report {} 3)]
    (is (= {:cell :measure :path [:report :reading] :phase :implementation}
           (try (m/? missing)
                (catch clojure.lang.ExceptionInfo e (ex-data e)))))
    (is (= 6 (m/? (cell/task report {} 3 {:overrides {:measure (fn [_ x] (m/sp (* x 2)))}}))))
    (is (= 9 (m/? (cell/task report {} 3 {:overrides {:report (fn [_ x] (m/sp (* x x)))}}))))))

(deftest overrides-are-local-and-keep-the-cell-contract
  (let [options {:overrides {:measure (fn [env x]
                                        (is (= #{:call} (set (keys env))))
                                        (m/sp (dec x)))}}
        other (cell/task parent {:measure (fn [x] (m/sp (inc x)))} 3)]
    (is (= 2 (m/? (host/step parent {:unrelated true} 3 options))))
    (is (= 4 (m/? other)))
    (doseq [[x phase] [["3" :input] [3 :output]]]
      (is (= {:cell :measure :path [:report :reading] :phase phase}
             (try (m/? (cell/task parent {} x {:overrides {:measure (fn [_ _] (m/sp "bad"))}}))
                  (catch clojure.lang.ExceptionInfo e (ex-data e))))))))

(deftest cancellation-releases-a-parked-child-without-validating-a-result
  (let [gate (m/dfv) released (atom false) terminal (promise)
        env {:measure (fn [_] (m/sp (try (m/? gate) (finally (reset! released true)))))}
        cancel ((host/step parent env 1) #(deliver terminal %) #(deliver terminal %))]
    (is (not (realized? terminal)))
    (cancel)
    (is (instance? missionary.Cancelled (deref terminal 1000 :timeout)))
    (is @released)
    (gate "late")))

(defn- journal []
  (let [entries (atom {})]
    {:load! (fn [k] (m/sp (get @entries k)))
     :save! (fn [k v] (m/sp (swap! entries assoc k v)))}))

(deftest replay-only-reuses-validated-results-of-the-same-call
  (let [options {:journal (journal)}
        answers (atom ["bad" 4])
        task (cell/task parent {:measure (fn [_] (m/sp (first (first (swap-vals! answers rest)))))} 3 options)]
    (is (thrown-with-msg? clojure.lang.ExceptionInfo #"Invalid output" (m/? task)))
    (is (= 4 (m/? task)))
    (is (= 4 (m/? (cell/task parent {} 3 options))))
    (is (thrown-with-msg? clojure.lang.ExceptionInfo #"Invalid replay" (m/? (cell/task parent {} 7 options))))
    (is (thrown-with-msg? clojure.lang.ExceptionInfo #"Invalid output"
                          (m/? (cell/task (assoc-in parent [:schema :output] :string) {} 3 options))))))

(deftest interrupted-siblings-have-private-checkpoints
  (let [options {:journal (journal)}
        worker (assoc leaf :requires [:checkpoint :measure]
                      :impl (fn [{:keys [checkpoint measure]} x]
                              (m/sp
                                (if-some [saved (m/? ((:load! checkpoint) :job))]
                                  saved
                                  (let [v (m/? (measure x))]
                                    (m/? ((:save! checkpoint) :job v))
                                    v)))))
        report (assoc parent :impl (fn [{:keys [call]} x]
                                     (m/sp [(m/? (call :a worker x)) (m/? (call :b worker x))])))
        counter (atom 0)
        env {:measure (fn [_] (m/sp (swap! counter inc)))}
        save! (get-in options [:journal :save!])
        interrupted (assoc-in options [:journal :save!]
                              (fn [k v] (m/sp (m/? (save! k v))
                                              (when (= v 2) (throw (ex-info "stop" {}))))))]
    (is (thrown-with-msg? clojure.lang.ExceptionInfo #"stop" (m/? (cell/task report env 3 interrupted))))
    (is (= [1 2] (m/? (cell/task report env 3 options))))
    (is (= 2 @counter))))

(deftest sibling-waits-survive-explicit-cancellation-and-resolve-independently
  (let [entries (atom {})
        waits {:read! (fn [] (m/sp @entries))
               :update! (fn [f] (m/sp (swap! entries f)))
               :await-answer! (fn [_] (m/dfv))}
        report (assoc parent :impl (fn [{:keys [call]} x]
                                     (m/join vector (call :a leaf x) (call :b leaf x))))
        options {:journal (assoc (journal) :waits waits)
                 :scoped-resources {:measure (fn [{:keys [await!]}] (fn [x] (await! :reading x)))}}
        task (cell/task report {} 3 options)
        a [[:report :a] :reading]
        b [[:report :b] :reading]
        terminal (promise)
        cancel (task #(deliver terminal %) #(deliver terminal %))]
    (is (= {a 3 b 3} (m/? (cell/pending-waits waits))))
    (is (not (realized? terminal)))
    (cancel)
    (is (instance? missionary.Cancelled (deref terminal 1000 :timeout)))
    (m/? (cell/resolve! waits b 8))
    (m/? (cell/resolve! waits b 8))
    (is (= {a 3} (m/? (cell/pending-waits waits))))
    (is (thrown-with-msg? clojure.lang.ExceptionInfo #"Conflicting" (m/? (cell/resolve! waits b 7))))
    (is (thrown-with-msg? clojure.lang.ExceptionInfo #"Unknown" (m/? (cell/resolve! waits :unknown 9))))
    (m/? (cell/resolve! waits a 5))
    (is (thrown-with-msg? clojure.lang.ExceptionInfo #"Wait request changed"
                          (m/? (cell/task report {} 3
                                          (assoc-in options [:scoped-resources :measure]
                                                    (fn [{:keys [await!]}] (fn [_] (await! :reading 4))))))))
    (is (= [5 8] (m/? task)))
    (is (empty? (m/? (cell/pending-waits waits))))))
