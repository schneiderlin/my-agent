(ns windows.verify
  (:require [clojure.edn :as edn]
            [clojure.java.io :as io]
            [clojure.string :as str]
            [windows.installer :as installer]
            [windows.support :as s]
            [windows.updates :as updates]))

;; Only the synthetic update channel is independent of the actual release binaries.
(def suites {"quick" [:replacement :updates]
             "updates" [:updates]
             "smoke" [:desktop]
             "build" [:build]
             "install" [:install]
             "rc" [:replacement :updates :desktop :upgrade]})

(defn plan [[suite & args]]
  (let [[flags previous] (split-with #(not= "--previous" %) args)
        opts (set flags) steps (get suites (or suite "quick"))]
    (s/check (and steps (every? #{"--full" "--slim" "--runner"} opts)
                  (or (empty? previous) (and (= "rc" suite) (= 2 (count previous)) (not (str/blank? (second previous)))))
                  (or (not (opts "--runner")) (#{"build" "install"} suite))
                  (or (not (opts "--slim")) (#{"build" "install" "rc"} suite)))
             "Usage: clojure -M:windows-test quick|updates|smoke|build|install|rc [--full] [--slim] [--runner] [--previous DIR]")
    (s/check (or (not= "rc" suite) (second previous))
             "BLOCKED: rc requires --previous DIR with a trusted previous Desktop payload")
    {:steps steps :full? (contains? opts "--full") :slim? (contains? opts "--slim")
     :runner? (contains? opts "--runner") :previous (second previous)}))

(defn reusable? [record inputs now]
  (and (= :passed (:status record)) (= inputs (:inputs record))
       (integer? (:at record)) (<= 0 (- now (:at record))) (< (- now (:at record)) (* 30 86400000))))

(defn- update-inputs []
  {:environment (select-keys (installer/environment) [:windows :powershell :clr])
   :java (System/getProperty "java.runtime.version") :arch (System/getProperty "os.arch")
   :files (into (sorted-map) (for [path (conj updates/inputs "test/windows-probe.ps1")]
                               [path (s/sha (io/file s/project path))]))})

(defn- updates! [full?]
  (let [cache (io/file s/project ".runtime/test-results/updates.edn")
        record (when (.isFile cache) (try (edn/read-string (slurp cache)) (catch Exception _ nil)))
        inputs (update-inputs)]
    (if (and (not full?) (reusable? record inputs (System/currentTimeMillis)))
      (println "CACHED updates" (str (java.time.Instant/ofEpochMilli (:at record))))
      (do
        (when (.exists cache) (io/delete-file cache))
        (updates/verify!)
        (s/check (= inputs (update-inputs)) "Update inputs changed during verification")
        (s/put! cache (pr-str {:status :passed :inputs inputs :at (System/currentTimeMillis)}))
        (println "PASS updates")))))

(defn -main [& args]
  (try
    (let [{:keys [steps full?] :as opts} (plan args)]
      (doseq [step steps]
        (println "Checking" (name step))
        (let [start (System/nanoTime)]
          (case step
            :replacement (installer/replacement-test!)
            :updates (updates! full?)
            :desktop (installer/smoke!)
            :build (installer/verify! (assoc opts :build-only? true))
            (:install :upgrade) (installer/verify! opts))
          (when-not (= step :updates)
            (println "PASS" (name step) (quot (- (System/nanoTime) start) 1000000) "ms")))))
    (finally (shutdown-agents))))
