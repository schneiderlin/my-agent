(ns com.zihao.agent-memory-client.interface
  (:require [clojure.edn :as edn]
            [com.zihao.agent-memory.interface :as memory])
  (:import (java.net URI)
           (java.net.http HttpClient HttpClient$Version HttpRequest HttpRequest$BodyPublishers HttpResponse$BodyHandlers)
           (java.time Duration)))

(defn service [port token]
  (when-not (and (pos-int? port) (<= port 65535))
    (throw (ex-info "Invalid memory daemon port" {})))
  (let [client (-> (HttpClient/newBuilder) (.version HttpClient$Version/HTTP_1_1)
                   (.connectTimeout (Duration/ofSeconds 2)) .build)
        base (str "http://127.0.0.1:" port "/internal/memory/")]
    (letfn [(post [path payload]
              (let [request (-> (HttpRequest/newBuilder (URI/create (str base path)))
                                (.timeout (Duration/ofSeconds 12))
                                (.header "Content-Type" "application/edn")
                                (cond-> token (.header "Authorization" (str "Bearer " token)))
                                (.POST (HttpRequest$BodyPublishers/ofString (pr-str payload))) .build)
                    response (.send client request (HttpResponse$BodyHandlers/ofString))
                    result (edn/read-string (.body response))]
                (when-not (and (= 200 (.statusCode response)) (map? result) (contains? result :value))
                  (throw (ex-info (or (get-in result [:error :message]) "Invalid memory response")
                                  {:status (.statusCode response)})))
                (:value result)))]
      (memory/adapter #(post "pinned" {:uid %})
                      #(post "op" {:uid %1 :op %2 :args %3})
                      #(.close client)))))
