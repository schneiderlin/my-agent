(ns com.zihao.agent-rf2-chat-surface.session.runtime-test
  "The session resource runtime: owner-counted resource state, the snapshot
   barrier, and the inbound script a flow produces.

   Layer 1 calls the registered handler as the pure function it is. Layer 2/3
   drive real dispatches through a frame and redirect `sync-fx-id`, so the
   Missionary transport is replaced by the exact inbound event sequence the
   test wants — no socket, no clock, no polling."
  (:require [cljs.test :refer [deftest is testing use-fixtures]]
            [com.zihao.agent-rf2-chat-surface.interface]
            [com.zihao.agent-rf2-chat-surface.session.model :as session]
            [com.zihao.re-frame-runtime.flow.runtime :as runtime]
            [re-frame.adapter.reagent :as reagent-adapter]
            [re-frame.core :as rf]
            [re-frame.test-support :as ts]))

(use-fixtures :each (ts/make-reset-runtime-fixture {:adapter reagent-adapter/adapter}))

(def ^:private session-key (session/session-key "s"))
(def ^:private url "ws://test/api/flow")
(def ^:private on-error-id ::on-error)

;; The owner's error event (production supplies `check-auth-id`); a test double
;; so the failure path's follow-up dispatch is a real, registered id.
(rf/reg-event on-error-id {:doc "Test double: the owner's error event."} (fn [_ _] nil))

(defn- effects
  "Call the registered handler as a pure fn: coeffects in, effect map out."
  [id db event]
  ((:handler-fn (rf/handler-meta :event id)) {:db db} event))

(defn- acquire-effects [db owner]
  (effects runtime/acquire-id db
           [runtime/acquire-id {:key session-key :owner owner :url url
                                :on-error [on-error-id]}]))

(defn- lease-of [db] (get-in db [:resources session-key :lease]))

(defn- observing
  "Put db in the state the runtime is in right after it starts observing."
  []
  (let [db (:db (acquire-effects {} :chat))
        lease (lease-of db)]
    {:lease lease
     :db (:db (effects runtime/connecting-id db
                       [runtime/connecting-id session-key lease :gen-1]))}))

;; ---------------------------------------------------------------------------
;; Layer 1 — the handler is the unit

(deftest first-owner-starts-observation
  (let [result (acquire-effects {} :chat)
        db (:db result)]
    (is (= #{:chat} (get-in db [:resources session-key :owners])))
    (is (= [on-error-id] (get-in db [:resources session-key :on-error])))
    (is (= [[runtime/sync-fx-id {:key session-key :lease (lease-of db) :url url}]]
           (:fx result)))
    (is (uuid? (lease-of db)))))

(deftest later-owner-joins-the-same-lease-without-restarting
  (let [first-db (:db (acquire-effects {} :chat))
        result (acquire-effects first-db :shell)]
    (is (= #{:chat :shell} (get-in (:db result) [:resources session-key :owners])))
    (is (= (lease-of first-db) (lease-of (:db result))))
    (is (nil? (:fx result)))))

(deftest leaving-keeps-the-resource-until-the-last-owner-goes
  (let [joined (:db (acquire-effects (:db (acquire-effects {} :chat)) :shell))
        one-left (effects runtime/release-owner-id joined [runtime/release-owner-id :chat])
        released (effects runtime/release-owner-id (:db one-left) [runtime/release-owner-id :shell])]
    (is (= #{:shell} (get-in (:db one-left) [:resources session-key :owners])))
    (is (empty? (:fx one-left)))
    (is (nil? (get-in (:db released) [:resources session-key])))
    (is (= [[runtime/sync-fx-id {:key session-key}]] (:fx released))
        "a release with no lease is the fx's cancel signal")))

(deftest a-delta-before-the-snapshot-is-dropped
  (let [{:keys [db lease]} (observing)
        delta (effects runtime/received-id db
                       [runtime/received-id session-key lease :gen-1
                        {:kind :delta :turns {1 {:rounds {0 {:text "ignored"}}}}}])]
    (is (nil? delta))
    (is (= :loading (get-in db [:resources session-key :status])))
    (is (nil? (session/data db session-key)))))

(deftest a-snapshot-opens-the-delta-stream
  (let [{:keys [db lease]} (observing)
        loaded (:db (effects runtime/received-id db
                             [runtime/received-id session-key lease :gen-1
                              {:kind :snapshot :turns {1 {:rounds {0 {:text "hello"}}}}}]))
        appended (:db (effects runtime/received-id loaded
                               [runtime/received-id session-key lease :gen-1
                                {:kind :delta :turns {1 {:rounds {0 {:text " world"}}}}}]))]
    (is (= :success (get-in loaded [:resources session-key :status])))
    (is (= "hello" (get-in (session/data loaded session-key) [:turns 1 :rounds 0 :text])))
    (is (= "hello world" (get-in (session/data appended session-key) [:turns 1 :rounds 0 :text])))))

(deftest a-stale-generation-is-ignored
  (let [{:keys [db lease]} (observing)
        loaded (:db (effects runtime/received-id db
                             [runtime/received-id session-key lease :gen-1
                              {:kind :snapshot :turns {1 {}}}]))
        stale (effects runtime/received-id loaded
                       [runtime/received-id session-key lease :gen-0
                        {:kind :snapshot :turns {2 {}}}])]
    (is (nil? stale))
    (is (= {1 {}} (:turns (session/data loaded session-key))))))

(deftest a-failure-re-arms-the-snapshot-barrier
  (let [{:keys [db lease]} (observing)
        loaded (:db (effects runtime/received-id db
                             [runtime/received-id session-key lease :gen-1
                              {:kind :snapshot :turns {1 {}}}]))
        failed (effects runtime/failed-id loaded
                        [runtime/failed-id session-key lease :gen-1 "boom"])
        after-failure (effects runtime/received-id (:db failed)
                               [runtime/received-id session-key lease :gen-1
                                {:kind :delta :turns {2 {}}}])]
    (is (= :error (get-in (:db failed) [:resources session-key :status])))
    (is (= true (get-in (:db failed) [:resources session-key :awaiting-snapshot?])))
    (is (= "boom" (get-in (:db failed) [:resources session-key :error :message])))
    (is (= [[:dispatch [on-error-id]]] (:fx failed)))
    (is (nil? after-failure)
        "a reconnect must deliver a fresh snapshot before deltas apply")))

;; ---------------------------------------------------------------------------
;; Layer 2/3 — through a frame, with the transport replaced by a script

(deftest ownership-commits-to-app-db
  (rf/with-new-frame [frame (rf/make-frame {})]
    (let [started (atom [])
          stop (atom [])]
      (rf/dispatch-sync
       [runtime/acquire-id {:key session-key :owner :chat :url url}]
       {:fx-overrides {runtime/sync-fx-id (fn [_ctx args] (swap! started conj args))}})
      (testing "the handler's description reached the effect, and its db write committed"
        (is (= #{:chat} (get-in (rf/app-db-value frame) [:resources session-key :owners])))
        (is (= [url] (mapv :url @started)))
        (is (= (get-in (rf/app-db-value frame) [:resources session-key :lease])
               (:lease (first @started)))))
      (rf/dispatch-sync
       [runtime/release-owner-id :chat]
       {:fx-overrides {runtime/sync-fx-id (fn [_ctx args] (swap! stop conj args))}})
      (testing "the last owner leaving drops the cache entry and cancels observation"
        (is (nil? (get-in (rf/app-db-value frame) [:resources session-key])))
        (is (= [{:key session-key}] @stop))))))

(deftest inbound-flow-script-folds-into-the-session
  (rf/with-new-frame [frame (rf/make-frame {})]
    (let [script (fn [ctx {:keys [key lease]}]
                   ;; What the Missionary task does, in production order. The
                   ;; generation is the test's (the real fx mints one), and
                   ;; dispatches queue into the drain the caller started.
                   (let [send #(rf/dispatch % {:frame (:frame ctx)})]
                     (send [runtime/connecting-id key lease :gen-1])
                     (send [runtime/received-id key lease :gen-1
                            {:kind :delta :turns {1 {:rounds {0 {:text "ignored"}}}}}])
                     (send [runtime/received-id key lease :gen-1
                            {:kind :snapshot :turns {1 {:rounds {0 {:text "hello"}}}}}])
                     (send [runtime/received-id key lease :gen-1
                            {:kind :delta :turns {1 {:rounds {0 {:text " world"}}}}}])
                     (send [runtime/failed-id key lease :gen-1 "boom"])))]
      (rf/dispatch-sync
       [runtime/acquire-id {:key session-key :owner :chat :url url}]
       {:fx-overrides {runtime/sync-fx-id script}})
      (let [db (rf/app-db-value frame)]
        (testing "the pre-snapshot delta is dropped, later deltas append, and the failure lands"
          (is (= "hello world" (get-in (session/data db session-key) [:turns 1 :rounds 0 :text])))
          (is (= :error (get-in db [:resources session-key :status])))
          (is (= "boom" (get-in db [:resources session-key :error :message]))))))))

;; ---------------------------------------------------------------------------
;; Live event flows bypass the state-resource snapshot barrier

(def ^:private live-event-id ::live-event)

(rf/reg-event live-event-id
  {:doc "Test double: receives one value from a live event flow."}
  (fn [_ _] nil))

(deftest an-event-flow-dispatches-its-first-value-without-storing-it-as-state
  (let [key session/turn-events-key
        acquired (:db (effects runtime/acquire-id {}
                               [runtime/acquire-id {:key key :owner :shell :url url
                                                    :mode :events :on-value live-event-id}]))
        lease (get-in acquired [:resources key :lease])
        connected (:db (effects runtime/connecting-id acquired
                                [runtime/connecting-id key lease :gen-1]))
        value {:session-id "s" :turn-id 1 :status :completed}
        received (effects runtime/received-id connected
                          [runtime/received-id key lease :gen-1 value])]
    (is (false? (get-in connected [:resources key :awaiting-snapshot?])))
    (is (= [[:dispatch [live-event-id value]]] (:fx received)))
    (is (= :success (get-in (:db received) [:resources key :status])))
    (is (nil? (get-in (:db received) [:resources key :data])))))
