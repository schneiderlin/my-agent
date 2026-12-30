(ns com.zihao.my-agent-missionary.chatgpt-auth.loopback
  (:require [clojure.string :as str])
  (:import [java.io BufferedInputStream]
           [java.net InetAddress ServerSocket Socket URLDecoder]
           [java.nio.charset StandardCharsets]))

(defn open! [] (ServerSocket. 0 8 (InetAddress/getByName "127.0.0.1")))

(defn redirect [^ServerSocket server]
  (str "http://127.0.0.1:" (.getLocalPort server) "/auth/callback"))

(defn- query-params [query]
  (reduce (fn [params pair]
            (let [[k v] (map #(URLDecoder/decode ^String % StandardCharsets/UTF_8)
                             (str/split pair #"=" 2))]
              (if (or (nil? v) (contains? params k)) (reduced nil) (assoc params k v))))
          {} (str/split query #"&")))

(defn- callback [^Socket socket port]
  ;; Bound both header size and read time, including slow partial requests.
  (.setSoTimeout socket 2000)
  (let [in (BufferedInputStream. (.getInputStream socket))
        deadline (+ (System/nanoTime) 2000000000)
        buf (StringBuilder.)]
    (loop []
      (when (and (< (.length buf) 32768) (< (System/nanoTime) deadline))
        (let [b (.read in)]
          (when-not (= -1 b)
            (.append buf (char b))
            (if (and (= 10 b) (str/ends-with? (str buf) "\r\n\r\n"))
              (let [[line & headers] (str/split (str buf) #"\r\n")
                    hosts (filter #(re-find #"(?i)^host:" %) headers)
                    [_ query] (re-matches #"GET /auth/callback\?(\S+) HTTP/1\.[01]" line)]
                (when (and query (= [(str "host: 127.0.0.1:" port)] (map str/lower-case hosts)))
                  (query-params query)))
              (recur))))))))

(defn- respond! [^Socket socket ok?]
  (let [body (if ok? "Return to My Agent Desktop." "Invalid or expired callback.")
        response (str "HTTP/1.1 " (if ok? "200 OK" "400 Bad Request") "\r\n"
                      "Content-Type: text/plain\r\nCache-Control: no-store\r\nReferrer-Policy: no-referrer\r\n"
                      "Connection: close\r\nContent-Length: " (count body) "\r\n\r\n" body)]
    (.write (.getOutputStream socket) (.getBytes response StandardCharsets/US_ASCII))))

(defn listen! [^ServerSocket server state finish!]
  (Thread/startVirtualThread
   (fn []
     (with-open [listener server]
       (let [deadline (+ (System/nanoTime) (.toNanos (java.time.Duration/ofMinutes 15)))]
         (try
           (loop []
             (let [remaining (- deadline (System/nanoTime))]
               (if (pos? remaining)
                 (do
                   (.setSoTimeout listener (max 1 (quot remaining 1000000)))
                   (when-not
                    (with-open [socket (.accept listener)]
                      (let [params (try (callback socket (.getLocalPort listener)) (catch Exception _ nil))
                            accepted? (and (< (System/nanoTime) deadline) (= state (get params "state")))]
                        (when accepted? (finish! params))
                        (try (respond! socket accepted?) (catch Exception _ nil))
                        accepted?))
                     (recur)))
                 (finish! nil))))
           (catch Exception _ (finish! nil))))))))
