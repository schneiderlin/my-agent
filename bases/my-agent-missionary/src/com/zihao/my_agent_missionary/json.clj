(ns com.zihao.my-agent-missionary.json
  "One JSON response writer for the product boundary.

   Kept out of the Ring handler namespace so the administrator console can build
   responses without depending on it, and without a second serialization rule."
  (:require [clojure.data.json :as json]))

(defn response
  [status data]
  {:status status
   :headers {"content-type" "application/json; charset=utf-8"
             "cache-control" "no-store"
             "x-content-type-options" "nosniff"}
   :body (json/write-str data)})
