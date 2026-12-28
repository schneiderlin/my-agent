(ns com.zihao.my-agent-missionary.items.model
  (:require [clojure.string :as str]))

(defn check [ok status code]
  (when-not ok (throw (ex-info (name code) {:status status :code code}))))

(defn valid! [ok] (check ok 422 :invalid_item))

(defn text [s limit]
  (valid! (and (string? s) (not (str/blank? s)) (<= (count s) limit)))
  (str/trim s))

(defn- strings [xs n limit]
  (valid! (and (vector? xs) (<= (count xs) n)))
  (let [values (mapv #(text % limit) xs)]
    (valid! (= (count values) (count (distinct values))))
    values))

(defn- content [{:keys [title description labels]}]
  (valid! (and (string? description) (<= (count description) 65536)))
  {:title (text title 240) :description description :labels (strings labels 32 64)})

(defn- same-version! [record version]
  (check (= version (:version record)) 409 :item_conflict))

(defn- external-url? [url]
  (try
    (let [uri (java.net.URI. url)]
      (and (#{"https" "http"} (.getScheme uri)) (.getHost uri) (nil? (.getUserInfo uri))))
    (catch java.net.URISyntaxException _ false)))

(defn change
  "Return a header patch, the new activity and, for edits, a replacement for the original entry."
  [item original {:keys [op body version choices recommended kind target] :as command}]
  (case op
    "create" {:header (merge {:status "open" :version 1 :links []} (content command))}
    "edit" (do (same-version! item version)
               (let [fields (content command)]
                 {:header (assoc fields :version (inc version))
                  :event {:previous (select-keys item (keys fields)) :current fields}}))
    ("close" "reopen")
    (let [closing? (= op "close")]
      (check (= (:status item) (if closing? "open" "closed")) 409 :item_conflict)
      {:header {:status (if closing? "closed" "open")}})
    ("link" "unlink")
    (let [link {:kind kind :target (text target 2048)}
          links (:links item)]
      (valid! (case kind
                "url" (external-url? (:target link))
                "item" (not= (:id item) (:target link))
                "thread" true
                false))
      (check (= (= op "unlink") (boolean (some #{link} links))) 409 :item_conflict)
      {:header {:links (if (= op "link") (conj links link) (filterv #(not= link %) links))}
       :event {:link link}})
    "comment" {:event {:body (text body 32768) :version 1}}
    "edit-comment"
    (do (valid! (= "comment" (:op original)))
        (same-version! original version)
        (let [value (text body 32768)]
          {:replacement (assoc original :body value :version (inc version))
           :event {:ref (:id original) :previous (:body original) :current value}}))
    "ask"
    (do (check (= "open" (:status item)) 409 :item_closed)
        (let [options (strings (or choices []) 16 512)]
          (valid! (or (nil? recommended) (some #{recommended} options)))
          {:event {:body (text body 8192) :choices options :recommended recommended :state "pending"}}))
    ("answer" "cancel")
    (do (valid! (= "ask" (:op original)))
        (check (= "pending" (:state original)) 409 :question_resolved)
        {:replacement (assoc original :state (if (= op "answer") "answered" "cancelled"))
         :event (cond-> {:ref (:id original) :question (:body original)}
                  (= op "answer") (assoc :body (text body 8192)))})
    (valid! false)))
