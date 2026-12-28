(ns com.zihao.agent-sqlite.writer
  "One in-process writer gate for every subsystem sharing a SQLite datasource."
  (:require [next.jdbc :as jdbc]))

(defmacro ^{:clj-kondo/lint-as 'clojure.core/locking} with-write-lock
  "Run body under the datasource's shared writer gate. Reads stay outside it."
  [db & body]
  `(locking ~db ~@body))

(defmacro ^{:clj-kondo/lint-as 'next.jdbc/with-transaction} with-write-transaction
  "Run one complete SQLite write transaction under the shared writer gate."
  [[tx db] & body]
  `(with-write-lock ~db
     (jdbc/with-transaction [~tx ~db]
       ~@body)))
