(ns com.zihao.re-frame-runtime.interface.flow
  "Live resources keyed by [scope resource-id params]. One observation per
   frame and key, multiplexed over a shared WebSocket per URL."
  (:require [com.zihao.re-frame-runtime.flow.runtime :as runtime]))

(def ingest
  "Register a defmethod per resource-id: [key old payload] -> data. A :snapshot
   replaces old data; :delta follows only after this connection's snapshot."
  runtime/ingest)

(def resource
  "Read [db key] -> entry with :status, :data and :error, or nil if released."
  runtime/resource)

(def acquire-id
  "Dispatch [acquire-id {:key k :owner owner :url url}]. Optional :window is
   initial slot input, :on-value an event id, :on-error an event vector.
   :mode :events bypasses ingest and only dispatches [on-value payload].
   :mode :batched folds consecutive values in order with one db write per
   batch. An :on-value observer always retains per-value delivery instead.
   Owners sharing a key must agree on endpoint, mode and callbacks."
  runtime/acquire-id)

(def release-owner-id
  "Dispatch [release-owner-id owner] to drop all its shares. Last release
   cancels the observation and discards cached data."
  runtime/release-owner-id)

(def set-window-id
  "Dispatch [set-window-id key window] without changing resource identity."
  runtime/set-window-id)
