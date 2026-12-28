(ns com.zihao.agent-session.runtime-pool-test
  (:require [com.zihao.agent-session.runtime-pool :as pool]
            [com.zihao.agent-session.runtime-pool.state :as state]
            [missionary.core :as m]
            [clojure.test :refer [deftest is]])
  (:import [dev.hegel Database Hegel Reporter Settings TestCase]
           [java.util.function Consumer]))

(defn- lookup [open!]
  (let [p (pool/create {:open! (fn [id _] (open! id)) :now (constantly 0)})]
    #(pool/call! p % :any identity)))

(deftest concurrent-lookups-share-initialization-without-blocking-other-ids
  (let [entered (promise) release (promise)
        attempts (atom [])
        a (Object.) b (Object.)
        session-for! (lookup
                       (fn [id]
                         (swap! attempts conj id)
                         (if (= :a id)
                           (do (deliver entered true) @release a)
                           b)))
        callers (mapv (fn [_] (future (session-for! :a))) (range 16))]
    (try
      (is (= true (deref entered 1000 :timeout)))
      ;; A is still initializing. B must be able to load independently.
      (is (identical? b (deref (future (session-for! :b)) 1000 :timeout)))
      (is (every? #(not (realized? %)) callers))
      (deliver release true)
      (is (every? #(identical? a (deref % 1000 :timeout)) callers))
      (is (identical? a (session-for! :a)))
      (is (= {:a 1 :b 1} (frequencies @attempts)))
      (finally
        (deliver release true)
        (doseq [caller callers] (future-cancel caller))))))

(deftest missing-and-failed-loads-stay-cached
  (let [attempts (atom [])
        failure (ex-info "Database unavailable" {})
        session-for! (lookup
                       (fn [id]
                         (swap! attempts conj id)
                         (when (= :failed id) (throw failure))))]
    (dotimes [_ 2]
      (is (nil? (session-for! :missing)))
      (is (identical? failure (try (session-for! :failed)
                                  (catch Exception error error)))))
    (is (= [:missing :failed] @attempts))))

(defn- lifecycle [^TestCase tc]
  (let [now (atom 0) busy? (atom false) events (atom [])
        p (pool/create {:ttl 10 :now #(deref now) :idle? (fn [_ _ _] (not @busy?))
                        :open! (fn [_ _] (swap! events conj :open) {:signal (m/watch now)})
                        :close! (fn [_] (swap! events conj :close) nil)})
        readers (atom [])
        draw #(nth % (.generateInteger tc 0 (dec (count %))))]
    (try
      (loop [steps (.generateInteger tc 1 60) trace [] expected [] last-use nil]
        (when (pos? steps)
          (let [op (draw (cond-> [:task :observe :busy :tick :sweep :sweep]
                           (seq @readers) (conj :cancel)))
                trace (conj trace op)
                retire? (and (= op :sweep) last-use (empty? @readers) (not @busy?)
                             (>= (- @now last-use) 10))
                access? (#{:observe :task :cancel} op)
                expected (cond-> expected
                           (and access? (nil? last-use)) (conj :open)
                           retire? (conj :close))]
            (case op
              :task (m/? (pool/task p :a :any (fn [_] (m/sp :ok))))
              :observe (swap! readers conj ((m/reduce (fn [_ _]) nil (pool/flow p :a :any :signal)) identity identity))
              :cancel (do ((peek @readers)) (swap! readers pop))
              :busy (swap! busy? not)
              :tick (swap! now + (draw [1 9 10 11]))
              :sweep (pool/sweep! p))
            (when-not (= expected @events)
              (throw (ex-info "Incorrect writer lifetime" {:trace trace :expected expected :actual @events})))
            (recur (dec steps) trace expected (cond retire? nil access? @now :else last-use)))))
      (finally
        (doseq [cancel @readers] (cancel))
        (pool/shutdown! p)))))

(defn- check! [cases property]
  (let [report (Hegel/run (reify Consumer (accept [_ tc] (property tc)))
                          (-> (Settings.) (.database (Database/disabled)) (.seed 42) (.testCases cases))
                          (Reporter/silent))]
    (is (.passed report) (str report (some-> report .failures first .exception ex-data)))))

(deftest generated-lifetimes-match-observable-opens-and-closes
  (check! 300 lifecycle))

(defn- interleavings [^TestCase tc]
  ;; The driver owns unfinished IO and outstanding clients. It observes only
  ;; effects, never the slot map. Each completion can be delayed across requests.
  (let [draw #(nth % (.generateInteger tc 0 (dec (count %))))
        machine (volatile! state/initial)
        history (volatile! [])
        send! (fn [event]
                (let [[next effect] (state/step @machine event)]
                  (vreset! machine next)
                  (vswap! history conj [event effect])
                  effect))
        expect! (fn [ok?] (when-not ok? (throw (ex-info "Invalid lifecycle" {:trace @history}))))
        steps (.generateInteger tc 10 75)
        stop-at (.generateInteger tc 1 steps)]
    (loop [i 1 live nil pending nil clients [] probe nil retired []]
      (when (<= i steps)
        (let [[operation owner] pending
              action (cond
                       (= i stop-at) :stop
                       (> i stop-at) (draw (cond-> [:request :write :drain] pending (conj :finish :finish)))
                       :else (draw (cond-> [:request :request :write :probe]
                                     pending (conj :finish :finish :finish)
                                     live (conj :activity)
                                     (seq clients) (conj :release :release)
                                     probe (conj :expire :expire)
                                     (seq retired) (conj :late))))
              stopped? (> i stop-at)
              next-state
              (case action
                :stop (do (send! [:shutdown]) [live pending clients nil retired])
                (:request :write :drain)
                (let [op (if (= action :request) :acquire action)
                      [effect value generation] (send! [op :s i :any])]
                  (cond
                    (and stopped? (not= op :drain)) (expect! (= :closed effect))
                    pending (expect! (= [:wait owner] [effect value]))
                    (= op :drain) (expect! (= (if live :close :done) effect))
                    (= op :write) (expect! (= :write effect))
                    live (expect! (= [:use live live] [effect value generation]))
                    :else (expect! (= :open effect)))
                  [live (if (#{:open :close :write} effect) [effect i] pending)
                   (cond-> clients (= effect :use) (conj i))
                   (when-not (#{:write :use} effect) probe) retired])
                :finish
                (case operation
                  :open (do (send! [:opened :s owner {:resource owner} i]) [owner nil [] nil retired])
                  :write (do (send! [:written :s owner (draw [:failed :update :create]) i])
                             [live nil clients nil retired])
                  :close (do (send! [:closed :s owner nil]) [nil nil [] nil (conj retired live)]))
                :activity (do (send! [:activity :s i live i]) [live pending clients nil retired])
                :release (let [client (draw clients)]
                           (send! [:release :s client live i])
                           (send! [:release :s client live i])
                           [live pending (filterv #(not= client %) clients) nil retired])
                :late (let [old (draw retired)]
                        (expect! (= [:missing] (send! [:acquire :s i old])))
                        [live pending clients probe retired])
                :probe (let [[effect revision] (send! [:probe :s nil i])
                             allowed? (and live (empty? clients) (nil? pending))]
                         (expect! (= (if allowed? :check :done) effect))
                         [live pending clients (when allowed? [revision true]) retired])
                :expire (let [[revision valid?] probe
                              effect (send! [:expire :s i revision])]
                          (expect! (= (if valid? [:close live] [:done]) effect))
                          [live (if valid? [:close i] pending) clients nil retired]))
              [writer work users check old] next-state]
          (recur (inc i) writer work users
                 (or check (when (and probe (not (#{:expire :finish :stop} action))) [(first probe) false])) old))))))

(deftest generated-partial-operations-preserve-single-writer-and-fence-stale-effects
  (check! 1000 interleavings))

(deftest cancellation-and-last-transfer-can-finish-in-either-order
  (check! 100
    (fn [^TestCase tc]
      ;; Interleave two ordered streams: the consumer's cancellation and the
      ;; producer's last notification, transfer, and terminal callback.
      (let [producer (if (zero? (.generateInteger tc 0 1))
                       [:ready :take :end :transferred]
                       [:ready :take :transferred :end])]
        (loop [reader {} a [:cancel :cancelled] b producer trace []]
          (if (or (seq a) (seq b))
            (let [cancel? (and (seq a) (or (empty? b) (zero? (.generateInteger tc 0 1))))
                  event (first (if cancel? a b))
                  [next effect] (state/reader-step reader event)]
              (recur next (if cancel? (rest a) a) (if cancel? b (rest b)) (conj trace [event effect])))
            (let [effects (mapv second trace)
                  events (mapv first trace)]
              (when-not (and (= 1 (count (filter #{:take :drain} effects)))
                             (= 1 (count (filter #{:end} effects)))
                             (= (.indexOf effects :end)
                                (max (.indexOf events :transferred) (.indexOf events :end))))
                (throw (ex-info "Premature or missing flow termination" {:trace trace}))))))))))

(deftest closing-writer-must-exit-before-reopening
  (let [now (atom 0) closing (promise) exit (m/dfv) opens (atom 0)
        p (pool/create {:ttl 1 :now #(deref now) :idle? (constantly true)
                        :open! (fn [_ _] (swap! opens inc))
                        :close! (fn [_] (deliver closing true) exit)})
        use! #(pool/call! p :s :any identity)]
    (is (= 1 (use!)))
    (reset! now 1)
    (let [sweep (future (pool/sweep! p))]
      (try
        (is (= true (deref closing 1000 :timeout)))
        (let [entered (promise) reopen (future (deliver entered true) (use!))]
          (is (= true (deref entered 1000 :timeout)))
          (is (= :blocked (deref reopen 50 :blocked)))
          (exit true)
          (is (= 2 (deref reopen 1000 :timeout)))
          (is (nil? (deref sweep 1000 :timeout))))
        (finally (exit true) (pool/shutdown! p))))))

(deftest cancelled-and-failed-tasks-release-exactly-once
  (let [now (atom 0) closed (atom [])
        p (pool/create {:ttl 1 :now #(deref now) :idle? (constantly true)
                        :open! (fn [id _] id) :close! (fn [id] (swap! closed conj id) nil)})
        cancel ((pool/task p :a :any (fn [_] (m/dfv))) identity identity)]
    (is (thrown? Exception (m/? (pool/task p :a :any (fn [_] (throw (Exception.)))))))
    (swap! now inc)
    (pool/sweep! p)
    (is (empty? @closed))
    (cancel)
    (cancel)
    (pool/sweep! p)
    (is (empty? @closed))
    (swap! now inc)
    (pool/sweep! p)
    (is (= [:a] @closed))))

(deftest use-during-idle-check-invalidates-the-sweep
  (let [now (atom 0) checking (promise) resume (promise) closed (atom [])
        p (pool/create {:ttl 1 :now #(deref now) :open! (fn [id _] id)
                        :close! (fn [id] (swap! closed conj id) nil)
                        :idle? (fn [_ _ _] (deliver checking true) @resume)})]
    (pool/call! p :a :any identity)
    (swap! now inc)
    (let [sweep (future (pool/sweep! p))]
      (try
        (is (= true (deref checking 1000 :timeout)))
        (is (= :a (deref (future (pool/call! p :a :any identity)) 1000 :timeout)))
        (deliver resume true)
        (is (nil? (deref sweep 1000 :timeout)))
        (is (empty? @closed))
        (finally (deliver resume true) (pool/shutdown! p))))))

(deftest shutdown-joins-retirement-and-rejects-writes
  (let [now (atom 0) closing (promise) exit (m/dfv)
        p (pool/create {:ttl 1 :now #(deref now) :open! (fn [id _] id) :idle? (constantly true)
                        :close! (fn [_] (deliver closing true) exit)})]
    (pool/call! p :a :any identity)
    (swap! now inc)
    (let [sweep (future (pool/sweep! p))]
      (try
        (is (= true (deref closing 1000 :timeout)))
        (let [stop (future (pool/shutdown! p))]
          (is (= :blocked (deref stop 100 :blocked)))
          (exit true)
          (is (nil? (deref stop 1000 :timeout)))
          (is (nil? (deref sweep 1000 :timeout)))
          (doseq [write [pool/create-id! pool/delete-id!]]
            (is (= :runtime_pool_closed
                   (try (write p :a (fn [] :unexpected))
                        (catch Exception e (:code (ex-data e))))))))
        (finally (exit true))))))

(deftest asynchronous-flow-cancellation-pins-until-termination
  (let [now (atom 0) end (promise) closed (atom [])
        p (pool/create {:ttl 1 :now #(deref now) :idle? (constantly true)
                        :open! (fn [_ _] {:flow (fn [_ terminate] (deliver end terminate) (fn []))})
                        :close! (fn [_] (swap! closed conj :closed) nil)})
        cancel ((pool/flow p :a :any :flow) (fn []) (fn []))]
    (cancel)
    (swap! now inc)
    (pool/sweep! p)
    (is (empty? @closed))
    (@end)
    (swap! now inc)
    (pool/sweep! p)
    (is (= [:closed] @closed))))

(deftest uncertain-close-blocks-replacement-but-not-unrelated-shutdown
  (let [now (atom 0) closed (atom [])
        p (pool/create {:ttl 1 :now #(deref now) :open! (fn [id _] id)
                        :idle? (fn [id _ _] (= :a id))
                        :close! (fn [id]
                                  (swap! closed conj id)
                                  (when (= :a id) (m/sp (throw (ex-info "failed close" {})))))})]
    (doseq [id [:a :b]] (pool/call! p id :any identity))
    (swap! now inc)
    (is (thrown-with-msg? Exception #"failed close" (pool/sweep! p)))
    (is (thrown-with-msg? Exception #"failed close" (pool/call! p :a :any identity)))
    (is (thrown-with-msg? Exception #"failed close" (pool/shutdown! p)))
    (is (= [:a :b] @closed))))
