(ns com.zihao.agent-rf2-chat-surface.preferences
  "Account preferences the shared surface reads out of the host's surface state.

   Preferences are account-scoped product data: the host loads, persists and
   names them, while the copy here only reads the handful the shared UI needs. A
   surface keeps them at the top of its own state (`[:account-preferences]`), so
   one embedded surface cannot shadow another and the same defaults apply to an
   unscoped app-db, a scoped surface and a Playbook fixture.

   The defaults are part of the contract: a host that has not loaded preferences
   yet, an old server that does not store a key, and a Playbook Scene all render
   the same behavior instead of a `nil` that reads as `false`.")

(def path
  "State path of the account preferences below a surface's root path."
  [:account-preferences])

(def defaults
  "What a preference reads as before the account answers."
  {:enter-to-send? true})

(defn account-preferences
  "One surface's account preferences, filled in with the shared defaults.

  Parameters:
  - `state` — the surface's scoped state (the whole app-db for an unscoped
    surface).

  Returns: map of every preference in `defaults`, taking the host's stored value
  when it is a boolean."
  [state]
  (reduce (fn [preferences [key default]]
            (let [value (get-in state (conj path key))]
              (assoc preferences key
                     (if (boolean? value) value default))))
          {}
          defaults))

(defn enter-to-send?
  "Whether Enter alone sends a message, instead of Ctrl/Cmd+Enter.

  True is the product default: Enter sends and Shift+Enter starts a new line."
  [state]
  (true? (:enter-to-send? (account-preferences state))))

;; ---------------------------------------------------------------------------
;; The send gesture
;;
;; One account preference decides which keystroke submits text, and every
;; text-submit surface reads it here instead of spelling its own modifier rule:
;; the composer's token input takes `submit-shortcut`, and a plain textarea (the
;; annotation editor) asks `submit-key?` about each `keydown`.

(def enter-shortcut "enter")
(def modifier-enter-shortcut "mod+enter")

(defn submit-shortcut
  "Which keystroke submits text in this surface: `\"enter\"` or `\"mod+enter\"`.

  Only an explicit `false` preference selects the modifier gesture, so a surface
  that has not read the preference yet keeps the product default."
  [state]
  (if (enter-to-send? state) enter-shortcut modifier-enter-shortcut))

(defn submit-key?
  "Whether one `keydown` submits the text field it happened in.

  Parameters:
  - `submit-shortcut` — `\"enter\"` or `\"mod+enter\"`, as `submit-shortcut`
    returns it for this surface.
  - `keystroke` — the event read as facts:
    - `:key` — `event.key` (`\"Enter\"` submits, anything else does not).
    - `:mod?` — Ctrl (or Cmd) is held.
    - `:shift?` / `:alt?` — held; these never submit, they start a new line.
    - `:composing?` — an IME composition owns the keystroke.
    - `:blank?` — the field holds nothing to submit, so Enter keeps its native
      meaning instead of becoming a dead key.

  Returns: true when the caller should submit and prevent the default."
  [submit-shortcut {:keys [key mod? shift? alt? composing? blank?]}]
  (and (not blank?)
       (= "Enter" key)
       (not shift?)
       (not alt?)
       (not composing?)
       (if (= modifier-enter-shortcut submit-shortcut) (boolean mod?) true)))
