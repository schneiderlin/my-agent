(ns com.zihao.my-agent-missionary.granite-rehearsal
  "Manual only: clojure -M:test -m com.zihao.my-agent-missionary.granite-rehearsal MODEL_DIR VENV_PYTHON"
  (:require [clojure.data.json :as json]
            [clojure.java.io :as io]
            [com.zihao.my-agent-missionary.candidate :as candidate]
            [com.zihao.my-agent-missionary.embedding-worker :as worker]
            [com.zihao.my-agent-missionary.semantic-search :as semantic]
            [datalevin.core :as d])
  (:import [java.nio.file Files]
           [java.security KeyPairGenerator MessageDigest Signature]
           [java.util Base64 HexFormat]))

(def corpus
  ["数据库恢复前必须核对备份文件的校验和。" "Open recursion passes the recursive call as a function argument."
   "如何在手机上重置登录密码？" "A cancelled tool call must not invent a successful result."
   "夜间列车从上海开往北京。" "A solar eclipse occurs when the Moon passes between the Sun and Earth."
   "反向代理缓存静态文件。" "The compiler rejects an unknown type."
   "咖啡豆需要避光密封保存。" "The violinist rehearses a sonata every morning."
   "苹果树在春天开花。" "Spaced repetition improves long-term retention."])

(def cases
  [[:literal 0 "备份文件的校验和"] [:literal 1 "open recursion"] [:literal 2 "重置登录密码"]
   [:translation 0 "Verify backup checksums before restoring the database."]
   [:translation 1 "开放递归把递归调用作为函数参数传入。"]
   [:translation 3 "取消工具调用后不能伪造成功的结果。"]
   [:translation 4 "The overnight train travels from Shanghai to Beijing."]
   [:translation 5 "当月球位于太阳和地球之间时，就会发生日食。"]
   [:paraphrase 2 "忘了账号口令，怎样用移动设备修改？"]
   [:paraphrase 8 "怎样防止烘焙好的咖啡接触空气和阳光？"]
   [:paraphrase 11 "Studying at increasing intervals helps you remember things longer."]
   [:negative nil "珊瑚礁为什么会白化？"] [:negative nil "How to repair a leaking kitchen faucet?"]
   [:negative nil "北极熊的栖息地"]])

(defn- signed-worker [dir python]
  (let [keys (.generateKeyPair (doto (KeyPairGenerator/getInstance "RSA") (.initialize 3072)))
        b64 #(.encodeToString (Base64/getEncoder) %)
        sign (fn [^bytes bytes] (b64 (.sign (doto (Signature/getInstance "SHA256withRSA")
                                                (.initSign (.getPrivate keys)) (.update bytes)))))
        script (Files/readAllBytes (.toPath (io/file "embedding_worker.py")))
        host {:mode :local :confirmed? true :source "https://isolated.invalid/manifest.json"
              :version "1.0.0" :platform "macos" :arch "arm64" :public-key (.getPublic keys)
              :directory dir :python python}
        item {:protocol 1 :version "1.0.0" :signature (sign script) :size (alength script)
              :sha256 (.formatHex (HexFormat/of) (.digest (MessageDigest/getInstance "SHA-256") script))}
        manifest {:product "my-agent-desktop" :channel "stable" :source (:source host)
                  :expires (+ (quot (System/currentTimeMillis) 1000) 3600)
                  :releases [(assoc (select-keys host [:version :platform :arch]) :yanked false :embedding item)]}
        envelope (fn [m] (let [body (.getBytes (json/write-str m) "UTF-8")]
                           {:body (b64 body) :signature (sign body)}))
        valid (envelope manifest)]
    (doseq [[h m code] [[(assoc host :mode :remote) valid script]
                        [(assoc host :confirmed? false) valid script]
                        [(assoc host :version "2.0.0") valid script]
                        [host (assoc valid :signature (:signature item)) script]
                        [host (envelope (assoc manifest :expires 0)) script]
                        [host (envelope (assoc-in manifest [:releases 0 :yanked] true)) script]
                        [host (envelope (assoc-in manifest [:releases 0 :embedding :protocol] 2)) script]
                        [host (envelope (assoc-in manifest [:releases 0 :embedding :signature] (:signature valid))) script]
                        [host valid (doto (aclone script) (aset-byte 0 (byte 0)))]]]
      (assert (try (let [e (worker/open! h m code)] ((:stop! e)) false)
                   (catch clojure.lang.ExceptionInfo _ true))))
    (println :rejected 9)
    (worker/open! host valid script)))

(defn -main [dir python]
  (let [root (.toFile (Files/createTempDirectory (.toPath (io/file dir)) "synthetic-"
                                                (make-array java.nio.file.attribute.FileAttribute 0)))
        start (System/nanoTime)
        encoder (signed-worker dir python)
        tokens (:token-count encoder)]
    (try
      (println :startup-ms (/ (- (System/nanoTime) start) 1e6))
      (println :history-paused? ((:paused? encoder)))
      (let [text (str "# 文档\n" (apply str (repeat 120 "💡备份文件。恢复前检查哈希值。\n")))
            spans (semantic/chunks text tokens nil true)
            lengths (mapv (fn [[a b pre]] (tokens (str pre (subs text a b)))) spans)]
        (assert (= text (apply str (map (fn [[a b]] (subs text a b)) spans))))
        (assert (and (> (count spans) 1) (every? #(<= 1 % 384) lengths)))
        (println :tokens lengths))
      (doseq [settings [{} {:minimum-score -1.0 :score-gap 2.0}]]
        (let [{:keys [conn shutdown! search backfill! remove-encoder!]}
              (candidate/open! {:target root :encoder (merge (dissoc encoder :stop!) settings)})]
          (try
            (when (empty? settings)
              (d/transact! conn
                (into [{:db/id "u" :user/id "demo" :user/active? true}]
                      (mapcat (fn [i body]
                                (let [thread (str "t" i) turn (str "turn" i) round (str "r" i)
                                      t {:db/id thread :thread/id (str i) :thread/owner "u" :thread/kind :personal}]
                                  (if (even? i) [(assoc t :thread/title body)]
                                    [t {:db/id turn :turn/thread thread :turn/number 0}
                                     {:db/id round :round/turn turn :round/number 0}
                                     {:message/id (str "m" i) :message/thread thread :message/position 0
                                      :message/turn turn :message/round round :message/role :assistant :message/content body}])))
                              (range) corpus)))
              (assert (= (count corpus) (time (backfill! "demo" 16)))))
            (println :settings settings)
            (let [times (for [[kind expected query] cases]
                          (let [t (System/nanoTime)
                                opts {:mode :tab :query query :limit 10}
                                {:keys [coverage rows revision]} (search "demo" opts)
                                ms (/ (- (System/nanoTime) t) 1e6)
                                rank (.indexOf (mapv :id rows) (str expected))]
                            (assert (= {:total 12 :ready 12} coverage))
                            (when (empty? settings)
                              (assert (if expected (zero? rank) (empty? rows)))
                              (when (and expected (odd? expected) (not= kind :literal))
                                (let [locate (select-keys (first rows) [:id :message])
                                      p (:preview (search "demo" (assoc opts :revision revision :locate locate)))]
                                  (assert (and (:semantic (first rows)) (:row p) (= (corpus expected) (:text p))
                                               (empty? (:ranges p)))))))
                            (println kind expected :rank (when (>= rank 0) (inc rank)) :top (:id (first rows))
                                     :score (:score (first rows)) :ms ms)
                            ms))]
              (println :max-ms (apply max times)))
            (when (seq settings)
              (d/transact! conn (mapv (fn [i] {:thread/id (str "extra-" i) :thread/owner [:user/id "demo"]
                                               :thread/kind :personal :thread/title (str "合成索引条目 " i)}) (range 1000)))
              (dotimes [_ 3]
                (println :partial (time (:coverage (search "demo" {:mode :tab :query "open recursion"})))))
              ((:stop! encoder))
              (assert (= ["1"] (mapv :id (:rows (search "demo" {:mode :tab :query "open recursion"})))))
              (remove-encoder!)
              (assert (empty? (d/datoms @conn :ave :chunk/generation)))
              (assert (= "1" (get-in (search "demo" {:mode :tab :query "open recursion"}) [:rows 0 :id]))))
            (finally (shutdown!)))))
      (finally ((:stop! encoder)) (doseq [f (reverse (file-seq root))] (io/delete-file f)) (shutdown-agents)))))
