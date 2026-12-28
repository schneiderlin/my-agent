(ns com.zihao.my-agent-web.rf2.ui.plugins.model
  (:require [clojure.string :as str]
            [com.zihao.agent-rf2-chat-surface.interface :as chat-surface]
            [com.zihao.my-agent-web.rf2.ui.native-host.model :as native-host]
            [com.zihao.my-agent-web.rf2.ui.runner-picker.model :as picker]))

(def path [:ui :plugins])

(defn available? [db]
  (and (= :authenticated (get-in db [:server-session :status]))
       (chat-surface/capability? db :runner-plugins)))

(defn runners [db]
  (->> (chat-surface/session-data db chat-surface/runner-catalogue-key)
       :runners vals (sort-by (juxt :display-name :id)) vec))

(defn default-runner [db]
  (let [choices (runners db)
        sessions (:sessions (chat-surface/session-data db chat-surface/session-index-key))
        id (or (native-host/local-runner-id db)
               (get-in sessions [(:active-thread-id db) :runner-id])
               (when (= 1 (count choices)) (:id (first choices))))]
    (picker/selected-runner choices id)))

(def ^:private official-copy
  {"countdown" [:plugins/countdown :plugins/countdown-description]
   "docx" [:plugins/docx :plugins/docx-description]
   "pdf" [:plugins/pdf :plugins/pdf-description]
   "ocr" [:plugins/ocr :plugins/ocr-description]
   "document-convert" [:plugins/document-convert :plugins/document-convert-description]
   "document-compare" [:plugins/document-compare :plugins/document-compare-description]})

(defn search-plugins [t plugins query]
  (let [q (str/lower-case (str/trim (or query "")))]
    (into []
          (keep (fn [{:keys [id name description] :as plugin}]
                  (let [row (if-let [[title-key description-key] (official-copy id)]
                              (assoc plugin :name (t title-key) :description (t description-key))
                              plugin)]
                    (when (or (str/blank? q)
                              (some #(str/includes? (str/lower-case (str %)) q)
                                    [id (:name row) (:description row) name description]))
                      row))))
          plugins)))

(defn runner-state [runner status]
  (cond
    (nil? runner) :choose-runner
    (not (:online? runner)) :offline
    :else (or (:status status) :loading)))

(defn install-state [runner status {:keys [id version packages]}]
  (let [installed (get (:installed status) id)]
    (cond
      (= id (:installing status)) :installing
      (= version installed) :installed
      installed :different-version
      (not= :ready (runner-state runner status)) :unavailable
      (not-any? #(= [(:os status) (:arch status)] [(:os %) (:arch %)]) packages) :unsupported
      (:installing status) :unavailable
      :else :install)))
