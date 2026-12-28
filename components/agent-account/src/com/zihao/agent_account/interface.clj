(ns com.zihao.agent-account.interface
  "Accounts, sign-in identities, sessions and credentials.

   The authority is one SQLite file: `open!` returns the handle every other
   function in this namespace takes as its first argument. HTTP identity
   helpers read that same handle; nothing here starts a server."
  (:require [com.zihao.agent-account.email :as email]
            [com.zihao.agent-account.github :as github]
            [com.zihao.agent-account.http :as http]
            [com.zihao.agent-account.service :as account]))

;; Authority lifecycle and users.
(defn open!
  "Opens (or creates) one account authority: the SQLite file plus its schema.

  Creates only the account tables and indexes; the handle is then the first
  argument of every other function here. No outbound adapter is called during
  open, and nothing is started in the background. All times are epoch
  milliseconds. Keep the returned object private to the host.

  Parameters:
  - `config` — authority configuration map:
    - `:db-path` — required; file path of the SQLite database.
    - `:origin` — required; this instance's canonical origin (`https://` or
      `http://`, host only, no path, query or user info). Every redirect,
      cookie and same-origin check is derived from it.
    - `:send!` — optional; mail adapter function of
      `{:to :url :expires-at}` returning true when the message was accepted.
      Absent means email sign-in reports `:email_unavailable`.
    - `:github-identity!` — optional; function of one OAuth `code` returning
      the GitHub numeric id as a string. Absent means GitHub sign-in reports
      `:github_unavailable`.
    - `:client-id` — optional; GitHub OAuth client id used to build authorize
      URLs.
    - `:on-revoked` — optional; function of one revocation event map
      (`:kind`, `:user_id`, `:reason`, and `:id` for a single credential) that
      the host uses to stop work owned by a disabled or revoked principal.
    - `:clock` — optional; zero-argument epoch-millisecond clock;
      defaults to `System/currentTimeMillis`.
    - `:session-ms` — optional; browser session lifetime; default 7 days.
    - `:grant-ms` — optional; one-time grant lifetime (magic link, OAuth state,
      device code, desktop handoff); default 10 minutes.
    - `:magic-cooldown-ms` — optional; per-identity magic-link cooldown;
      default 60 seconds.
    All three durations must be positive integers.

  Returns: the handle — the given config merged with
  `:db`, `:clock`, `:session-ms`, `:grant-ms`, `:magic-cooldown-ms`, `:lock`
  (the writer monitor) and `:connections` (atom of live revocation callbacks).

  Throws `ex-info` with `:status` 400 and `:code :invalid_configuration` when a
  required key is missing or malformed."
  [config]
  (account/open! config))

(defn fail!
  "Fails an account operation with the authority's structured error shape.

  Parameters:
  - `status` — HTTP status the Ring boundary answers with (400, 401, 403, 404,
    409, 413, 503, …).
  - `code` — keyword error code, stored under `:code` and used as the message.

  Returns: never returns.

  Throws `ex-info` with `{:status status :code code}`."
  [status code]
  (account/fail! status code))

(defn user-active?
  "Tests whether one account may currently act.

  Reads durable authority without taking the credential monitor, so session
  gates cannot invert locks with revocation callbacks.

  Parameters:
  - `authority` — authority handle from `open!`.
  - `user-id` — id of the account to test.

  Returns: true only when the account exists and is not disabled; unknown ids
  read as inactive rather than throwing."
  [authority user-id]
  (account/user-active? authority user-id))

(defn require-admin!
  "Asserts that one account is an active administrator.

  Parameters:
  - `authority` — authority handle from `open!`.
  - `actor` — user id of the caller, never a caller-supplied HTTP value.

  Returns: nil when the actor is an active administrator.

  Throws `ex-info` 404 `:user_not_found` for an unknown actor, 403
  `:account_disabled` for a disabled one, and 403 `:admin_required` for a
  non-administrator."
  [authority actor]
  (account/require-admin! authority actor))

(defn local-start!
  "Trusted local child startup only. Return a fresh credential and Web ticket."
  [authority]
  (account/local-start! authority))

(defn local-handoff!
  "Issue another single-use ticket on the private desktop control channel."
  [authority token]
  (account/local-handoff! authority token))

(defn local-tailnet-session!
  "Trusted Desktop host only. Issue a browser session for an admitted Serve login."
  [authority token login]
  (account/local-tailnet-session! authority token login))

(defn bootstrap-admin!
  "Creates the first administrator. Trusted host capability, never an HTTP route.

  Parameters:
  - `authority` — authority handle from `open!`.
  - `label` — administrator-facing label; a string of at most 256 characters.

  Returns: the created user map (`:user_id`, `:label`, `:role` `\"admin\"`,
  `:active`, `:created_at`).

  Throws `ex-info` 409 `:already_initialized` when the database already has any
  user, and 400 `:invalid_user` for a bad label."
  [authority label]
  (account/bootstrap-admin! authority label))

(defn create-user!
  "Creates one non-privileged (or explicitly administrative) account.

  Parameters:
  - `authority` — authority handle from `open!`.
  - `actor` — user id of the acting administrator.
  - `input` — new-user map:
    - `:label` — optional; defaults to an empty string, at most 256 characters.
    - `:role` — optional; `\"user\"` (default) or `\"admin\"`.

  Returns: the created user map.

  Throws `ex-info` 400 `:invalid_user` for a bad label or role, and the
  `require-admin!` errors for a caller without administrator rights."
  [authority actor input]
  (account/create-user! authority actor input))

(defn list-users
  "Lists every account in creation order.

  Parameters:
  - `authority` — authority handle from `open!`.
  - `actor` — user id of the acting administrator.

  Returns: vector of user maps (`:user_id`, `:label`, `:role`, `:active`,
  `:created_at`); empty when there are no accounts.

  Throws the `require-admin!` errors for a caller without administrator rights."
  [authority actor]
  (account/list-users authority actor))

(defn identities
  "Lists the sign-in identities bound to one account.

  Parameters:
  - `authority` — authority handle from `open!`.
  - `actor` — user id of the acting administrator.
  - `uid` — id of the account to read.

  Returns: vector of `{:kind :value}` maps ordered by kind then value.

  Throws the `require-admin!` errors for the caller and 404 `:user_not_found`
  for an unknown `uid`."
  [authority actor uid]
  (account/identities authority actor uid))

(defn bind-identity!
  "Binds one normalized sign-in identity to an account.

  Parameters:
  - `authority` — authority handle from `open!`.
  - `actor` — user id of the acting administrator.
  - `uid` — id of the account the identity is bound to.
  - `kind` — identity kind: `\"github\"` (numeric id) or `\"email\"`.
  - `value` — raw identity value; normalized before storage (GitHub ids
    canonicalized to a decimal string, emails trimmed and lower-cased).

  Returns: `{:kind kind :value normalized-value :user_id uid}`.

  Throws `ex-info` 400 `:invalid_identity` when the value does not normalize
  for that kind, 409 `:identity_in_use` when it already belongs to another
  account, and the `require-admin!` / `:user_not_found` errors."
  [authority actor uid kind value]
  (account/bind-identity! authority actor uid kind value))

(defn unbind-identity!
  "Removes one bound sign-in identity from an account.

  Removing an email identity also deletes that account's pending magic-link
  grants for the address, so an in-flight link cannot be used afterwards.

  Parameters:
  - `authority` — authority handle from `open!`.
  - `actor` — user id of the acting administrator.
  - `uid` — id of the account the identity is bound to.
  - `kind` — identity kind: `\"github\"` or `\"email\"`.
  - `value` — the identity value; normalized the same way as in
    `bind-identity!`.

  Returns: `{:removed true}` (also when nothing was bound).

  Throws `ex-info` 400 `:invalid_identity` and the `require-admin!` /
  `:user_not_found` errors."
  [authority actor uid kind value]
  (account/unbind-identity! authority actor uid kind value))

(defn set-active!
  "Enables or disables one account and revokes everything it owns.

  Disabling deletes the account's browser sessions and pending grants and marks
  its Runner credentials revoked in one transaction; the host's `:on-revoked`
  callback then sees `{:kind :account :user_id uid :reason :disabled}`.

  Parameters:
  - `authority` — authority handle from `open!`.
  - `actor` — user id of the acting administrator.
  - `uid` — id of the account to change.
  - `active` — must be a `Boolean`; true enables, false disables.

  Returns: the updated user map.

  Throws `ex-info` 400 `:invalid_active` when `active` is not a Boolean, and the
  `require-admin!` / `:user_not_found` errors."
  [authority actor uid active]
  (account/set-active! authority actor uid active))

(defn set-label!
  "Renames one account's administrator-facing label.

  Never changes role or identities, so an administrator cannot grant power by
  renaming.

  Parameters:
  - `authority` — authority handle from `open!`.
  - `actor` — user id of the acting administrator.
  - `uid` — id of the account to rename.
  - `label` — new label; a string of at most 256 characters.

  Returns: the updated user map.

  Throws `ex-info` 400 `:invalid_user` for a bad label, and the
  `require-admin!` / `:user_not_found` errors."
  [authority actor uid label]
  (account/set-label! authority actor uid label))

(defn admin-accounts
  "Projects every account together with its bound identities, for the admin UI.

  Uses two queries, so there is no per-user round trip.

  Parameters:
  - `authority` — authority handle from `open!`.
  - `actor` — user id of the acting administrator.

  Returns: vector of user maps in creation order, each with
  `:identities` — vector of `{:kind :value}`.

  Throws the `require-admin!` errors."
  [authority actor]
  (account/admin-accounts authority actor))

(defn sweep-expired!
  "Deletes expired browser sessions and one-time grants, notifying live holders.

  Call this from the host's timer: expired sessions are the only way a browser
  connection learns it must disconnect.

  Parameters:
  - `authority` — authority handle from `open!`.

  Returns: nil. Each removed session fires `{:kind :browser :user_id uid
  :id session-id :reason :expired}` to its registered connection and to the
  host's `:on-revoked` callback."
  [authority]
  (account/sweep-expired! authority))

;; Sessions, connections and credentials.
(defn browser-identity
  "Resolves a raw browser session token to its trusted identity.

  Parameters:
  - `authority` — authority handle from `open!`.
  - `token` — raw browser session token (the `server-session` cookie value);
    nil or blank reads as no identity.

  Returns: `{:id session-id :user_id uid :expires_at epoch-ms :role role
  :kind :browser}` for a live session of an active account, otherwise nil. The
  blank-token short circuit runs before any hashing."
  [authority token]
  (account/browser-identity authority token))

(defn runner-identity
  "Resolves a raw Runner credential to its trusted identity.

  Parameters:
  - `authority` — authority handle from `open!`.
  - `token` — raw Runner credential (the `Authorization: Bearer` token); nil or
    blank reads as no identity.

  Returns: `{:id credential-id :user_id uid :runner_id runner-id :kind :runner}`
  for an unrevoked credential of an active account, otherwise nil."
  [authority token]
  (account/runner-identity authority token))

(defn logout!
  "Revokes the browser session behind one token.

  Parameters:
  - `authority` — authority handle from `open!`.
  - `token` — raw browser session token; an unknown or blank token revokes
    nothing.

  Returns: `{:revoked true}` in every case, so logout is idempotent and does not
  reveal whether the token existed."
  [authority token]
  (account/logout! authority token))

(defn register-connection!
  "Registers a revocation callback against one validated raw credential.

  Validation and registration happen in one critical section, so a callback is
  never registered for a credential revoked in between. The host keeps no client
  owner id.

  Parameters:
  - `authority` — authority handle from `open!`.
  - `kind` — credential kind: `:browser` or `:runner`.
  - `token` — raw credential token of that kind.
  - `cancel!` — function of one revocation event map, called when the
    credential or its account is revoked or expires.

  Returns: `{:identity identity :unregister! fn}` where `:identity` is the
  trusted identity map from `browser-identity` / `runner-identity` and
  `:unregister!` is a zero-argument function that removes the callback.

  Throws `ex-info` 400 `:invalid_connection` for an unknown `kind` or a
  non-callable `cancel!`, and 401 `:authentication_required` when the token
  resolves to no identity."
  [authority kind token cancel!]
  (account/register-connection! authority kind token cancel!))

(defn list-sessions
  "Lists the live browser sessions of one account.

  Parameters:
  - `authority` — authority handle from `open!`.
  - `actor` — user id of the acting administrator.
  - `uid` — id of the account to read.

  Returns: vector of `{:id :user_id :created_at :expires_at}` maps, tokens
  excluded.

  Throws the `require-admin!` / `:user_not_found` errors."
  [authority actor uid]
  (account/list-sessions authority actor uid))

(defn list-credentials
  "Lists the Runner credentials of one account.

  Parameters:
  - `authority` — authority handle from `open!`.
  - `actor` — user id of the acting administrator.
  - `uid` — id of the account to read.

  Returns: vector of `{:id :user_id :runner_id :created_at :revoked}` maps,
  tokens excluded; `:revoked` is 1 for a revoked credential.

  Throws the `require-admin!` / `:user_not_found` errors."
  [authority actor uid]
  (account/list-credentials authority actor uid))

(defn revoke!
  "Revokes one browser session or Runner credential of an account.

  Parameters:
  - `authority` — authority handle from `open!`.
  - `actor` — user id of the acting administrator.
  - `kind` — `:browser` (delete the session) or `:runner` (mark the credential
    revoked); any other value throws before anything changes.
  - `uid` — id of the account owning the credential.
  - `cid` — id of the session or credential to revoke.

  Returns: `{:revoked true}`; the revoked principal's registered connection and
  the host's `:on-revoked` callback receive
  `{:kind kind :user_id uid :id cid :reason :revoked}`.

  Throws the `require-admin!` / `:user_not_found` errors, and
  `IllegalArgumentException` for a `kind` that is neither `:browser` nor
  `:runner`."
  [authority actor kind uid cid]
  (account/revoke! authority actor kind uid cid))

;; Sign-in flows.
(defn request-magic!
  "Starts an email magic-link sign-in and reports acceptance only.

  Acceptance is identical for unknown, disabled, throttled and delivery-failing
  identities, so the response cannot be used to probe accounts. Adapter errors
  never reach the client or the log; a failed or rejected send invalidates the
  token it created.

  Parameters:
  - `authority` — authority handle from `open!`.
  - `email` — submitted email address, normalized before lookup.
  - `return-to` — same-origin path to land on after confirming; must be a
    site-relative path without scheme, authority, backslashes, control
    characters or percent-escapes.

  Returns: `{:accepted true}`; the `:send!` adapter receives
  `{:to address :url absolute-confirmation-url :expires-at epoch-ms}`.

  Throws `ex-info` 400 `:invalid_return_to` for an unusable `return-to`, and 503
  `:email_unavailable` when the authority has no `:send!` adapter."
  [authority email return-to]
  (account/request-magic! authority email return-to))

(defn confirm-magic!
  "Consumes a magic-link token and opens a browser session.

  Parameters:
  - `authority` — authority handle from `open!`.
  - `token` — raw magic-link token from the confirmation POST.

  Returns: session map `{:token raw-token :id session-id :user_id uid
  :expires_at epoch-ms :return_to path}`; the caller sets the cookie.

  Throws `ex-info` 400 `:invalid_grant` when the token is unknown, expired,
  already consumed, or its identity is no longer admitted (unbound address or
  disabled account). The grant is single use, so a retry fails."
  [authority token]
  (account/confirm-magic! authority token))

(defn magic-token-state
  "Reads a magic-link token's state without consuming it.

  Lets the confirmation page be opened repeatedly before the confirming POST.

  Parameters:
  - `authority` — authority handle from `open!`.
  - `token` — raw magic-link token; coerced with `str` first.

  Returns: `:valid` when the grant exists, is unexpired and its identity is
  still admitted; `:unknown` otherwise."
  [authority token]
  (account/magic-token-state authority token))

(defn oauth-begin!
  "Starts a GitHub OAuth sign-in by recording a state grant.

  Parameters:
  - `authority` — authority handle from `open!`.
  - `return-to` — same-origin path to land on after the callback.

  Returns: `{:state raw-state :browser raw-browser-token}` — `:state` goes to
  GitHub in the authorize URL, `:browser` goes into a cookie so the callback can
  prove it is the same browser.

  Throws `ex-info` 503 `:github_unavailable` when the authority has no
  `:github-identity!` adapter or `:client-id`, and 400 `:invalid_return_to` for
  an unusable `return-to`."
  [authority return-to]
  (account/oauth-begin! authority return-to))

(defn oauth-callback!
  "Completes a GitHub OAuth sign-in and opens a browser session.

  The state grant is consumed before any network call, so a replay or a failed
  exchange cannot reuse it.

  Parameters:
  - `authority` — authority handle from `open!`.
  - `state` — raw state from the callback query.
  - `browser` — raw browser token from the cookie set by `oauth-begin!`.
  - `code` — GitHub authorization code from the callback query.

  Returns: session map `{:token :id :user_id :expires_at :return_to}`.

  Throws `ex-info` 400 `:invalid_oauth_state` when the grant is unknown,
  expired, already used, or the browser token does not match; 502
  `:github_exchange_failed` when GitHub rejects the exchange; and 403
  `:identity_not_admitted` when the GitHub account is not bound to an active
  user."
  [authority state browser code]
  (account/oauth-callback! authority state browser code))

(defn device-start!
  "Starts one unauthenticated Runner device-authorization grant.

  Parameters:
  - `authority` — authority handle from `open!`.
  - `runner-id` — optional Runner-supplied id used to bind the grant to a
    machine; nil generates one. A non-nil value must match
    `[A-Za-z0-9_-]{1,128}`.

  Returns: device-authorization payload
  `{:device_code raw-token :user_code short-code :verification_uri ...
  :verification_uri_complete ... :interval 2 :expires_in seconds}` for the
  Runner to poll with.

  Throws `ex-info` 400 `:invalid_runner_id` for a malformed `runner-id`."
  [authority runner-id]
  (account/device-start! authority runner-id))

(defn device-code-state
  "Reads a Runner one-time code's approval state for the approval page.

  Never consumes or mutates the grant.

  Parameters:
  - `authority` — authority handle from `open!`.
  - `user-code` — the short code shown to the learner; trimmed and upper-cased
    before lookup.

  Returns: `:approved` when an account has approved the grant, `:pending` when
  it waits for approval, and `:unknown` when it does not exist or has expired."
  [authority user-code]
  (account/device-code-state authority user-code))

(defn device-approve!
  "Approves a pending Runner device grant for one account.

  Binds the Runner to the account (first owner wins) and marks the grant
  approved in one transaction.

  Parameters:
  - `authority` — authority handle from `open!`.
  - `uid` — user id of the approving, signed-in account.
  - `user-code` — the short code shown in the Runner; trimmed and upper-cased
    before lookup.

  Returns: `{:approved true}`.

  Throws `ex-info` 403 `:account_disabled` for an inactive approver, 400
  `:invalid_device_code` when the code is unknown or expired, 409
  `:already_approved` when it was approved before, and 409
  `:runner_owned_by_another_user` when the Runner belongs to another account."
  [authority uid user-code]
  (account/device-approve! authority uid user-code))

(defn device-poll!
  "Polls a Runner device grant and, once approved, issues its credential.

  Parameters:
  - `authority` — authority handle from `open!`.
  - `device-code` — raw device code returned by `device-start!`.

  Returns: `{:token raw-credential :id credential-id :user_id uid :runner_id
  runner-id :account runner-account :handoff_ticket raw-ticket
  :desktop_completion_uri ...}`; the grant is consumed, so this returns at most
  once.

  Throws `ex-info` 400 `:invalid_device_code` when the code is unknown, expired
  or already consumed, 202 `:authorization_pending` while approval is missing,
  and 403 `:account_disabled` when the approving account was disabled."
  [authority device-code]
  (account/device-poll! authority device-code))

(defn desktop-session-start!
  "Asks for browser confirmation of an already credentialed Runner.

  Does not rotate the Runner credential; it only records a grant the Runner's
  browser owner must confirm.

  Parameters:
  - `authority` — authority handle from `open!`.
  - `token` — raw Runner credential of the requesting Runner.

  Returns: `{:grant_code raw-token :user_code short-code :verification_uri ...
  :verification_uri_complete ... :interval 2 :expires_in seconds}`.

  Throws `ex-info` 401 `:authentication_required` for an unknown or revoked
  credential."
  [authority token]
  (account/desktop-session-start! authority token))

(defn desktop-session-confirmation
  "Reads the confirmation model for one desktop session grant, for its owner.

  Read-only: neither confirms nor consumes the grant.

  Parameters:
  - `authority` — authority handle from `open!`.
  - `uid` — user id of the signed-in browser account.
  - `grant` — raw `:grant_code` from `desktop-session-start!`.

  Returns: `{:user_code short-code :confirmed boolean}`.

  Throws `ex-info` 400 `:invalid_session_grant` when the grant is unknown or
  expired, 403 `:account_disabled` for an inactive owner, and 403
  `:runner_owner_required` when the browser account is not the Runner's owner."
  [authority uid grant]
  (account/desktop-session-confirmation authority uid grant))

(defn desktop-session-confirm!
  "Confirms one desktop session grant from its Runner's browser owner.

  Parameters:
  - `authority` — authority handle from `open!`.
  - `uid` — user id of the signed-in browser account.
  - `grant` — raw `:grant_code` from `desktop-session-start!`.

  Returns: `{:confirmed true}`.

  Throws the `desktop-session-confirmation` errors, plus 409
  `:already_confirmed` when the grant is already confirmed."
  [authority uid grant]
  (account/desktop-session-confirm! authority uid grant))

(defn desktop-session-poll!
  "Polls a desktop session grant and, once confirmed, issues a handoff ticket.

  Parameters:
  - `authority` — authority handle from `open!`.
  - `grant` — raw `:grant_code` from `desktop-session-start!`.

  Returns: `{:handoff_ticket raw-ticket :desktop_completion_uri ...}`; the
  confirmed grant is consumed, so this returns at most once.

  Throws `ex-info` 400 `:invalid_session_grant` when the grant is unknown,
  expired or already consumed, 202 `:authorization_pending` while unconfirmed,
  and 403 `:account_disabled` for an inactive owner."
  [authority grant]
  (account/desktop-session-poll! authority grant))

(defn complete-handoff!
  "Redeems one desktop handoff ticket for a browser session.

  Parameters:
  - `authority` — authority handle from `open!`.
  - `ticket` — raw handoff ticket from `device-poll!` or
    `desktop-session-poll!`.

  Returns: session map `{:token :id :user_id :expires_at :return_to}` with
  `:return_to` always `\"/\"`.

  Throws `ex-info` 400 `:invalid_grant` when the ticket is blank, unknown,
  expired or already consumed — a missing and an expired ticket are the same
  failure."
  [authority ticket]
  (account/complete-handoff! authority ticket))

;; HTTP identity helpers and the account/admin Ring handler.
(defn handler
  "Serves the account, sign-in and admin routes over Ring.

  Returns nil for an unmatched path, so the host can compose other handlers
  after it. Responses are JSON except the small sign-in and Runner-approval
  pages, which are HTML owned by this namespace. A write requires an exact
  `Origin` match against the configured origin, except the unauthenticated
  native Runner start/poll endpoints, which reject cookies instead.

  Parameters:
  - `authority` — authority handle from `open!`.
  - `request` — Ring request map; `:uri`, `:request-method`, `:query-string`,
    `:headers` (`origin`, `cookie`, `authorization`, `content-type`), and a
    JSON or form-encoded `:body` are read.

  Returns: Ring response map `{:status :headers :body}` for a matched route, or
  nil for an unmatched one.

  Errors are rendered as `{:error {:code \"...\"}}` with the status the
  authority attached: 400 `invalid_request` for malformed input, 403
  `invalid_origin` / `native_request_required`, 405 `method_not_allowed`, and
  the 4xx/5xx codes of the flow functions above, with 500 `internal_error` for
  anything unexpected."
  [authority request]
  (http/handler authority request))

(defn same-origin?
  "Tests a request's `Origin` header against the authority's configured origin.

  Strict: a missing header, the literal `null`, and a sibling origin all fail.
  The trusted host configuration is the comparison, never a client-supplied
  `Host`/`X-Forwarded-Host`.

  Parameters:
  - `authority` — authority handle from `open!`.
  - `request` — Ring request map; only `[:headers \"origin\"]` is read.

  Returns: true only for an exact match."
  [authority request]
  (http/same-origin? authority request))

(defn require-origin!
  "Rejects a request whose `Origin` does not match the configured origin.

  Parameters:
  - `authority` — authority handle from `open!`.
  - `request` — Ring request map.

  Returns: nil when `same-origin?` holds.

  Throws `ex-info` 403 `:invalid_origin` otherwise."
  [authority request]
  (http/require-origin! authority request))

(defn browser-identity!
  "Requires a trusted browser identity for one request.

  Parameters:
  - `authority` — authority handle from `open!`.
  - `request` — Ring request map; the `server-session` cookie is read.

  Returns: the `browser-identity` map.

  Throws `ex-info` 401 `:authentication_required` when the cookie is missing,
  unknown, expired, or belongs to a disabled account."
  [authority request]
  (http/browser-identity! authority request))

(defn browser-ws-identity!
  "Requires a same-origin browser identity, for WebSocket upgrades.

  Parameters:
  - `authority` — authority handle from `open!`.
  - `request` — Ring request map.

  Returns: the `browser-identity` map.

  Throws `ex-info` 403 `:invalid_origin` for a cross-origin upgrade, then the
  `browser-identity!` 401 `:authentication_required`."
  [authority request]
  (http/browser-ws-identity! authority request))

(defn runner-identity!
  "Requires a trusted Runner identity for one request.

  Parameters:
  - `authority` — authority handle from `open!`.
  - `request` — Ring request map; the `authorization: Bearer` header is read and
    must be a `[A-Za-z0-9_-]+` token.

  Returns: the `runner-identity` map.

  Throws `ex-info` 401 `:authentication_required` when the header is missing,
  malformed, or resolves to a revoked credential or disabled account."
  [authority request]
  (http/runner-identity! authority request))

(defn cookie-token
  "Reads one cookie value from a Ring request.

  Parameters:
  - `request` — Ring request map; only the `cookie` header is read.
  - `cookie-name` — exact cookie name to look for.

  Returns: the cookie's raw value, or nil when the header or the cookie is
  absent. The value is not decoded, so it is exactly what the client sent."
  [request cookie-name]
  (http/cookie-token request cookie-name))

;; Outbound adapters.
(defn sender
  "Builds the Resend HTTPS mail adapter used by `request-magic!`.

  Acceptance means enqueued in this process, not durable delivery. The adapter
  never logs the recipient, token, link, or provider body, and reports provider
  failures only as the stable code `:email_delivery_failed`.

  Parameters:
  - `config` — adapter configuration map:
    - `:from` — required; sender address.
    - `:api-key` — required; Resend API key, resolved by the host and never
      from HTTP input.
    - `:on-error` — optional; function of one keyword error code; defaults to
      ignoring it.

  Returns: `{:send! adapter-send! :shutdown! teardown}` where `adapter-send!`
  accepts `{:to address :url link}` (`:expires-at` is accepted and ignored) and
  returns true when the message was queued, false when the bounded queue
  rejected it, and `shutdown!` stops queued work.

  Throws `ex-info` with `:code :invalid_configuration` when `:from` or
  `:api-key` is blank."
  [config]
  (email/sender config))

(defn github-adapter
  "Builds the GitHub OAuth adapter used as the authority's `:github-identity!`.

  Uses the JDK HTTP client with redirects disabled and never logs response
  bodies.

  Parameters:
  - `config` — adapter configuration map:
    - `:origin` — required; this instance's origin, used for the redirect URI.
    - `:client-id` — required; GitHub OAuth client id.
    - `:client-secret` — required; GitHub OAuth client secret, resolved by the
      host.

  Returns: function of one OAuth `code` returning the GitHub numeric id as a
  string.

  Throws `ex-info` with `:code :invalid_configuration` when a key is blank; the
  returned function throws `ex-info` with `:code :github_exchange_failed` when
  GitHub rejects the exchange or the response carries no usable id."
  [config]
  (github/adapter config))
