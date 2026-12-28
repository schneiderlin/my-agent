(ns com.zihao.my-agent-runner-state.model
  "The Runner's own state: where it starts, and every transition one host event
   makes to it.

   This is the write half of one model two UIs read, so it is pure: no socket, no
   file, no clock, no operating-system call. A caller holds the state, asks for
   the next one, and decides what to do with it; `desktop` is that caller on the
   native side, and the transitions are the same ones the bundled Runner UI and
   the Server-delivered Current Machine UI are describing when they render.

   The reader half lives in `interface`: the enums a UI may show, `normalize-state`
   for a state that crossed the native ABI as JSON, and one selector per thing a
   screen shows."
  (:require [clojure.string :as str]))

(def ^:private web-diagnostic-keys
  [:provider :outcome :action :error-name :line :app-children :visibility])

(defn- safe-diagnostic-string [value]
  (when (and (string? value)
             (<= (count value) 128)
             (re-matches #"[A-Za-z0-9._:$-]+" value))
    value))

(defn web-diagnostic
  "Keeps only bounded, non-secret browser diagnostic metadata for the local log."
  [payload]
  (cond->
   (reduce (fn [diagnostic key]
             (let [value (get payload key)]
               (cond
                 (safe-diagnostic-string value) (assoc diagnostic key value)
                 (or (number? value) (boolean? value)) (assoc diagnostic key value)
                 :else diagnostic)))
           {}
           web-diagnostic-keys)
    (safe-diagnostic-string (:event payload))
    (assoc :kind (:event payload))))

(defn directory-models
  [paths available?]
  (mapv (fn [path]
          (let [normalized (str/replace path #"[/\\]+$" "")
                available (boolean (available? normalized))
                segments (str/split normalized #"[/\\]")]
            (cond-> {:id normalized
                     :name (or (last segments) normalized)
                     :path normalized
                     :available? available}
              (not available) (assoc :detail "This folder is no longer available"))))
        paths))

(defn initial-state
  [{:keys [device-name platform version directories server diagnostic-logging
           notifications-enabled? notification-permission]
    :or {platform :macos diagnostic-logging :standard
         notifications-enabled? false notification-permission :unavailable}}]
  {:device-name device-name
   :platform platform
   :version version
   :page :overview
   :connection :connecting
   :last-connected "Starting"
   :authorization {:status :ready}
   :account {:status :unknown}
   :settings {:server-url server
              :diagnostic-logging diagnostic-logging
              :notifications-enabled? (true? notifications-enabled?)
              :notification-permission notification-permission
              :status :ready}
   :update {:status :idle}
   :directories (vec directories)})

(defn show-page
  [state page]
  (assoc state :page (if (= page :settings) :settings :overview)))

(defn settings-saving
  [state]
  (assoc-in state [:settings :status] :saving))

(defn settings-saved
  [state server]
  (update state :settings #(-> (or % {})
                               (assoc :server-url server :status :saved)
                               (dissoc :message))))

(defn diagnostic-logging-selected
  [state mode]
  (assoc-in state [:settings :diagnostic-logging] mode))

(defn update-checking
  [state]
  (assoc state :update {:status :checking}))

(defn update-result
  "Fold one release-channel decision into UI state. The check already reduced the
   manifest to these fields, so nothing wider can reach the UI contract."
  [state {:keys [status code version download-url notes-url received size]}]
  (assoc state :update (cond-> {:status status}
                         code (assoc :code code)
                         version (assoc :version version)
                         download-url (assoc :download-url download-url)
                         notes-url (assoc :notes-url notes-url)
                         (and (integer? size) (pos? size)) (assoc :size size)
                         (and (integer? received) (pos? received))
                         (assoc :received received))))

(defn update-downloading
  "A transfer has started for the offered build."
  [state {:keys [version size]}]
  (assoc state :update (cond-> {:status :downloading :received 0}
                         version (assoc :version version)
                         size (assoc :size size))))

(defn update-progress
  "Bytes on disk for the running transfer, with the host's own remaining-time
   estimate. A progress report never invents a version or size."
  [state {:keys [received total eta-ms]}]
  (update state :update
          (fn [update]
            (cond-> (or update {:status :downloading})
              (integer? received) (assoc :received received)
              (and (integer? total) (pos? total)) (assoc :size total)
              (integer? eta-ms) (assoc :eta-ms eta-ms)))))

(defn update-downloaded
  "The transfer finished and the payload verified."
  [state {:keys [version size]}]
  (assoc state :update (cond-> {:status :downloaded}
                         version (assoc :version version)
                         size (assoc :size size :received size))))

(defn update-installing
  "The helper has the payload and this process is about to quit."
  [state {:keys [version]}]
  (assoc state :update (cond-> {:status :installing}
                         version (assoc :version version))))

(defn notification-settings
  [state enabled? permission]
  (update state :settings assoc
          :notifications-enabled? (true? enabled?)
          :notification-permission permission))

(defn notification-request
  "Validates and bounds the untrusted Web payload before it crosses the native ABI."
  [{:keys [thread-id event-seq title body]}]
  (when (and (string? thread-id)
             (not (str/blank? thread-id))
             (<= (count thread-id) 256)
             (integer? event-seq)
             (not (neg? event-seq))
             (string? title)
             (not (str/blank? title)))
    {:thread-id thread-id
     :identifier (str thread-id ":" event-seq)
     :title (subs title 0 (min 160 (count title)))
     :body (let [body (if (string? body) body "")]
             (subs body 0 (min 512 (count body))))}))

(defn notification-toggle-plan
  "How one notification-preference change reaches this host's permission state.

   `:save` is the preference to persist, `:ask` re-reads the operating-system
   state (macOS also prompts there), `:await-answer` leaves the choice to that
   prompt's callback, and `:open-settings` sends the user to the host's page.
   Turning the preference off never touches operating-system permission, and a
   denied system permission can never be stored as enabled."
  [desktop-platform permission enabled?]
  (if-not (true? enabled?)
    {:save false}
    (case permission
      :granted {:save true}
      :not-determined (if (= :windows desktop-platform)
                        {:save true :ask true}
                        {:ask true :await-answer true})
      :denied {:save false :open-settings true}
      {:save false})))

(defn settings-error
  [state message]
  (assoc state :settings (assoc (:settings state)
                                :status :error
                                :message message)))

(defn account-loaded
  [state account]
  (assoc state :account {:status :ready
                        :user-id (:user_id account)
                        :identity-type (:identity_type account)
                        :identity-value (:identity_value account)}))

(defn account-switching
  [state]
  (assoc state :account (assoc (:account state) :status :switching)))

(defn account-sign-out-confirmation
  [state confirming?]
  (assoc state :account (assoc (:account state)
                               :status (if confirming? :confirming-sign-out :ready))))

(defn account-signing-out
  [state]
  (assoc state :account (assoc (:account state) :status :signing-out)))

(defn account-error
  [state message]
  (assoc state :account (assoc (:account state) :status :error :message message)))

(defn account-signed-out
  [state]
  (-> state
      (assoc :account {:status :signed-out}
             :connection :authorization-required
             :last-connected "Authorization needed"
             :authorization {:status :ready})
      (dissoc :sign-in)))

(defn server-selected
  [state server]
  (-> state
      (assoc :connection :connecting
             :last-connected "Connecting"
             :authorization {:status :ready}
             ;; A release decision names URLs on one origin, so it does not
             ;; survive a switch to another Server.
             :update {:status :idle})
      (dissoc :notice :sign-in)
      (settings-saved server)))

(defn sign-in-starting
  [state message]
  (assoc state :sign-in {:status :starting :message message}))

(defn sign-in-waiting
  [state {:keys [user_code verification_uri expires_in]} message]
  (assoc state :sign-in {:status :waiting
                         :message message
                         :user-code user_code
                         :verification-uri verification_uri
                         :expires-in expires_in}))

(defn sign-in-message
  ([state status message]
   (sign-in-message state status message false))
  ([state status message error?]
   (update state :sign-in
           #(cond-> (assoc (dissoc (or % {}) :error?)
                           :status status
                           :message message)
              error? (assoc :error? true)))))

(defn sign-in-finished
  ([state status]
   (sign-in-finished state status nil))
  ([state status message]
   (assoc state :sign-in (cond-> {:status status}
                           message (assoc :message message)))))

(defn connection-state
  [state connection]
  (cond-> (assoc state
                 :connection connection
                 :last-connected (case connection
                                   :connected :just-now
                                   :connecting "Connecting"
                                   :reconnecting "Reconnecting"
                                   :authorization-required "Authorization needed"
                                   :upgrade-required "Update required"
                                   "Offline"))
    (= connection :reconnecting)
    (assoc :notice {:kind :network
                    :title "Connection interrupted"
                    :detail "My Agent Runner is reconnecting automatically."})

    (= connection :connected)
    (dissoc :notice)

    (= connection :authorization-required)
    (assoc :authorization {:status :ready})

    (= connection :upgrade-required)
    (assoc :notice {:kind :upgrade
                    :title "Runner update required"
                    :detail "Update My Agent Runner before this computer can reconnect."})))

(defn startup-failed
  [state diagnostic]
  (-> state
      (assoc :connection :offline
             :last-connected "Startup needs attention"
             :startup-error (select-keys diagnostic
                                         [:code :kind :title :detail :stage
                                          :diagnostic-id]))
      (dissoc :notice)))

(defn startup-retrying
  [state]
  (-> state
      (assoc :connection :connecting
             :last-connected "Trying again")
      (dissoc :startup-error :notice)))

(defn authorization-waiting
  [state {:keys [user_code verification_uri expires_in]}]
  (assoc state
         :connection :connecting
         :last-connected "Waiting for approval"
         :authorization {:status :waiting
                         :user-code user_code
                         :verification-uri verification_uri
                         :expires-in (str expires_in " seconds")}))

(defn authorization-denied
  [state]
  (assoc state
         :connection :authorization-required
         :last-connected "Authorization needed"
         :authorization {:status :denied}))

(defn authorized
  [state]
  (assoc state
         :connection :connecting
         :last-connected "Connecting"
         :authorization {:status :ready}))
