(ns com.zihao.my-agent-runner-ui.interface
  "Public API for the My Agent Runner shared UI: the render model and the
  component registry ids and views the Runner shell renders."
  (:require
   [com.zihao.my-agent-runner-ui.model :as model]
   [com.zihao.my-agent-runner-ui.view :as view]))

(defn render-model
  "Builds the render model for one Runner state snapshot.

  Parameters:
  - `runner` — native Runner state map (see
    `com.zihao.my-agent-runner-state.interface/normalize-state`); unknown enum
    values are normalized to their defaults and `nil` is accepted.

  Returns: the normalized state map plus `:directory-state`, one of `:empty` (no
  workspace directories), `:attention` (a directory is unavailable), or `:ready`."
  [runner]
  (model/render-model runner))

(def status-id
  "Registered re-frame component id of the Runner connection status component."
  view/status-id)

(def status-view
  "Registered view value for `status-id`; renders the Runner connection status
  (state, last-connected time, detail line)."
  view/status-view)

(def authorization-id
  "Registered re-frame component id of the Runner authorization component."
  view/authorization-id)

(def authorization-view
  "Registered view value for `authorization-id`; renders the sign-in/authorization
  state."
  view/authorization-view)

(def directories-id
  "Registered re-frame component id of the workspace directories component."
  view/directories-id)

(def directories-view
  "Registered view value for `directories-id`; renders the workspace directory list,
  flagging unavailable directories."
  view/directories-view)

(def notice-id
  "Registered re-frame component id of the Runner notice component."
  view/notice-id)

(def notice-view
  "Registered view value for `notice-id`; renders an actionable notice (network,
  upgrade, warning) with its optional action."
  view/notice-view)

(def startup-error-id
  "Registered re-frame component id of the Runner startup-error component."
  view/startup-error-id)

(def startup-error-view
  "Registered view value for `startup-error-id`; renders a startup failure with its
  diagnostic id and copy-diagnostics action."
  view/startup-error-view)

(def shell-id
  "Registered re-frame component id of the Runner app shell."
  view/shell-id)

(def shell-view
  "Registered view value for `shell-id`; renders the full Runner shell (header,
  sidebar, and the page selected by `:page`)."
  view/shell-view)
