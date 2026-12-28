(ns my-agent-runner.music
  (:require [babashka.fs :as fs]
            [clojure.string :as str]
            [db.sqlite :as sqlite]
            [jolt.ffi :as ffi])
  (:import [java.io File]
           [java.nio.file InvalidPathException]))

(ffi/defcfn sqlite-open-read-v2 "sqlite3_open_v2" [:string :pointer :int :pointer] :int)

(defn- query-library [app-data-dir sql params]
  (let [path (fs/path app-data-dir "music" "library.sqlite")]
    (if-not (fs/exists? path)
      []
      (ffi/with-arena [arena]
        (let [out (ffi/alloc arena (ffi/sizeof :pointer))
              ;; SQLITE_OPEN_READONLY: the Agent owns all writes and schema setup.
              rc (sqlite-open-read-v2 (str path) out 1 ffi/null)
              db (ffi/read out :pointer)]
          (try
            (when-not (zero? rc)
              (throw (ex-info "Could not open the music library" {:code :music-library})))
            (sqlite/query db sql params)
            (finally (sqlite/close db))))))))

(defn- track-path [app-data-dir relative-path]
  (when (and (string? relative-path)
             (str/ends-with? (str/lower-case relative-path) ".mp3"))
    (try
      (let [data-root (.toPath (.getCanonicalFile (File. (str app-data-dir))))
            root (.resolve data-root "music/tracks")
            relative (fs/path relative-path)]
        (when (and (not (.isAbsolute relative))
                   (not-any? #{".."} (map str (iterator-seq (.iterator relative)))))
          (let [path (.toPath (.getCanonicalFile (.toFile (.resolve root relative))))]
            (when (and (.startsWith path root) (fs/regular-file? path) (fs/readable? path)
                       (str/ends-with? (str/lower-case (str path)) ".mp3"))
              (str path)))))
      (catch InvalidPathException _ nil)
      (catch java.io.IOException _ nil))))

(defn- indexed-tracks [app-data-dir]
  (query-library app-data-dir
                 (str "SELECT CAST(id AS TEXT) AS id, relative_path, title, artist, album FROM tracks "
                      "ORDER BY artist COLLATE NOCASE, album COLLATE NOCASE, title COLLATE NOCASE, id") []))

(defn list-tracks [app-data-dir]
  (mapv (fn [{:keys [relative_path] :as track}]
          (-> (dissoc track :relative_path)
              (assoc :available? (boolean (track-path app-data-dir relative_path)))))
        (indexed-tracks app-data-dir)))

(defn audius-track [{:keys [id title artist]}]
  (when (and (string? id) (re-matches #"audius:[A-Za-z0-9]{1,32}" id))
    {:id id
     :title (when (string? title) title)
     :artist (when (string? artist) artist)
     :stream-url (str "https://api.audius.co/v1/tracks/" (subs id 7) "/stream")}))

(def ^:private stations
  [{:id "radio:swiss-jazz" :title "Radio Swiss Jazz"
    :stream-url "https://stream.srg-ssr.ch/srgssr/rsj/mp3/128"}
   {:id "radio:kexp" :title "KEXP"
    :stream-url "https://kexp.streamguys1.com/kexp160.aac"}])

(defn radio-stations []
  (mapv #(select-keys % [:id :title]) stations))

(defn radio-track [id]
  (some #(when (= id (:id %)) (assoc % :live? true)) stations))

(defn playback-queue [app-data-dir id queue-ids]
  (when-let [ids (and (string? id) (or (nil? queue-ids) (vector? queue-ids))
                     (seq (drop-while #(not= id %) (or queue-ids [id]))))]
    (let [by-id (into {} (map (juxt :id identity)) (indexed-tracks app-data-dir))
          resolve-track (fn [id]
                          (let [{:keys [relative_path] :as track} (get by-id id)]
                            (when-let [path (track-path app-data-dir relative_path)]
                              (assoc (dissoc track :relative_path) :path path))))]
      (when-let [first-track (resolve-track id)]
        (into [first-track] (keep resolve-track) (rest ids))))))
