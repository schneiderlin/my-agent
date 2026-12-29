(ns my-agent-dtlv
  "Open the source only through MDB_RDONLY. Datalevin startup may write, so
   run it exclusively on a transaction-consistent private LMDB copy."
  (:require [clojure.edn :as edn]
            [clojure.java.io :as io]
            [clojure.string :as str]
            [datalevin.binding.cpp.buffer :as buffer]
            [datalevin.constants :as c]
            [datalevin.core :as d]
            [my-agent-evidence :as view])
  (:import [datalevin.cpp Env]
           [java.nio.file Files]
           [java.nio.file.attribute FileAttribute]))

(defn with-snapshot [path f]
  (let [src (.getCanonicalFile (io/file path))
        data (io/file src "data.mdb")
        version (io/file src "VERSION")]
    (when-not (and (.isFile data) (pos? (.length data)) (.isFile version)
                   (= c/version (str/trim (slurp version)))
                   (.isFile (io/file src "lock.mdb")))
      (throw (ex-info (str "Missing or incompatible Datalevin store: " src) {})))
    (let [tmp (.toFile (Files/createTempDirectory "agent-evidence-" (make-array FileAttribute 0)))]
      (try
        (let [env (Env/create (str src) (* 1048576 (c/pick-mapsize data))
                              c/*max-readers* c/*max-dbs*
                              (buffer/kv-flags #{:rdonly-env :notls}))]
          (try (.copy env (str tmp) false) (finally (.close env))))
        (io/copy version (io/file tmp "VERSION"))
        (let [conn (d/create-conn (str tmp))]
          (try (f conn) (finally (d/close conn))))
        (finally (doseq [file (reverse (file-seq tmp))] (io/delete-file file)))))))

(defn children [db attr parent]
  (map #(d/entity db (:e %)) (d/datoms db :ave attr (:db/id parent))))

(defn summaries [db]
  (for [dt (d/datoms db :ave :thread/id)
        :let [t (d/entity db (:e dt))]]
    {:id (:thread/id t) :handle (second (:thread/handle-key t)) :title (:thread/title t)
     :model-label (:thread/model-label t) :workdir (:thread/workdir t)
     :parent-session-id (:thread/parent-id t) :status (:thread/status t)
     :activity-at (:thread/activity-at t) :archived? (:thread/archived? t)}))

(defn identity-row [t]
  (let [bot (:thread/bot t) m (:thread/metadata t)
        tools (or (:bot/tool-ids bot) (:tool-ids (:bot/settings bot)))]
    (cond-> {:kind (:thread/kind t) :stored-agent (:agent-id m)
             :config-agent (get-in m [:config :agent-definition :id])}
      bot (assoc :bot (:bot/id bot) :bot-definition (:bot/definition-id bot)
                 :custom-tools? (some? tools)
                 :custom-create-trigger? (boolean (some #{"create_trigger"} tools))))))

(defn history [db t {:keys [turn]}]
  (for [tr (sort-by :turn/number (children db :turn/thread t))
        :when (or (nil? turn) (= turn (:turn/number tr)))
        r (sort-by :round/number (children db :round/turn tr))]
    {:turn (:turn/number tr) :round (:round/number r) :entity r
     :calls (sort-by :call/ordinal (children db :call/round r))}))

(defn tool-rows [db rows tool]
  (for [{:keys [turn round calls]} rows c calls
        :when (or (nil? tool) (= tool (:call/name c)))
        :let [result (d/entity db [:result/call (:db/id c)])]]
    (cond-> {:turn turn :round round :name (:call/name c) :args (:args (:call/request c))}
      result (assoc :result (:result/output result)))))

(defn round-row [{:keys [turn round entity calls]}]
  (let [{:keys [stop-reason usage]} (:round/model-state entity)]
    (cond-> {:turn turn :round round :status (:round/status entity)}
      (:round/error entity) (assoc :error (:round/error entity))
      stop-reason (assoc :stop stop-reason)
      usage (assoc :tokens {:in (:input-tokens usage) :out (:output-tokens usage)
                            :cached (:cached-input-tokens usage)})
      (seq calls) (assoc :tools (mapv #(hash-map :name (:call/name %) :args (:args (:call/request %))) calls)))))

(defn evidence [conn [cmd selector] {:keys [name all limit] :as opts}]
  (let [db @conn catalog (summaries db)]
    (case cmd
      "schema" (for [[attr spec] (sort-by key (d/schema conn))
                     :when (or (nil? selector) (= selector (namespace attr)))]
                 {:attribute attr :spec spec})
      "sessions" (let [n (if selector (parse-long selector) (or limit 15))]
                   (->> catalog (remove #(and (:archived? %) (not all)))
                        (sort-by #(or (:activity-at %) 0) >) (take (if (zero? n) Long/MAX_VALUE n))
                        (map view/session-row)))
      (let [summary (view/resolve-session catalog selector)
            thread (d/entity db [:thread/id (:id summary)])
            rows (history db thread (when-not (= cmd "session") opts))]
        (case cmd
          "session" [{:id (:id summary) :summary (dissoc summary :id) :identity (identity-row thread)
                      :rows {:turns (count (children db :turn/thread thread)) :rounds (count rows)
                             :tool-results (count (filter #(d/entid db [:result/call (:db/id %)]) (mapcat :calls rows)))}}]
          "tools" (tool-rows db rows name)
          "rounds" (map round-row rows))))))

(defn -main [input]
  (let [[path args opts] (edn/read-string input)]
    (try
      (with-snapshot path
        (fn [conn]
          (view/print-rows
           (mapv #(view/clip % (or (:arg-chars opts) 400) 0) (evidence conn args opts)) opts)))
      (finally (shutdown-agents)))))
