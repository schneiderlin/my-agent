(ns com.zihao.agent-memory.worker
  "One SCI evaluation per process. Only EDN values cross the pipe."
  (:require [clojure.edn :as edn]
            [sci.core :as sci]))

(def ^:private core-symbols
  '[do if when when-not if-let when-let and or not let let* fn fn* quote
    -> ->> as-> some-> cond case partial comp juxt identity constantly apply
    = not= < <= > >= + - * / min max inc dec mod zero? pos? neg?
    nil? some? string? number? keyword? map? vector? sequential? coll? set?
    str subs pr-str name namespace keyword symbol random-uuid parse-uuid
    list vector vec hash-map hash-set set seq first second last next rest nth
    keys vals key val get get-in assoc assoc-in dissoc update update-in merge
    contains? select-keys empty? count into conj cons concat range repeat
    take drop take-while drop-while sort sort-by reverse distinct group-by
    map mapv mapcat filter filterv remove keep reduce reduce-kv some every?
    frequencies zipmap partition-all])

(defn- send! [value]
  (let [s (pr-str value)]
    (when (> (count s) 65536) (throw (Exception. "Request too large")))
    (println s) (flush)))

(defn- remote [op]
  (fn [& args]
    (send! [:call op (vec args)])
    (edn/read-string (read-line))))

(defn -main [& _]
  (try
    (let [[code ops] (edn/read-string (read-line))
          api (into {} (map (fn [op] [(symbol op) (remote op)])) ops)
          result (sci/eval-string code {:namespaces {'mem api}
                                        :allow (into core-symbols (map #(symbol "mem" %) ops))})]
      (binding [*print-length* 256 *print-level* 20]
        (send! [:result (pr-str result)])))
    (catch Throwable e (send! [:error (subs (str (ex-message e)) 0 (min 500 (count (str (ex-message e)))))]))))