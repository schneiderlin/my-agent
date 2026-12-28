(ns com.zihao.my-agent-missionary.graph-extraction-test
  "The run's own contract: the loop covers a source batch by batch, a refusal is
   a terminal status rather than an exception, one source runs at a time, abort
   stops at a batch boundary and keeps what was merged, and the ledger sees one
   row per run."
  (:require [clojure.data.json :as json]
            [clojure.java.io :as io]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing use-fixtures]]
            [com.zihao.agent-graph.interface :as graph]
            [com.zihao.agent-model.interface :as models]
            [com.zihao.agent-session.interface :as session]
            [com.zihao.my-agent-missionary.graph-extraction :as extraction]
            [com.zihao.my-agent-missionary.graph-settings :as settings]
            [com.zihao.my-agent-missionary.graph-extract.support :as support])
  (:import [java.nio.file Files]
           [java.nio.file.attribute FileAttribute]))

(def user-id "user-1")
(def source-id "thread-runtime")

(def ^:dynamic *env* nil)

(defn- temp-dir []
  (.toFile (Files/createTempDirectory "graph-extraction" (make-array FileAttribute 0))))

(defn- delete-tree! [directory]
  (doseq [file (reverse (file-seq directory))] (io/delete-file file true)))

(use-fixtures :each
  (fn [run]
    (let [dir (temp-dir)
          db (session/open! (str (io/file dir "server.sqlite")))]
      (try
        ;; The catalogue is the only authority on which model ids exist, and these
        ;; tests never call a model, so it answers with the two ids a slot stores.
        (with-redefs [models/list-models (fn [_ _] [{:id "extractor-model"} {:id "auditor-model"}])]
          (binding [*env* {:dir dir
                           :db db
                           :settings (settings/service db {:stub true})}]
            (run)))
        (finally (delete-tree! dir))))))

;; ── the fakes ───────────────────────────────────────────────────────────────

(def messages
  "Three assistant rows that batch as [[m1 m2] [m3]] under the 4096-token budget."
  [{:id (str source-id "/0/0/assistant") :chars 12000}
   {:id (str source-id "/0/1/assistant") :chars 4000}
   {:id (str source-id "/1/0/assistant") :chars 12000}])

(defn- sources
  ([] (sources {}))
  ([{:keys [items title] :or {title "JavaScript runtime foundations"}}]
   (fn [uid asked]
     (when (and (= uid user-id) (= asked source-id))
       {:title title
        :items (vec (or items
                        (map (fn [{:keys [id chars]}]
                               (support/assistant-item id (support/text chars)))
                             messages)))}))))

(defn- proposal-by-number
  [batch]
  (if (= 1 batch)
    {:propositions [{:id "p1" :name "Event loop"
                     :statement "JavaScript runs callbacks from a queue."
                     :message-id (str source-id "/0/0/assistant")}
                    {:id "p2" :name "Microtask priority"
                     :statement "Microtasks run before timers."
                     :message-id (str source-id "/0/1/assistant")}]
     :chains [{:premises ["p1"] :conclusion "p2"}]}
    {:propositions [{:id "p3" :name "Timer ordering"
                     :statement "Timers run after the queue drains."
                     :message-id (str source-id "/1/0/assistant")}]
     :chains []}))

(defn- proposal
  "The proposal for whichever batch the request carries. Keyed on the passage the
   request quotes rather than on a call counter, so a second run on the same source
   proposes the same nodes for the same batch."
  [request]
  (if (str/includes? (str (get-in request [:messages 0 :text])) (str source-id "/1/0/assistant"))
    (proposal-by-number 2)
    (proposal-by-number 1)))

(defn- extractor
  "One Extractor transport: a valid proposal per batch, recording every call."
  ([] (extractor {}))
  ([{:keys [on-call answer]}]
   (let [calls (atom 0)]
     (fn [request]
       (let [batch (swap! calls inc)]
         (when on-call (on-call batch request))
         {:model "extractor-model"
          :steps [{:batch batch}]
          :text (json/write-str (if answer (answer batch) (proposal request)))})))))

(defn- auditor
  "One Auditor transport: places nothing, so every proposal becomes a node."
  [& {:keys [answer]}]
  (fn [_request]
    {:model "auditor-model"
     :steps [{}]
     :text (if answer answer (json/write-str {"verdicts" {}}))}))

(defn- service!
  "One service per test. `:sources`, `:extractor`, `:auditor` and `:execute!` are
   the injectable seams; the rest is the test's own clock and id maker so every
   row is comparable."
  [{:keys [extractor auditor execute! clock] :as opts}]
  (let [queued (atom [])
        clock (or clock (let [now (atom 1000)] #(swap! now + 10)))
        ids (atom 0)]
    {:queued queued
     :service (extraction/service
                {:sources (if (contains? opts :sources)
                            (:sources opts)
                            (sources))
                 :settings (:settings *env*)
                 :transport {:extractor (fn [_ _] extractor)
                             :auditor (fn [_ _] auditor)}
                 :store (graph/open-store (io/file (:dir *env*) "users"))
                 :graph-tools {:search-propositions (fn [_] {:propositions []})
                               :read-proposition (fn [_] nil)}
                 :clock clock
                 :new-id #(str "run-" (swap! ids inc))
                 :line-id #(str % (swap! ids inc))
                 :execute! (or execute! (fn [work] (swap! queued conj work)))})}))

(defn- drain!
  "Run everything the executor was handed, in order."
  [{:keys [queued]}]
  (doseq [work (first (reset-vals! queued []))] (work)))

(defn- configure-slots! []
  ((:save-slots! (:settings *env*)) user-id
   {:extractor "extractor-model" :auditor "auditor-model"}))

(defn- store []
  (graph/open-store (io/file (:dir *env*) "users")))

(defn- folder []
  (graph/graph-data (store) user-id))

;; ── the loop ────────────────────────────────────────────────────────────────

(deftest one-source-is-covered-batch-by-batch
  (configure-slots!)
  (let [{:keys [service] :as harness} (service! {:extractor (extractor)
                                                 :auditor (auditor)})]
    (testing "starting answers the live row before anything runs"
      (let [answer ((:extract! service) user-id {:thread-id source-id})]
        (is (= "started" (:status answer)))
        (is (= :queued (get-in answer [:extraction :phase])))
        (is (= source-id (get-in answer [:extraction :source :id])))
        (is (= "JavaScript runtime foundations"
               (get-in answer [:extraction :source :label]))
            "the Thread's title is frozen into the source at start")))
    (testing "the live registry answers while the run is in flight"
      (let [{:keys [extractions]} ((:status service) user-id)]
        (is (= 1 (count extractions)))
        (is (= :running (:status (first extractions))))
        (is (nil? (:ended-at (first extractions))))))
    (drain! harness)
    (testing "the run ends completed, with two batches merged"
      (let [{:keys [extractions]} ((:status service) user-id)
            run (first extractions)]
        (is (= 1 (count extractions)) "one row: nothing is live once it ends")
        (is (= :completed (:status run)))
        (is (= nil (:phase run)) "a terminal run has no phase")
        (is (= nil (:batch run)))
        (is (number? (:ended-at run)))
        (is (false? (:retryable run)))
        (is (= {:extractor {:model "extractor-model" :steps [{:batch 1} {:batch 2}]}
                :auditor {:model "auditor-model" :steps [{} {}]}}
               (:stages run))
            "the stages add up across the run's batches, not just the last one")))
    (testing "the folder holds both batches and the coverage that says so"
      (is (= ["Event loop" "Microtask priority" "Timer ordering"]
             (mapv :name (:nodes (folder)))))
      (is (= 3 (count (graph/coverage (store) user-id)))))
    (testing "the ledger wrote one row for the run"
      (is (= 1 (count ((:history (:settings *env*)) user-id))))
      (is (= "completed" (:status (first ((:history (:settings *env*)) user-id))))))))

(deftest a-failing-audit-ends-the-run-and-is-retryable
  (configure-slots!)
  (let [{:keys [service] :as harness}
        (service! {:extractor (extractor)
                   :auditor (auditor :answer "I could not decide.")})]
    ((:extract! service) user-id {:thread-id source-id})
    (drain! harness)
    (let [run (first (:extractions ((:status service) user-id)))]
      (is (= :failed (:status run)))
      (is (= :audit_failed (:code run)))
      (is (true? (:retryable run)))
      (is (string? (:error run)))
      (is (= "auditor-model" (get-in run [:stages :auditor :model]))
          "a failed audit still reports the model it paid for"))
    (is (= [] (:nodes (folder))) "nothing is written when the audit refuses")))

(deftest a-source-runs-one-at-a-time
  (configure-slots!)
  (let [{:keys [service queued]}
        (service! {:extractor (extractor) :auditor (auditor)})]
    (is (= "started" (:status ((:extract! service) user-id {:thread-id source-id}))))
    (let [second ((:extract! service) user-id {:thread-id source-id})]
      (is (= "busy" (:status second)))
      (is (= :running (get-in second [:extraction :status]))
          "the answer is the run that holds the source, not an error")
      (is (= 1 (count @queued)) "no second run is queued"))))

(deftest a-covered-source-has-nothing-to-extract
  (configure-slots!)
  (let [{:keys [service] :as harness} (service! {:extractor (extractor)
                                                 :auditor (auditor)})]
    ((:extract! service) user-id {:thread-id source-id})
    (drain! harness)
    (let [answer ((:extract! service) user-id {:thread-id source-id})]
      (is (= "nothing-to-extract" (:status answer)))
      (is (= :complete (get-in answer [:coverage :state]))
          "the preflight answers the same coverage value the page reads")
      (is (nil? (get-in answer [:coverage :next-batch]))))))

(defn- aborting-extractor
  "An Extractor that presses abort while its first batch is in flight, which is
   the only moment a real user can press it."
  [service-ref]
  (extractor {:on-call (fn [batch _]
                         (when (= 1 batch)
                           (is (= true (:cancelled ((:abort! @service-ref) user-id
                                                    {:source-id source-id}))))))}))

(deftest abort-stops-at-a-batch-boundary-and-keeps-what-was-merged
  (configure-slots!)
  (let [service* (atom nil)
        harness (service! {:extractor (aborting-extractor service*)
                           :auditor (auditor)})]
    (reset! service* (:service harness))
    ((:extract! (:service harness)) user-id {:thread-id source-id})
    (drain! harness)
    (let [run (first (:extractions ((:status (:service harness)) user-id)))]
      (is (= :cancelled (:status run)))
      (is (= :cancelled (:code run)))
      (is (true? (:retryable run)))
      (is (true? (:retryable (first ((:history (:settings *env*)) user-id))))
          "a cancelled run keeps a retryable ledger row"))
    (testing "the batch that was in flight completed and merged"
      (is (= ["Event loop" "Microtask priority"] (mapv :name (:nodes (folder)))))
      (is (= 2 (count (graph/coverage (store) user-id)))
          "its coverage advanced too, so a retry resumes after it"))))

(deftest abort-during-a-tool-round-leaves-the-batch-uncovered
  (configure-slots!)
  (let [service* (atom nil)
        calls (atom 0)
        harness (service! {:extractor (extractor)
                           :auditor (fn [request]
                                      (if (= 1 (swap! calls inc))
                                        (do ((:abort! @service*) user-id {:source-id source-id})
                                            {:model "auditor-model" :steps [{}]
                                             :tool-calls [{:id "c1" :name "read_proposition"
                                                           :args {:id "n_1"}}]})
                                        ((auditor) request)))})]
    (reset! service* (:service harness))
    ((:extract! @service*) user-id {:thread-id source-id})
    (drain! harness)
    (let [run (first (:extractions ((:status @service*) user-id)))]
      (is (= :cancelled (:status run)))
      (is (true? (:retryable run)))
      (is (= 1 @calls))
      (is (empty? (:nodes (folder))))
      (is (empty? (graph/coverage (store) user-id))))))

(deftest retry-starts-a-new-run-and-skips-covered-batches
  (configure-slots!)
  (let [service* (atom nil)
        batches (atom [])
        ;; The second batch's audit fails the first time; the retry then covers it.
        failing (atom true)
        harness (service!
                  {:extractor (extractor {:on-call (fn [batch _] (swap! batches conj batch))})
                   :auditor (fn [_]
                              (if (and @failing (= 2 (count @batches)))
                                {:model "auditor-model" :steps [{}] :text "not a verdict"}
                                {:model "auditor-model" :steps [{}]
                                 :text (json/write-str {"verdicts" {}})}))})]
    (reset! service* (:service harness))
    ((:extract! (:service harness)) user-id {:thread-id source-id})
    (drain! harness)
    (let [failed (first (:extractions ((:status (:service harness)) user-id)))]
      (is (= :failed (:status failed)))
      (is (= ["Event loop" "Microtask priority"] (mapv :name (:nodes (folder))))
          "the first batch is merged and stays merged")
      (reset! failing false)
      (reset! batches [])
      (let [answer ((:retry! (:service harness)) user-id
                    {:history-id (:id (first ((:history (:settings *env*)) user-id)))})
            retried (:extraction answer)]
        (is (= "started" (:status answer)))
        (is (not= (:id failed) (:id retried))
            "a retry is a new run, not a resume of the old row")
        (drain! harness)
        (is (= 1 (count @batches))
            "the retry extracted one batch: the covered one is behind the checkpoint")
        (is (= ["Event loop" "Microtask priority" "Timer ordering"]
               (mapv :name (:nodes (folder)))))
        (is (= #{"failed" "completed"}
               (into #{} (map :status) ((:history (:settings *env*)) user-id)))
            "two runs, two rows")))))

(deftest a-refused-retry-says-why
  (configure-slots!)
  (let [{:keys [service] :as harness} (service! {:extractor (extractor) :auditor (auditor)})]
    ((:extract! service) user-id {:thread-id source-id})
    (drain! harness)
    (let [history-id (:id (first ((:history (:settings *env*)) user-id)))
          error (try ((:retry! (:service harness)) user-id {:history-id "no-such-run"})
                     nil (catch clojure.lang.ExceptionInfo error error))]
      (is (= :graph_run_not_found (:code (ex-data error))))
      (testing "a completed run is not retryable"
        (let [error (try ((:retry! service) user-id {:history-id history-id})
                         nil (catch clojure.lang.ExceptionInfo error error))]
          (is (= :not_retryable (:code (ex-data error)))))))))

(deftest an-unreadable-thread-is-not-extracted
  (configure-slots!)
  (let [{:keys [service]} (service! {:sources (sources) :extractor (extractor) :auditor (auditor)})]
    (let [error (try ((:extract! service) user-id {:thread-id "someone-elses"})
                     nil (catch clojure.lang.ExceptionInfo error error))]
      (is (= :session_not_found (:code (ex-data error))))
      (is (= 404 (:status (ex-data error)))))
    (let [error (try ((:coverage service) user-id "someone-elses")
                     nil (catch clojure.lang.ExceptionInfo error error))]
      (is (= :session_not_found (:code (ex-data error)))))))

(deftest extraction-needs-both-model-slots
  (let [{:keys [service queued]} (service! {:extractor (extractor) :auditor (auditor)})
        error (try ((:extract! service) user-id {:thread-id source-id})
                   nil (catch clojure.lang.ExceptionInfo error error))]
    (is (= :graph_models_missing (:code (ex-data error))))
    (is (= 422 (:status (ex-data error))))
    (is (= [] @queued))))

(deftest live-progress-resets-per-batch-and-model-errors-are-safe
  (configure-slots!)
  (let [service* (atom nil)
        samples (atom [])
        harness (service!
                  {:extractor (extractor)
                   :auditor (fn [request]
                              (let [{:keys [extractions graph_revision]} ((:status @service*) user-id)
                                    {:keys [batch stage-turns]} (first extractions)]
                                (swap! samples conj [batch stage-turns graph_revision])
                                (case (count @samples)
                                  1 {:model "audit" :steps [{}]
                                     :tool-calls [{:id "c" :name "read_proposition" :args {:id "a"}}]}
                                  2 ((auditor) request)
                                  (throw (ex-info "private" {:code :model_call_failed
                                                             :error {:category :RateLimit :status-code 429}
                                                             :error/trusted {:message "private"}})))))})]
    (reset! service* (:service harness))
    ((:extract! @service*) user-id {:thread-id source-id})
    (drain! harness)
    (is (= [[{:index 1 :of 2} 0] [{:index 1 :of 2} 1] [{:index 2 :of 2} 0]]
           (mapv #(subvec % 0 2) @samples)))
    (let [[a b c] (map last @samples)
          run (first (:extractions ((:status @service*) user-id)))]
      (is (and (string? a) (= a b) (not= b c)))
      (is (true? (:retryable run)))
      (is (str/includes? (:error run) "429"))
      (is (not (str/includes? (pr-str run) "private")))
      (is (= 2 (count (get-in run [:stages :auditor :steps])))))))

(deftest an-infrastructure-failure-is-not-retryable
  (configure-slots!)
  (let [{:keys [service] :as harness}
        (service! {:extractor (fn [_request]
                                ;; The transport is what fails here: the Thread read
                                ;; succeeded, so the run had already started.
                                (throw (ex-info "Model transport down" {})))
                   :auditor (auditor)})]
    ((:extract! service) user-id {:thread-id source-id})
    (drain! harness)
    (let [run (first (:extractions ((:status service) user-id)))]
      (is (= :failed (:status run)))
      (is (false? (:retryable run))
          "a transport or store failure is infrastructure, and a retry cannot fix it")
      (is (str/includes? (:error run) "Model transport down")))))

(deftest coverage-is-one-source-and-shrinks-as-it-is-covered
  (configure-slots!)
  (let [{:keys [service] :as harness} (service! {:extractor (extractor) :auditor (auditor)})]
    (is (= {:slots 3 :covered 0 :uncovered 3 :next-batch {:index 1 :of 2} :state :pending}
           (select-keys ((:coverage service) user-id source-id)
                        [:slots :covered :uncovered :next-batch :state])))
    ((:extract! service) user-id {:thread-id source-id})
    (drain! harness)
    (is (= {:slots 3 :covered 3 :uncovered 0 :next-batch nil :state :complete}
           (select-keys ((:coverage service) user-id source-id)
                        [:slots :covered :uncovered :next-batch :state])))))
