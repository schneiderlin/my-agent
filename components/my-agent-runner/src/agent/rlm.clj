(ns agent.rlm
  "Non-blocking agent collaboration through the Server-owned control plane.
   Calls wait only for admission or a read snapshot, never for another agent's
   task. Arguments and returned data use snake_case keys. The Server binds the
   caller from its originating cell; caller-supplied identity grants no rights.
   On an unknown result, preserve :operation_id from (ex-data error) and query
   receipt with {:operation_id id}; never rerun spawn/send to discover success."
  (:refer-clojure :exclude [list])
  (:require [my-agent-runner.kernel.bridge :as bridge]))

(defn- request! [operation args]
  (bridge/request! :rlm/request {:operation operation :args args}))

(defn spawn!
  "Persist and enqueue an explicit task/context; return a child handle with
   agent_id/name/message_id/status/operation_id. Use name/task/context and optional model selection. Reasoning effort follows
   inherited settings and the Server's selected-model rules, not an override.
   Retain the handle. No parent history or kernel variables are copied. End the
   current Turn after delegation; children deliver results with explicit send!."
  [args]
  (request! "spawn" args))

(defn send!
  "Persist a message; return message_id/status/operation_id, not a reply/read
   acknowledgement. Use agent_id/message for the recipient and body.
   Use this explicitly to deliver results or report blockers to the parent.
   An unknown transport outcome is not permission to resend with a fresh ID."
  [args]
  (request! "send" args))

(defn peers
  "Read a bounded family page with optional cursor/limit; never wakes agents."
  ([] (peers {}))
  ([args] (request! "peers" args)))

(defn list
  "Read a bounded account page of participants with optional cursor/limit."
  ([] (list {}))
  ([args] (request! "list" args)))

(defn status
  "Read status, recent result excerpt and full-result reference without waking."
  [args]
  (request! "status" args))

(defn history
  "Read a bounded page of visible conversation/tool history, not kernel memory."
  [args]
  (request! "history" args))

(defn receipt
  "Read message admission/processing/cancellation status without waking."
  [args]
  (request! "receipt" args))

(defn stop!
  "Stop only a direct child's current work; preserve its session and kernel."
  [args]
  (request! "stop" args))

(defn close!
  "Close a direct child and its descendants; retain history, not the kernel.
   Runner-managed background commands are not automatically terminated."
  [args]
  (request! "close" args))

(defn continue!
  "Unblock a direct child's pending work without retrying its failed task."
  [args]
  (request! "continue" args))

(defn retry!
  "Explicitly retry a direct child's failed Turn; side effects may repeat."
  [args]
  (request! "retry" args))
