(ns com.zihao.my-agent-missionary.graph-extract.read-source-test
  "The entry cell's contract: a Thread's assistant rows become ordered coverage
   slots, and a Thread that taught nothing readable is a refusal."
  (:require [clojure.test :refer [deftest is testing]]
            [com.zihao.my-agent-missionary.graph-extract.read-source :as read-source]
            [com.zihao.my-agent-missionary.graph-extract.support :as support]
            [com.zihao.cell-missionary.interface :as cell]
            [missionary.core :as m]))

(def thread-id "thread-runtime")

(defn- reader
  "A `:sources` reader answering one Thread, recording who asked for it."
  [calls {:keys [title items]}]
  (fn [user-id source-id]
    (swap! calls conj [user-id source-id])
    (when-not (nil? items) {:title title :items items})))

(defn- read-thread
  [{:keys [title items source] :or {source {:kind :chat :id thread-id :label nil}}}]
  (let [calls (atom [])
        resources {:sources (reader calls {:title title :items items})}]
    {:result (m/? (cell/task read-source/cell resources
                                   {:run-id "run-1" :user-id "user-1" :source source}))
     :calls @calls}))

(deftest one-thread-answers-its-assistant-prose-oldest-first
  (let [{:keys [result calls]}
        (read-thread {:title "JavaScript runtime foundations"
               :items [(support/assistant-item (str thread-id "/0/0/assistant") "The event loop ")
                       {:id (str thread-id "/0/0/assistant/tool/c1") :type :tool
                        :tool "bash" :result "ok"}
                       {:id (str thread-id "/0/user/0") :type :user :content "why?"}
                       (support/assistant-item (str thread-id "/0/1/assistant")
                                               "Microtasks run first.")]})]
    (is (= [["user-1" thread-id]] calls)
        "the reader is asked for one Thread of one account")
    (is (= [(str thread-id "/0/0/assistant") (str thread-id "/0/1/assistant")]
           (mapv :message-id (:slots result)))
        "assistant rows become slots in the order the learner read them; tool and input
         rows carry no prose to extract")
    (is (= "JavaScript runtime foundations" (get-in result [:source :label]))
        "the Thread's title travels into the source, so a rename later cannot confuse
         what was extracted")
    (is (= thread-id (get-in result [:source :id])))))

(deftest a-thread-that-taught-nothing-readable-is-refused
  (testing "only tool calls, reasoning and blank answers"
    (let [{:keys [result]}
          (read-thread {:title "Only tools"
                 :items [{:id (str thread-id "/0/0/assistant") :type :assistant
                          :content "" :thinking "weighing options"}
                         {:id (str thread-id "/0/0/assistant/tool/c1") :type :tool
                          :tool "bash" :result "ok"}]})]
      (is (= :nothing_to_extract (get-in result [:refusal :code])))
      (is (nil? (:slots result)))))
  (testing "a Thread that no longer exists"
    (let [{:keys [result]} (read-thread {:title nil :items nil})]
      (is (= :nothing_to_extract (get-in result [:refusal :code]))
          "there is nothing to extract, and that is an answer rather than a fault"))))

(deftest only-a-finished-answer-becomes-a-slot
  (let [{:keys [result]}
        (read-thread {:title "Runtime foundations"
                      :items [(support/assistant-item (str thread-id "/0/0/assistant")
                                                      "Queues run callbacks.")
                              ;; Half a sentence, still streaming.
                              (assoc (support/assistant-item (str thread-id "/0/1/assistant")
                                                             "Microtasks run before")
                                     :receiving-assistant-output? true)
                              ;; An answer the learner was told failed.
                              (assoc (support/assistant-item (str thread-id "/0/2/assistant") "")
                                     :error "provider refused")]})]
    (is (= [(str thread-id "/0/0/assistant")] (mapv :message-id (:slots result)))
        "the graph is append-only, so a half-streamed sentence must not become the
         first half of a permanent node")))

(deftest a-renamed-thread-keeps-the-title-it-was-extracted-under
  (let [{:keys [result]}
        (read-thread {:title "  Runtime foundations  "
                      :items [(support/assistant-item (str thread-id "/0/0/assistant")
                                                      "Text.")]
                      :source {:kind :chat :id thread-id :label "Old name"}})]
    (is (= "Runtime foundations" (get-in result [:source :label])))
    (testing "a Thread with no title falls back to the label the caller had"
      (let [fallback (read-source/read-source
                      {:sources (fn [_ _]
                                  {:title nil
                                   :items [(support/assistant-item "m1" "Text.")]})}
                      {:run-id "run-1" :user-id "user-1"
                       :source {:kind :chat :id thread-id :label "Old name"}})]
        (is (= "Old name" (get-in fallback [:source :label])))))))
