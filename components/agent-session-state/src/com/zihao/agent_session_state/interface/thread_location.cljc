(ns com.zihao.agent-session-state.interface.thread-location
  "A serializable Thread address, not an authorization token. Row ids are
   opaque; resolve by equality against the owned Thread's committed rows."
  (:require [clojure.string :as str]))

(defn- identifier? [x]
  (and (string? x) (not (str/blank? x))))

(def ThreadLocation
  "Shared Malli input schema, kept as data for browser consumers."
  [:map {:closed true}
   [:thread-id [:fn identifier?]]
   [:row-id [:fn identifier?]]])

(defn location [thread-id row-id]
  (when (and (identifier? thread-id) (identifier? row-id))
    {:thread-id thread-id :row-id row-id}))
