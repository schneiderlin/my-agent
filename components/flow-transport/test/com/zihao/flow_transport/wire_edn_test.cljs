(ns com.zihao.flow-transport.wire-edn-test
  (:require [cljs.reader :as reader]
            [cljs.test :refer-macros [deftest is]]
            [com.zihao.flow-transport.wire-edn :as wire]))

(deftest same-values-as-cljs-reader
  (let [output (apply str (repeat 256 "code: \"quoted\" \\escaped\\\t\r\n中文 😀\n"))
        packet {:acks 1
                :values {0 {:kind :snapshot :turns {19 {:text output}}}
                         2 {:kind :delta :status :running :output ""}}
                :ends #{4} :errors {}}]
    (doseq [src [nil "" " , ; no value\n"
                 (pr-str packet)
                 "[\"\" \"a\"\"b\" \"line\r\nbreak\" \"\\141b\\u263a\\n\\t\\b\\f\\r\"]"
                 "{:k \"keyword\" \"k\" \"string\" 1 \"number\" :ns/k #:foo{:s \"value\"}}"
                 "[#_\"skipped\" #uuid \"ef59fe88-909b-45b2-a0b6-db3f001df5f1\" #queue [\"a\" \"b\"]]"]]
      (is (= (reader/read-string src) (wire/read-string src))))))

(deftest same-errors-and-tag-options-as-cljs-reader
  (let [opts {:readers {'wire/example (fn [x] {:value x})}
              :default (fn [tag x] [tag x])}
        src "[#wire/example \"a\\u0062c\" #other \"after\"]"]
    (is (= (reader/read-string opts src) (wire/read-string opts src))))
  (doseq [src ["\"unterminated" "\"trailing\\" "\"bad\\k escape\""
               "\"incomplete\\u00\"" "{\"duplicate\" 1 \"duplicate\" 2}"]]
    (let [error (fn [read]
                  (try (read src) nil
                       (catch :default e [(ex-message e) (ex-data e)])))
          expected (error reader/read-string)]
      (is (some? expected))
      (is (= expected (error wire/read-string))))))
