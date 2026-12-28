(ns com.zihao.my-agent-web.rf2.ui.server-account.model
  "Pure decisions for the My Agent server sign-in gate.

   The authenticated identity lives in `[:server-session]` (owned by
   `rf2.server-session`) and the native Runner state in `[:rf2/native-host]`.
   This module owns only the gate's own request state under
   `[:ui :server-account]`: discovered auth methods, email-link progress and the
   last native sign-in failure."
  (:require
   [clojure.string :as str]))

(def ui-path [:ui :server-account])
(def auth-methods-path (conj ui-path :auth-methods))
(def email-status-path (conj ui-path :email-status))
(def sign-in-error-path (conj ui-path :sign-in-error))

(def fallback-auth-methods
  "Before `/auth/methods` answers, assume the method every My Agent server
   supports so the gate does not flash an empty sign-in body."
  {:github true :email false})

(defn- decode-component
  [encoded]
  (or (try
        #?(:clj (java.net.URLDecoder/decode encoded "UTF-8")
           :cljs (js/decodeURIComponent encoded))
        (catch #?(:clj Exception :cljs :default) _ nil))
      encoded))

(defn query-value
  "Decoded value of `key` in a location search string, or nil."
  [search key]
  (let [wanted (name key)
        query (str/replace-first (or search "") #"^\?" "")]
    (some (fn [pair]
            (let [[k v] (str/split pair #"=" 2)]
              (when (= wanted k)
                (decode-component (str/replace (or v "") "+" " ")))))
          (remove str/blank? (str/split query #"&")))))

(defn return-to
  "Where the browser should land after signing in: an explicit `return_to` on
   `/login`, otherwise the current path."
  [{:keys [pathname search]}]
  (if (= "/login" pathname)
    (or (not-empty (query-value search "return_to")) "/")
    (str pathname (or search ""))))

(defn initial-email-status
  "A failed magic link redirects to `/login?login=email-invalid`."
  [{:keys [search]}]
  (when (= "email-invalid" (query-value search "login"))
    :invalid))

(defn normalize-auth-methods
  [value]
  (when (map? value)
    {:github (true? (:github value))
     :email (true? (:email value))}))

(defn gated?
  "The app renders only for an authenticated session. A missing session value
   (Playbook scenes, snapshot replay) is not gated."
  [session]
  (boolean (and session (not= :authenticated (:status session)))))

(defn native-sign-in-model
  "Native hosts own the browser handoff; the gate mirrors its one-time code and
   picks the retry label. `error-key` is a message key recorded by this app."
  [sign-in error-key]
  (let [status (:status sign-in)]
    {:user-code (:user-code sign-in)
     :busy? (= :starting status)
     :label-key (if (= :waiting status) :login/open-browser-again :login/continue-browser)
     :message (:message sign-in)
     :error-key error-key
     :error? (boolean (or error-key (:error? sign-in) (= :error status)))}))

(defn gate-model
  [{:keys [session native-state ui-state]}]
  {:status (:status session)
   :gated? (gated? session)
   :native-host? (true? (:available? native-state))
   :local? (true? (:local? native-state))
   :sign-in (native-sign-in-model (:sign-in native-state) (:sign-in-error ui-state))
   :auth-methods (or (:auth-methods ui-state) fallback-auth-methods)
   :auth-methods-loaded? (some? (:auth-methods ui-state))
   :email-status (:email-status ui-state)})

;; --- State transitions -------------------------------------------------------

(defn initialize
  "Seeds the email-link status from the URL the gate was opened with."
  [db location]
  (cond-> db
    (initial-email-status location)
    (assoc-in email-status-path (initial-email-status location))))

(defn auth-methods-received
  [db value]
  (assoc-in db auth-methods-path (or (normalize-auth-methods value)
                                     fallback-auth-methods)))

(defn auth-methods-failed
  [db]
  (assoc-in db auth-methods-path fallback-auth-methods))

(defn email-link-requested
  [db]
  (assoc-in db email-status-path :sending))

(defn email-link-sent
  [db]
  (assoc-in db email-status-path :sent))

(defn email-link-failed
  [db]
  (assoc-in db email-status-path :error))

(defn native-command-cleared
  "Forgets the previous native sign-in failure before a new attempt."
  [db]
  (assoc-in db sign-in-error-path nil))

(defn native-command-failed
  [db error-key]
  (assoc-in db sign-in-error-path error-key))
