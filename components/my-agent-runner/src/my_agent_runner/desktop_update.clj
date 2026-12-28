(ns my-agent-runner.desktop-update
  "Desktop trusts only its installed release channel, never a connected Server."
  (:require [babashka.fs :as fs]
            [clojure.data.json :as json]
            [clojure.string :as str]
            [my-agent-runner.platform :as platform]
            [my-agent-runner.update-check :as check]
            [my-agent-runner.update-download :as download]
            [my-agent-runner.version :as version]))

(defn channel [resources data-dir]
  (let [config (fs/path resources "desktop-channel.json")
        script (if platform/windows? (fs/path resources "desktop-update.ps1")
                   (fs/path (fs/parent resources) "MacOS/desktop-update"))]
    (when (and (fs/regular-file? script) (fs/regular-file? config))
      (try
        (let [settings (json/read-str (str/replace-first (slurp (str config)) #"^\uFEFF" "") :key-fn keyword)]
          (when (and (true? (:enabled settings)) (= version/version (:version settings)))
            {:script script :cache {:desktop-data-dir (fs/normalize (fs/absolutize data-dir))}}))
        (catch Exception _ nil)))))

(defn- verified? [payload offer]
  (:ok? (download/verify (assoc (select-keys offer [:sha256 :size]) :path payload))))

(defn check! [{:keys [script cache]}]
  (let [offer (check/check-desktop! script version/version)]
    (if-not (= :available (:status offer))
      offer
      (let [v (:version offer)]
        (if (verified? (download/payload-path cache v) offer)
          (assoc offer :status :downloaded)
          (merge offer (download/resumable cache v)))))))

(defn approved-payload! [{:keys [script cache]} offer]
  ;; Re-fetch after the user requests installation. Neither cached metadata
  ;; nor a previous check authorizes a withdrawn or replaced ZIP.
  (let [current (check/check-desktop! script version/version)
        fields [:version :size :sha256 :download-url]]
    (when-not (and (= :available (:status current))
                   (= (select-keys current fields) (select-keys offer fields)))
      (throw (ex-info "Update no longer offered" {:code :unverified})))
    (let [payload (download/payload-path cache (:version current))]
      (when-not (verified? payload current)
        (throw (ex-info "Desktop update changed" {:code :checksum})))
      payload)))
