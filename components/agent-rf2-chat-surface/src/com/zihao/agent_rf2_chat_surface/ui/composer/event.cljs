(ns com.zihao.agent-rf2-chat-surface.ui.composer.event
  "Composer events: the draft, the commands it becomes, and image uploads.

   The draft arrives as one token value from the token input, so no event here
   interprets typing, a trigger character or a popup selection."
  (:require
   [com.zihao.agent-rf2-chat-surface.command :as command]
   [com.zihao.agent-rf2-chat-surface.host.model :as host]
   [com.zihao.agent-rf2-chat-surface.http :as http]
   [com.zihao.agent-rf2-chat-surface.scope :as scope]
   [com.zihao.agent-rf2-chat-surface.ui.annotation.model :as annotation]
   [com.zihao.agent-rf2-chat-surface.ui.composer.model :as model]
   [re-frame.core :as rf]))

(def set-draft-id ::set-draft)
(def checkpoint-draft-id ::checkpoint-draft)
(def submit-requested-id ::submit-requested)
(def submit-succeeded-id ::submit-succeeded)
(def submit-failed-id ::submit-failed)
(def cancel-requested-id ::cancel-requested)
(def cancel-succeeded-id ::cancel-succeeded)
(def cancel-failed-id ::cancel-failed)
(def upload-images-selected-id ::upload-images-selected)
(def upload-images-succeeded-id ::upload-images-succeeded)
(def upload-images-failed-id ::upload-images-failed)
(def remove-attachment-requested-id ::remove-attachment-requested)
(def upload-images-fx-id ::upload-images)
(def delete-upload-fx-id ::delete-upload)

(defn- command-effect
  [db context intent opts]
  (cond-> {:db db}
    intent
    (assoc :fx [[:dispatch [command/execute-id context
                             (assoc opts :intent intent)]]])))

(defn- scoped-result [db context scoped-state]
  (scope/assoc-state db context scoped-state))

(defn- scoped-event [db event]
  (let [[context args] (scope/event-context event)]
    [context args (scope/state db context)]))

(defn- file-base64!
  [file]
  (js/Promise.
   (fn [resolve reject]
     (let [reader (js/FileReader.)]
       (set! (.-onload reader)
             (fn [_]
               (let [data-url (str (.-result reader))
                     comma (.indexOf data-url ",")]
                 (if (neg? comma)
                   (reject (js/Error. "Unable to encode image"))
                   (resolve (.slice data-url (inc comma)))))))
       (set! (.-onerror reader)
             (fn [_]
               (reject (or (.-error reader)
                           (js/Error. "Unable to read image")))))
       (.readAsDataURL reader file)))))

(defn- upload-request
  [file {:keys [url encoding]}]
  (if (= :base64-json encoding)
    (-> (file-base64! file)
        (.then (fn [data-base64]
                 (http/request! {:url url
                                 :method :post
                                 :body {:name (.-name file)
                                        :media-type (.-type file)
                                        :data-base64 data-base64}}))))
    (let [form (js/FormData.)]
      (.append form "file" file)
      (http/request! {:url url :method :post :form form}))))

(defn- upload-image!
  [upload-config file]
  (upload-request file upload-config))

(defn- upload-files!
  [upload-config files]
  (js/Promise.all (clj->js (map #(upload-image! upload-config %) files))))

(rf/reg-fx
 upload-images-fx-id
 (fn [_ {:keys [context thread-id files upload-config]}]
   (let [dispatch (:dispatch (rf/capture-frame))]
     (-> (upload-files! upload-config files)
         (.then
          (fn [results]
            (dispatch [upload-images-succeeded-id context
                       {:thread-id thread-id
                        :attachments (vec (array-seq results))}])))
         (.catch
          (fn [err]
            (dispatch [upload-images-failed-id context
                       {:thread-id thread-id
                        :error (http/error->data err)}])))))))

(rf/reg-fx
 delete-upload-fx-id
 (fn [_ {:keys [upload-id delete-url]}]
   (when (and delete-url (model/blank->nil upload-id))
     (-> (http/request! {:url (str delete-url (js/encodeURIComponent upload-id))
                         :method :delete})
         (.catch (fn [_err] nil))))))

(rf/reg-event
 set-draft-id
 {:doc "Puts a value in the active Thread's input (a host prefill). Boundary snapshots use `checkpoint-draft-id`."}
 (fn [{:keys [db]} event]
   (let [[context [value] state] (scoped-event db event)]
     {:db (scoped-result db context (model/set-draft state value))})))

(rf/reg-event
 checkpoint-draft-id
 {:doc "Stores one input value as a Thread's draft checkpoint: the element is going away, lost focus, paused, or the message was sent."}
 (fn [{:keys [db]} event]
   (let [[context [thread-id value] state] (scoped-event db event)]
     {:db (scoped-result db context (model/checkpoint-draft state thread-id value))})))

(rf/reg-event
 submit-requested-id
 {:doc "Sends the message the input handed over: `{:text ...}` is the element's own text, `:draft` its value for the checkpoint."}
 (fn [{:keys [db]} event]
   (let [[context [submit-options] state] (scoped-event db event)
         thread-id (model/active-thread-id state)
         submit-options (merge submit-options (annotation/pending db context thread-id))
         ;; Read the intent from the state *before* it is marked pending, otherwise the
         ;; model's own double-send guard answers nil. The text cannot disagree with the
         ;; recorded checkpoint: both come from this one payload.
         intent (model/submit-command-intent state submit-options)
         next-state (if intent
                      (model/submit-requested state submit-options)
                      state)]
     (command-effect (scoped-result db context next-state) context intent
                     {:on-success [submit-succeeded-id context]
                      :on-failure [submit-failed-id context]}))))

(rf/reg-event
 submit-succeeded-id
 (fn [{:keys [db]} event]
   (let [[context [{:keys [intent]}] state] (scoped-event db event)]
     {:db (scoped-result db context (model/submit-succeeded state (:thread-id intent)))})))

(rf/reg-event
 submit-failed-id
 (fn [{:keys [db]} event]
   {:db (let [[context [{:keys [intent error]}] state] (scoped-event db event)]
          (scoped-result db context (model/submit-failed state (:thread-id intent) error)))}))

(rf/reg-event
 cancel-requested-id
 (fn [{:keys [db]} event]
   (let [[context _ state] (scoped-event db event)]
     (command-effect (scoped-result db context (model/cancel-requested state)) context
                     (model/cancel-command-intent state)
                     {:on-success [cancel-succeeded-id context]
                      :on-failure [cancel-failed-id context]}))))

(rf/reg-event
 cancel-succeeded-id
 (fn [{:keys [db]} event]
   {:db (let [[context [{:keys [intent]}] state] (scoped-event db event)]
          (scoped-result db context (model/cancel-succeeded state (:thread-id intent))))}))

(rf/reg-event
 cancel-failed-id
 (fn [{:keys [db]} event]
   {:db (let [[context [{:keys [intent error]}] state] (scoped-event db event)]
          (scoped-result db context (model/cancel-failed state (:thread-id intent) error)))}))

(rf/reg-event
 upload-images-selected-id
 (fn [{:keys [db]} event]
   (let [[context [{:keys [files]}] state] (scoped-event db event)
         files (vec (or files []))
         thread-id (model/active-thread-id state)
         upload-config (host/image-upload db (:root-path context))]
     (if (and (seq files) (:url upload-config) (model/can-upload? state))
       {:db (scoped-result db context (model/upload-requested state))
        :fx [[upload-images-fx-id {:context context
                                   :thread-id thread-id
                                   :files files
                                   :upload-config upload-config}]]}
       {:db db}))))

(rf/reg-event
 upload-images-succeeded-id
 (fn [{:keys [db]} event]
   {:db (let [[context [{:keys [thread-id attachments]}] state] (scoped-event db event)]
          (scoped-result db context (model/upload-succeeded state thread-id attachments)))}))

(rf/reg-event
 upload-images-failed-id
 (fn [{:keys [db]} event]
   {:db (let [[context [{:keys [thread-id error]}] state] (scoped-event db event)]
          (scoped-result db context (model/upload-failed state thread-id error)))}))

(rf/reg-event
 remove-attachment-requested-id
 (fn [{:keys [db]} event]
   (let [[context [upload-id] state] (scoped-event db event)
         delete-url (get-in (host/image-upload db (:root-path context)) [:delete-url])]
     (cond-> {:db (scoped-result db context (model/remove-attachment state upload-id))}
       (and delete-url (model/blank->nil upload-id))
       (assoc :fx [[delete-upload-fx-id {:upload-id upload-id :delete-url delete-url}]])))))
