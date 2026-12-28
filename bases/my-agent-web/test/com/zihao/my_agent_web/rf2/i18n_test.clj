(ns com.zihao.my-agent-web.rf2.i18n-test
  (:require
   [clojure.string :as str]
   [clojure.test :refer [deftest is]]
   [com.zihao.my-agent-web.rf2.i18n :as i18n]))

(deftest resource-backed-messages-carry-text-in-every-locale
  ;; The catalog itself rejects a key-set mismatch or a non-keyword key at load,
  ;; so the only thing left for this test is what it cannot check: usable values.
  (doseq [[locale messages] i18n/messages
          [key value] messages]
    (is (and (string? value) (not (str/blank? value)))
        (str locale " " key " must be non-blank text"))))
