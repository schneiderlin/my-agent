(ns com.zihao.missionary-test-support.manual-clock
  "A test clock. Scheduled work runs only when the test advances time, and
   everything that comes due at the same instant runs in release order, which is
   the FIFO guarantee a delayed link promises. Shared so every test asserts
   against one definition of that semantics.")

(defn clock []
  (let [pending (atom []) now (atom 0)]
    {:now #(deref now)
     :schedule! (fn [delay-ms thunk] (swap! pending conj [(+ @now delay-ms) thunk]))
     :advance!
     (fn [ms]
       (swap! now + ms)
       (let [due (sort-by first (filter (fn [[at _]] (<= at @now)) @pending))]
         (swap! pending #(into [] (remove (fn [[at _]] (<= at @now))) %))
         (doseq [[_ thunk] due] (thunk))))
     :pending pending}))
