(ns my-agent-runner.music-test
  (:require [babashka.fs :as fs]
            [clojure.test :refer [deftest is]]
            [db.sqlite :as sqlite]
            [my-agent-runner.music :as music]))

(deftest audius-stream-is-resolved-from-the-track-id
  (is (= {:id "audius:z4A9" :title "Paper Sun" :artist "Beatrice"
          :stream-url "https://api.audius.co/v1/tracks/z4A9/stream"}
         (music/audius-track {:id "audius:z4A9" :title "Paper Sun" :artist "Beatrice"
                              :stream-url "https://other.example/music.mp3" :path "/tmp/audio.mp3"})))
  (doseq [id ["41" "audius:abc/../42" "audius:abc?preview=true"]]
    (is (nil? (music/audius-track {:id id})))))

(deftest radio-stations-are-ordered-and-played-by-id
  (let [catalog (music/radio-stations)]
    (is (= ["radio:swiss-jazz" "radio:kexp"] (mapv :id catalog)))
    (doseq [station catalog]
      (let [track (music/radio-track (:id station))]
        (is (= station (select-keys track [:id :title])))
        (is (and (:live? track) (re-matches #"https://.+" (:stream-url track)))))))
  (is (nil? (music/radio-track "https://other.example/stream"))))

(deftest the-index-lists-tracks-but-only-resolves-local-mp3s
  (let [root (fs/create-temp-dir {:prefix "runner-music-"})
        local (fs/path root "music/tracks/专辑/Track.MP3")
        next-track (fs/path root "music/tracks/next.mp3")
        earlier (fs/path root "music/tracks/earlier.mp3")
        unindexed (fs/path root "music/tracks/unindexed.mp3")
        outside (fs/path root "music/other.mp3")
        outside-link (fs/path root "music/tracks/alias.mp3")
        index (fs/path root "music/library.sqlite")]
    (try
      (is (empty? (music/list-tracks (str root))))
      (is (not (fs/exists? index)) "A reader must not initialize the Agent's index")
      (fs/create-dirs (fs/parent local))
      (doseq [file [local next-track earlier unindexed outside]] (spit (str file) "Path-only fixture"))
      (fs/create-sym-link outside-link outside)
      (let [db (sqlite/open (str index))]
        (try
          (sqlite/query db (str "CREATE TABLE tracks (id INTEGER PRIMARY KEY, relative_path TEXT NOT NULL UNIQUE, "
                                "title TEXT NOT NULL, artist TEXT, album TEXT)") [])
          (doseq [[id path title] [[41 "专辑/Track.MP3" "曲目"]
                                   [42 "missing.mp3" "Missing"]
                                   [43 "alias.mp3" "Outside symlink"]
                                   [44 "../other.mp3" "Outside relative path"]
                                   [45 (str local) "Absolute path"]
                                   [46 "next.mp3" "Next"]
                                   [47 "earlier.mp3" "Earlier"]]]
            (sqlite/query db "INSERT INTO tracks VALUES (?, ?, ?, 'Artist', 'Album')" [id path title]))
          (finally (sqlite/close db))))
      (let [tracks (into {} (map (juxt :id identity)) (music/list-tracks (str root)))]
        (is (= #{"41" "42" "43" "44" "45" "46" "47"} (set (keys tracks))))
        (is (= {:id "41" :title "曲目" :artist "Artist" :album "Album" :available? true}
               (get tracks "41")))
        (let [queue (music/playback-queue (str root) "41" ["47" "41" "42" "43" "46" "45"])]
          (is (= ["41" "46"] (mapv :id queue)) "Start at the selected track and skip unavailable successors")
          (is (= (.getCanonicalPath (.toFile local)) (:path (first queue)))))
        (is (= ["41" "46" "47"] (mapv :id (music/playback-queue (str root) "41" ["41" "46" "47"])))
            "Use the requested order, not the SQLite sort order")
        (is (= ["41"] (mapv :id (music/playback-queue (str root) "41" nil))) "Older clients send no queue")
        (is (nil? (music/playback-queue (str root) "41" ["46"])))
        (doseq [id ["42" "43" "44" "45"]]
          (is (false? (:available? (get tracks id))))
          (is (nil? (music/playback-queue (str root) id [id "46"]))))
        (fs/delete local)
        (is (nil? (music/playback-queue (str root) "41" nil)) "Recheck when playback is requested"))
      (finally (fs/delete-tree root)))))
