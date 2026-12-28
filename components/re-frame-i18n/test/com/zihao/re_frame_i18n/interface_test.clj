(ns com.zihao.re-frame-i18n.interface-test
  (:require
   [clojure.test :refer [deftest is testing]]
   [com.zihao.re-frame-i18n.interface :as i18n]))

(def messages
  {:zh {:app/title "示例" :greeting/name "你好，{name}"}
   :en {:app/title "Example" :greeting/name "Hello, {name}"}})

(def catalog
  (i18n/catalog
   {:default-locale :zh
    :locales [:zh :en]
    :locale-metadata
    {:zh {:label "中文" :html-lang "zh-CN"}
     :en {:label "English" :html-lang "en"}}
    :messages messages}))

(def runtime
  (i18n/runtime
   {:id :example/i18n
    :module-path [:ui :example :i18n]
    :storage-key "example.locale"
    :catalog catalog
    :document-title-key :app/title}))

(deftest locale-selection-normalizes-supported-tags
  (is (= :zh (i18n/normalize-locale catalog "zh-CN")))
  (is (= :en (i18n/normalize-locale catalog " EN_us ")))
  (is (nil? (i18n/normalize-locale catalog "fr-FR")))
  (is (= :en (i18n/initial-locale catalog
                                  {:stored-locale "en-US"
                                   :browser-locale "zh-CN"})))
  (is (= :zh (i18n/initial-locale catalog
                                  {:stored-locale "invalid"
                                   :browser-locale "zh-TW"}))))

(deftest catalog-enforces-one-message-contract
  (is (thrown-with-msg?
       clojure.lang.ExceptionInfo
       #"same message keys"
       (i18n/catalog
        {:default-locale :zh
         :locales [:zh :en]
         :locale-metadata (:locale-metadata catalog)
         :messages {:zh {:only/zh "值"} :en {}}}))))

(deftest translation-supports-named-arguments-and-message-data
  (is (= "你好，Ada"
         (i18n/tr catalog :zh :greeting/name {:name "Ada"})))
  (let [message (i18n/message :greeting/name {:name "Ada"})]
    (is (= "Hello, Ada" (i18n/translate-message catalog :en message)))))

(deftest runtime-plans-frame-local-state-and-explicit-effects
  (testing "initialization uses preferences without persisting an inferred locale"
    (let [plan (i18n/initialize-plan runtime
                                     {:other/state true}
                                     {:browser-locale "en-GB"})]
      (is (= :en (get-in (:db plan) [:ui :example :i18n :locale])))
      (is (= [[(i18n/event-id runtime :apply-document)
               {:lang "en" :title "Example"}]]
             (:fx plan)))))
  (testing "an explicit choice is persisted and applied to the document"
    (let [plan (i18n/set-locale-plan runtime {} :en)]
      (is (= :en (get-in (:db plan) [:ui :example :i18n :locale])))
      (is (= [(i18n/event-id runtime :persist)
              (i18n/event-id runtime :apply-document)]
             (mapv first (:fx plan)))))))
