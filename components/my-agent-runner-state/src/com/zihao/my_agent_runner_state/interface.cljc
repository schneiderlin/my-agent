(ns com.zihao.my-agent-runner-state.interface
  "Public API for the My Agent Runner state contract, shared by the bundled Runner
  UI and the Server-delivered Current Machine UI.

   One native host holds one state; two UIs render it and send commands back. This
   namespace is everything both sides agree on:

   - the enums a screen may show, and `normalize-state`, which turns the JSON-safe
     payload that crossed the native ABI into those enums with UI-safe defaults;
   - one selector per thing a screen shows (`connection`, `folders`,
     `just-connected?`), so a field's shape never has to be re-derived per UI;
   - the command vocabulary a UI may send, declared with the payload keys the host
     reads, so the host can assert it implements every one of them.

   The state's transitions are the other half of the same model and live in
   `com.zihao.my-agent-runner-state.model`: pure `(state, event) -> state`, run
   by the native host that holds the state.")

(def connection-states
  "Allowed Runner connection states: `:connected`, `:connecting`, `:reconnecting`,
  `:offline`, `:authorization-required`, `:upgrade-required`."
  #{:connected :connecting :reconnecting :offline :authorization-required
    :upgrade-required})

(def authorization-states
  "Allowed Runner account authorization states: `:ready`, `:waiting`, `:denied`."
  #{:ready :waiting :denied})

(def settings-states
  "Allowed settings-save states for the Runner settings page: `:ready`, `:saving`,
  `:saved`, `:error`."
  #{:ready :saving :saved :error})

(def diagnostic-logging-modes
  "Allowed diagnostic logging levels: `:standard`, `:detailed`."
  #{:standard :detailed})

(def notification-permissions
  "Allowed native notification permission states: `:granted`, `:denied`,
  `:not-determined`, `:unavailable`."
  #{:granted :denied :not-determined :unavailable})

(def account-states
  "Allowed Runner account states: `:unknown`, `:ready`, `:switching`,
  `:confirming-sign-out`, `:signing-out`, `:signed-out`, `:error`."
  #{:unknown :ready :switching :confirming-sign-out :signing-out :signed-out :error})

(def update-states
  "Allowed Runner self-update states: `:idle` (never checked), `:checking`,
  `:up-to-date`, `:available` (a newer build is published), `:downloading`,
  `:downloaded` (verified and ready to install), `:installing` (the helper is
  replacing the application), `:error`."
  #{:idle :checking :up-to-date :available :downloading :downloaded :installing
    :error})

(def platforms
  "Desktop platforms the Runner reports: `:macos`, `:windows`, `:linux`."
  #{:macos :windows :linux})

(def pages
  "Runner UI pages: `:overview`, `:settings`."
  #{:overview :settings})

(defn- normalize-enum
  [allowed value fallback]
  (or (some #(when (or (= value %) (= value (name %))) %) allowed)
      fallback))

(defn normalize-state
  "Normalizes the JSON-safe native Runner state consumed by both bundled and
   Server UI. Unknown enum values fall to stable UI-safe defaults.

  Parameters:
  - `state` — Runner state map as forwarded by the desktop host; every key is
    optional and `nil` is treated as `{}`:
    - `:platform` — enum or string name from `platforms`; defaults to `:macos`.
    - `:page` — enum or string name from `pages`; defaults to `:overview`.
    - `:connection` — enum or string name from `connection-states`; defaults to
      `:offline`.
    - `:authorization` — map:
      - `:status` — enum or string name from `authorization-states`; defaults to
        `:ready`.
    - `:account` — map:
      - `:status` — enum or string name from `account-states`; defaults to `:unknown`.
      - `:identity-type` — identity kind; the snake_case `:identity_type` field older
        hosts forward is folded into it (and dropped).
      - `:identity-value` — identity value; the snake_case `:identity_value` field is
        folded in the same way.
    - `:settings` — map:
      - `:status` — enum or string name from `settings-states`; defaults to `:ready`.
      - `:diagnostic-logging` — enum or string name from `diagnostic-logging-modes`;
        defaults to `:standard`.
      - `:notifications-enabled?` — boolean; anything but `true` becomes `false`.
      - `:notification-permission` — enum or string name from
        `notification-permissions`; defaults to `:unavailable`.
    - `:update` — map:
      - `:status` — enum or string name from `update-states`; defaults to `:idle`.
      - `:version`, `:download-url`, `:notes-url`, `:code` — passed through when the
        native host supplies them, already bounded by the release-channel check.
      - `:size` (artifact bytes), `:received` (bytes on disk), `:eta-ms` (remaining
        estimate) — passed through for the download progress the host reports.
    - `:directories` — seq of directory maps; returned as a vector, `[]` when absent.

  Returns: a new state map where every enum field above is a keyword from its allowed
  set, `:authorization`, `:account`, `:settings`, and `:update` are always present as
  maps, snake_case account identity fields are removed, and `:directories` is a vector.
  Other keys are passed through unchanged."
  [state]
  (let [state (or state {})
        account (or (:account state) {})
        ;; Older desktop hosts forward the Server's snake_case account fields.
        account (cond-> (dissoc account :identity_type :identity_value)
                  (:identity_type account)
                  (assoc :identity-type (or (:identity-type account) (:identity_type account)))
                  (:identity_value account)
                  (assoc :identity-value (or (:identity-value account) (:identity_value account))))
        directories (vec (or (:directories state) []))]
    (cond-> (-> state
            (assoc :platform (normalize-enum platforms (:platform state) :macos)
                   :page (normalize-enum pages (:page state) :overview)
                   :connection (normalize-enum connection-states (:connection state) :offline)
                   :authorization (assoc (or (:authorization state) {})
                                         :status (normalize-enum authorization-states
                                                                 (get-in state [:authorization :status])
                                                                 :ready))
                   :account (assoc account
                                   :status (normalize-enum account-states
                                                           (get-in state [:account :status])
                                                           :unknown))
                   :settings (assoc (or (:settings state) {})
                                    :status (normalize-enum settings-states
                                                            (get-in state [:settings :status])
                                                            :ready)
                                    :diagnostic-logging
                                    (normalize-enum diagnostic-logging-modes
                                                    (get-in state [:settings :diagnostic-logging])
                                                    :standard)
                                    :notifications-enabled?
                                    (true? (get-in state [:settings :notifications-enabled?]))
                                    :notification-permission
                                    (normalize-enum notification-permissions
                                                    (get-in state [:settings :notification-permission])
                                                    :unavailable))
                   :update (assoc (or (:update state) {})
                                  :status (normalize-enum update-states
                                                          (get-in state [:update :status])
                                                          :idle))
                   :directories directories))
      ;; A UI draws these two as one of its own branches, so they cross the ABI
      ;; as keywords rather than as whatever the host serialized — and only when
      ;; the host sent them, because a state without them stays that way.
      (contains? state :sign-in) (update-in [:sign-in :status] #(some-> % keyword))
      (contains? state :notice) (update-in [:notice :kind] #(some-> % keyword)))))

;; --- What a screen asks for ---
;;
;; A UI reads the state it was sent and shows four things: how the connection
;; stands, when it last answered, which directories this machine offers, and
;; whether a release is waiting. Naming those here keeps the two UIs from
;; spelling the same `get-in` twice and drifting, and keeps the state's own shape
;; private to this brick.

(defn connection
  "How this Runner stands with its Server, as one of `connection-states`."
  [state]
  (:connection (normalize-state state)))

(defn just-connected?
  "Whether the Runner answered its Server for the first time in this state.

   The native host writes the moment, so a screen shows it without comparing text."
  [state]
  (= :just-now (:last-connected (normalize-state state))))

(defn last-connected
  "What the host said about its last answer, for a screen to show as-is."
  [state]
  (:last-connected (normalize-state state)))

(defn folders
  "The workspace directories this machine offers, each with its own availability."
  [state]
  (:directories (normalize-state state)))

(defn update-status
  "Where the Runner's self-update check stands, as one of `update-states`."
  [state]
  (get-in (normalize-state state) [:update :status]))

(defn update-available?
  "Whether a newer Runner build is published for this machine."
  [state]
  (= :available (update-status state)))

(defn update-downloaded?
  "Whether a verified build is on disk and waiting to be installed."
  [state]
  (= :downloaded (update-status state)))

(defn account
  "This machine's local Runner account state."
  [state]
  (:account (normalize-state state)))

;; --- Commands one Runner UI may send ---
;;
;; A UI is one of two implementations — the bundled Runner window and the
;; Server-delivered Current Machine page — and the host behind them is one
;; `nativeCommand` bridge. Both name a command and the host dispatches it by
;; name, so the name is the whole contract: a typo in a button is a click that
;; answers `unsupported-action`, not a compile error. Declaring the vocabulary
;; here is what lets the host assert that every declared command has a handler.
;; It stays a declaration: the effects live in the host, and no payload is
;; accepted by this namespace.

(def actions
  "Every command one Runner UI may send, keyed by the name it sends."
  {:native-state
   {:doc "The host's current state; the answer a UI starts from."
    :payload {}}

   :sign-in
   {:doc "Start the device-authorization flow for this machine's account."
    :payload {}}

   :ready
   {:doc "The UI document has mounted and may be sent state. Startup runs once."
    :payload {}}

   :authorize
   {:doc "Open a verification page, or (without one) continue this machine's authorization."
    :payload {:optional #{:verification-uri}}}

   :copy-authorization-code
   {:doc "Copy the one-time code into the operating system clipboard."
    :payload {:required #{:code}}}

   :copy-startup-diagnostics
   {:doc "Copy the bounded startup diagnosis for a support report."
    :payload {}}

   :retry-startup
   {:doc "Retry the startup sequence after a failure the user answered."
    :payload {}}

   :quit-runner
   {:doc "Stop the Runner process and close the window."
    :payload {}}

   :add-directory
   {:doc "Ask the user for one more workspace directory."
    :payload {}}

   :directory-menu
   {:doc "Offer removal for one directory the Runner advertises."
    :payload {:required #{:directory-id}}}

   :show-overview
   {:doc "Show the Runner's overview page."
    :payload {}}

   :show-settings
   {:doc "Show the Runner's settings page."
    :payload {}}

   :open-runner-settings
   {:doc "Leave the current page for the bundled settings document."
    :payload {}}

   :save-server-url
   {:doc "Save the Server this Runner connects to and reconnect."
    :payload {:required #{:server-url}}}

   :set-locale
   {:doc "Persist the UI language this Runner shows."
    :payload {:required #{:locale}}}

   :set-diagnostic-logging
   {:doc "Set how much local detail the Runner logs."
    :payload {:required #{:mode}}}

   :set-notifications-enabled
   {:doc "Store the notification preference, subject to the host's permission state."
    :payload {:required #{:enabled}}}

   :show-notification
   {:doc "Deliver one native notification for a Thread event."
    :payload {:required #{:thread-id :event-seq :title}
              :optional #{:body}}}

   :switch-account
   {:doc "Move to another account this machine already knows."
    :payload {}}

   :select-identity
   {:doc "Make one stored identity the Runner's connection identity."
    :payload {:required #{:server :user-id}}}

   :add-account
   {:doc "Authorize one more account on this machine."
    :payload {:optional #{:server}}}

   :request-account-sign-out
   {:doc "Ask for confirmation before this machine forgets its account."
    :payload {}}

   :cancel-account-sign-out
   {:doc "Withdraw a sign-out confirmation."
    :payload {}}

   :confirm-account-sign-out
   {:doc "Forget this machine's account credentials."
    :payload {}}

   :open-external-url
   {:doc "Open one allow-listed URL in the operating system browser."
    :payload {:required #{:url}}}

   :open-workspace-path
   {:doc "Reveal or open a linked workspace path, after the host's own path rules."
    :payload {:required #{:workdir :target}}}

   :read-router-memory
   {:doc "Read the router's memory preview for one Thread of the running Runner."
    :payload {:required #{:runner-id :thread-id}}}

   :read-workspace-markdown
   {:doc "Read one Markdown document a linked title points at."
    :payload {:required #{:workdir :target}}}

   :read-workspace-epub
   {:doc "Read one EPUB document a linked title points at, where the platform can render it."
    :payload {:required #{:workdir :target}}}

   :workspace-music
   {:doc "Operate the workspace music player; `:op` names the operation."
    :payload {:required #{:op}}}

   :workspace-changes
   {:doc "Review the workspace changes one Thread produced."
    :payload {}}

   :chatgpt
   {:doc "Manage the local Desktop ChatGPT registration from bundled settings."
    :payload {:required #{:op} :optional #{:id}}}

   :workspace-definition
   {:doc "Resolve a source symbol or reopen an authorized definition handle."
    :payload {:required #{:runner-id :workdir :scope}}}

   :web-diagnostic
   {:doc "Record one bounded UI diagnostic in the local log."
    :payload {:required #{:event}}}

   :open-logs
   {:doc "Open the Runner log directory."
    :payload {}}

   :update-runner
   {:doc "Check for a Runner release and, when one is published, offer it."
    :payload {}}

   :check-for-updates
   {:doc "Check for a Runner release without offering it."
    :payload {}}

   :set-auto-updates
   {:doc "Enable background Desktop checks and downloads on this machine."
    :payload {:required #{:enabled}}}

   :download-update
   {:doc "Download or resume the offered Runner update."
    :payload {}}

   :cancel-download
   {:doc "Stop downloading the Runner update and keep the partial file."
    :payload {}}

   :discard-update
   {:doc "Remove the downloaded Runner update files."
    :payload {}}

   :install-update
   {:doc "Install the verified Runner update."
    :payload {}}})

(def action-keys
  "The declared commands, as the keywords both UIs use at a call site."
  (set (keys actions)))

(defn action-key
  "The declared command one wire name names, or nil for a name no UI may send."
  [wire-name]
  (when (string? wire-name)
    (let [action (keyword wire-name)]
      (when (contains? actions action) action))))

(defn action-name
  "The wire name of one declared command.

   A UI that names a command it does not have fails here, at its own call site,
   instead of sending a name the host answers with `unsupported-action`."
  [action]
  (if (contains? actions action)
    (name action)
    (throw (ex-info (str "Undeclared Runner command: " action)
                    {:code :undeclared-command :action action}))))
