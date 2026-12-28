(ns code-intelligence.main
  (:require [clojure.edn :as edn]
            [code-intelligence.core :as core]))

(defn- read-request []
  (let [header (.readNBytes System/in 8)]
    (when (pos? (alength header))
      (let [size (parse-long (String. header "US-ASCII"))]
        (when-not (and size (<= 1 size 4194304)) (throw (ex-info "Invalid frame" {})))
        (edn/read-string (String. (.readNBytes System/in size) "UTF-8"))))))

(defn -main [& _]
  (let [out System/out]
    (System/setOut System/err)
    (binding [*out* *err*]
      (loop []
        (when-let [{:keys [id protocol] :as request} (deref (future (read-request)) 90000 nil)]
          (when-not (= protocol 1) (throw (ex-info "Unknown protocol" {})))
          (let [response (try (core/query request)
                              (catch Exception e (.printStackTrace e) {:status "unavailable"}))
                data (.getBytes (pr-str (assoc response :id id :protocol 1)) "UTF-8")]
            (when (> (alength data) 524288) (throw (ex-info "Reply too large" {})))
            (.print out (format "%08d" (alength data))) (.write out data) (.flush out))
          (recur))))
    (System/exit 0)))
