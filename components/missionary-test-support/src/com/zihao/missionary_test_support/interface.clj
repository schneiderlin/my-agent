(ns com.zihao.missionary-test-support.interface
  "Shared test doubles that more than one brick's tests assert against.

   A brick's own `test` path is private to that brick, so anything two bricks
   need lives here as ordinary `src` code. Nothing in this brick is loaded by a
   production entry point."
  (:require [com.zihao.missionary-test-support.manual-clock :as manual-clock]))

(defn clock
  "Creates the shared manual test clock.

  Returns: clock map with `:now` (zero-argument read of the current virtual time in
  milliseconds), `:schedule!` (of `[delay-ms thunk]`, queuing the thunk at the current
  virtual time plus the delay), `:advance!` (of `[ms]`, moving virtual time forward and
  then running every task that came due in scheduling order), and `:pending` (the atom
  holding queued `[due-ms thunk]` pairs). Started at time 0 with nothing pending."
  []
  (manual-clock/clock))
