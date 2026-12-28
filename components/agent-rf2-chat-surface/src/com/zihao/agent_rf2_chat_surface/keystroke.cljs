(ns com.zihao.agent-rf2-chat-surface.keystroke
  "One DOM keydown, read as the facts the account send gesture needs.

   The pure rule lives in `preferences`; this namespace is the only place in the
   brick that touches an event object for it, so a surface that owns its own
   `keydown` handler (the annotation editor, a host's answer dock) cannot read
   the same keystroke differently from the composer's token input."
  (:require
   [com.zihao.agent-rf2-chat-surface.preferences :as preferences]
   [com.zihao.re-frame-component.interface :as component]))

(defn facts
  "One `keydown` as the map `preferences/submit-key?` reads.

   Parameters:
   - `dom-event` — a Reagent (or native) `keydown` event.
   - `extra` — optional facts the caller alone knows, e.g. `{:blank? true}` for a
     field that holds nothing to submit.

   Returns: `{:key :mod? :shift? :alt? :composing?}` merged with `extra`. `:mod?`
   is Ctrl or Cmd, whichever the platform's modifier key is, and `:composing?`
   comes from the shared IME predicate."
  ([dom-event] (facts dom-event nil))
  ([^js dom-event extra]
   (merge {:key (.-key dom-event)
           :mod? (boolean (or (.-ctrlKey dom-event) (.-metaKey dom-event)))
           :shift? (boolean (.-shiftKey dom-event))
           :alt? (boolean (.-altKey dom-event))
           :composing? (component/input-event-composing? dom-event)}
          extra)))

(defn submit?
  "Whether one `keydown` submits text under a surface's `submit-shortcut`.

  Parameters:
  - `submit-shortcut` — `\"enter\"` or `\"mod+enter\"`, as
    `preferences/submit-shortcut` returns it for the surface.
  - `dom-event` — the `keydown`.
  - `extra` — optional keystroke facts (`{:blank? true}`).

  Returns: true when the caller should submit and prevent the default."
  ([submit-shortcut dom-event] (submit? submit-shortcut dom-event nil))
  ([submit-shortcut dom-event extra]
   (preferences/submit-key? submit-shortcut (facts dom-event extra))))
