(ns my-agent-runner.directories
  "Local directory choices, not Thread bindings or filesystem permissions."
  (:require [babashka.fs :as fs]
            [clojure.edn :as edn]
            [my-agent-runner.locks :as locks]))

(defn open-config [path]
  {:path (str (fs/absolutize path)) :monitor (Object.)})

(defn- read-list [path]
  (if (fs/exists? path)
    (let [value (edn/read-string (slurp path))]
      (when-not (and (vector? value) (every? string? value))
        (throw (ex-info "Invalid Runner directory configuration" {})))
      value)
    []))

(defn directories [{:keys [path monitor]}]
  (locking monitor (read-list path)))

(defn- update-list! [{:keys [path monitor]} f]
  (locking monitor
    (let [lock (locks/acquire! (str path ".lock") true)]
      (try
        (let [before (read-list path)
              after (f before)]
          (when-not (= before after)
            (let [parent (fs/parent path)]
              (fs/create-dirs parent)
              (let [temp (fs/create-temp-file {:dir parent :prefix ".directories-"})]
                (try
                  (spit (str temp) (pr-str after))
                  (fs/move temp path {:replace-existing true :atomic-move true})
                  (finally (fs/delete-if-exists temp))))))
          after)
        (finally (locks/release! lock))))))

(defn add! [config directory]
  (let [path (str (fs/normalize (fs/absolutize directory)))]
    (when-not (fs/directory? path)
      (throw (ex-info "Directory does not exist" {:path path})))
    (update-list! config #(if (some #{path} %) % (conj % path)))))

(defn remove! [config directory]
  (let [path (str (fs/normalize (fs/absolutize directory)))]
    (update-list! config #(vec (remove #{path} %)))))
