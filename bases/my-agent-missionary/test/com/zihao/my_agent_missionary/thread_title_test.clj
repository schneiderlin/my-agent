(ns com.zihao.my-agent-missionary.thread-title-test
  (:require [clojure.java.io :as io]
            [clojure.test :refer [deftest is testing]]
            [missionary.core :as m]
            [com.zihao.agent-model.interface :as models]
            [com.zihao.my-agent-missionary.hooks :as hooks]
            [com.zihao.my-agent-missionary.thread-title :as title]))

(deftest turn-completes-during-round-read
  (let [emit (atom nil) titles (atom [])
        service (hooks/service
                  {:hooks [(title/hook {:title-task-for (fn [_ _] (m/sp "Synthetic"))
                                        :rename! (fn [_ _ _ value] (swap! titles conj value) true)})]
                   :execute! (fn [run] (run)) :schedule! (fn [_ _] nil)
                   :context-for (fn [uid {:keys [session-id kind] :as event}]
                                  (let [round? (= kind :round/completed)]
                                    ;; The running snapshot was taken before the terminal commit.
                                    (when round? (@emit uid (assoc event :kind :turn/completed)))
                                    {:user-id uid :thread-id session-id :preferences {:auto-thread-title? true}
                                     :first-turn {:number 0 :responses 1 :status (if round? :running :completed)}}))})]
    (try (reset! emit (:emit! service))
         (@emit "u" {:session-id "t" :kind :round/completed})
         (is (= ["Synthetic"] @titles))
         (finally ((:shutdown! service))))))

(defn- await! [task]
  (let [done (promise) cancel (task #(deliver done [:ok %]) #(deliver done [:error %]))
        [status value] (deref done 5000 [:timeout nil])]
    (case status
      :ok value
      :error (throw value)
      (do (cancel) (throw (ex-info "Test task timed out" {}))))))

(defn with-catalogue [f]
  (let [dir (.toFile (java.nio.file.Files/createTempDirectory
                       "thread-title-models"
                       (make-array java.nio.file.attribute.FileAttribute 0)))
        path (.getPath (io/file dir "models.sqlite"))]
    (try (f (models/service path))
         (finally (doseq [file (reverse (file-seq dir))] (io/delete-file file))))))

(defn- provider [name]
  {:name name :protocol :openai-chat-completions
   :base-url "https://example.invalid/v1"})

(defn- model [provider-id name]
  {:name name :provider-id provider-id :remote-model "remote-1"
   :context-window 100000 :max-output-tokens 8000 :supports-images false})

(defn- enabled [first-turn & {:as overrides}]
  (merge {:preferences {:auto-thread-title? true}
          :title nil
          :first-turn first-turn}
         overrides))

(deftest a-thread-is-named-once-its-first-turn-says-enough
  (testing "the third accepted response names a Turn that is still running"
    (is (nil? (title/judge (enabled {:number 0 :status :running :responses 2})))
        "two responses say too little about the Thread")
    (is (= {:reason :round-threshold-reached :responses 3 :threshold 3}
           (title/judge (enabled {:number 0 :status :running :responses 3})))))
  (testing "a first Turn that finishes sooner is named when it ends"
    (is (= {:reason :first-turn-completed :responses 1 :threshold 3}
           (title/judge (enabled {:number 0 :status :completed :responses 1}))))
    (is (= {:reason :first-turn-completed :responses 3 :threshold 3}
           (title/judge (enabled {:number 0 :status :completed :responses 3})))
        "the end of the Turn is the retry point when the early attempt failed"))
  (testing "a Turn that needed more than the threshold names nothing at its end"
    (is (nil? (title/judge (enabled {:number 0 :status :completed :responses 4})))))
  (testing "only the first Turn names the Thread, and only when it completed"
    (is (nil? (title/judge (enabled {:number 1 :status :running :responses 5}))))
    (is (nil? (title/judge (enabled {:number 0 :status :cancelled :responses 1}))))
    (is (nil? (title/judge (enabled {:number 0 :status :paused :responses 1}))))
    (is (nil? (title/judge (enabled nil)))))
  (testing "an existing title belongs to whoever wrote it"
    (is (nil? (title/judge (enabled {:number 0 :status :completed :responses 1}
                                    :title "Manual")))))
  (testing "the account decides whether the Server names its Threads"
    (is (nil? (title/judge {:preferences {:auto-thread-title? false}
                            :title nil
                            :first-turn {:number 0 :status :completed :responses 1}})))
    (is (nil? (title/judge {:title nil
                            :first-turn {:number 0 :status :completed :responses 1}}))
        "a preference the account has not answered yet reads as off for this judge"))
  (testing "the threshold is an argument, so a policy change is one value"
    (is (= {:reason :round-threshold-reached :responses 2 :threshold 2}
           (title/judge (enabled {:number 0 :status :running :responses 2}
                                 :threshold 2))))))

(deftest titles-use-the-accounts-minimax-model-and-no-other
  (with-catalogue
    (fn [catalogue]
      (let [openai (:id (models/create-provider! catalogue "alice" (provider "OpenAI") "key"))
            _ (models/create-model! catalogue "alice" (model openai "GPT"))]
        (is (nil? (title/minimax-model catalogue "alice"))
            "a title never falls back to whichever provider the account happens to have")
        (let [minimax (:id (models/create-provider! catalogue "alice" (provider "MiniMax") "key"))
              chosen (:id (models/create-model! catalogue "alice" (model minimax "MiniMax M2")))]
          (is (= chosen (:id (title/minimax-model catalogue "alice"))))
          (is (nil? (title/minimax-model catalogue "bob")) "another account's models are not title models")
          (is (nil? (title/minimax-model catalogue nil))))))))

(deftest the-title-task-summarizes-the-durable-journal-with-the-title-model
  (with-catalogue
    (fn [catalogue]
      (let [minimax (:id (models/create-provider! catalogue "alice" (provider "MiniMax") "key"))
            chosen (:id (models/create-model! catalogue "alice" (model minimax "MiniMax M2")))
            seen (atom [])
            task-for (title/title-task-for
                       {:catalogue catalogue
                        :model-options
                        (fn [thread-id {:keys [config]}]
                          {:title-task (fn [journal]
                                         (m/sp
                                           (swap! seen conj [thread-id (:model-id config) journal])
                                           "生成的标题"))})
                        :load-journal (fn [thread-id] [{:role :user :text thread-id}])})]
        (is (= "生成的标题" (await! (task-for "alice" "t1"))))
        (is (= [["t1" chosen [{:role :user :text "t1"}]]] @seen)
            "one call: the Thread's journal through this account's MiniMax model")
        (is (nil? (task-for "bob" "t1")) "no model, no task, and the caller decides what to say")))))

(defn- hook-with [title-task renamed]
  (title/hook {:title-task-for title-task
               :rename! #(swap! renamed conj [%1 %2 %3 %4])}))

(def ^:private naming-context
  {:user-id "alice" :thread-id "t1" :title nil})

(deftest the-hook-runs-the-policy-as-one-product-action
  (let [renamed (atom []) hook (hook-with (fn [_ _] (m/sp "新标题")) renamed)]
    (is (= :thread-title (:id hook)))
    (is (= #{:round/completed :turn/completed} (:kinds hook)))
    ((:run hook) naming-context {:reason :round-threshold-reached})
    (is (= [["alice" "t1" nil "新标题"]] @renamed))))

(deftest a-hook-that-cannot-name-the-thread-writes-nothing-and-says-so
  (let [renamed (atom [])
        unavailable (hook-with (fn [_ _] nil) renamed)
        failing (hook-with (fn [_ _] (m/sp (throw (ex-info "boom" {:code :boom})))) renamed)]
    (testing "an account without a title model is an expected outcome, not a failure"
      ((:run unavailable) naming-context {:reason :first-turn-completed})
      (is (empty? @renamed)))
    (testing "a failing model call stays out of the Turn"
      ((:run failing) naming-context {:reason :first-turn-completed})
      (is (empty? @renamed)))))
