(ns com.zihao.agent-rf2-chat-surface.link
  "Markdown link destinations classified on the client.

  An authored destination is a semantic action, not an arbitrary browser link.
  The shared renderer asks this namespace what a destination means and then
  chooses the element: an anchor the browser owns, an anchor the SPA navigates,
  a button that asks the host for a machine-local action, or inert text.

  Classification is presentation policy, so it is deliberately client-owned:
  only the client knows its own route table, whether it runs inside a native
  host, and which Thread workdir is active. Authorization stays at the command
  boundary instead - a native host accepts HTTP(S) only and resolves a
  workspace path against the Thread workdir - so a wrong or missing
  classification can only make a destination inert, never more capable.

  Destination syntax, not an upstream projection flag, is the whole input:
  every producer of a Markdown render tree has already kept one honest `:href`
  for each anchor, and no producer may be trusted to supply semantics it cannot
  verify."
  (:require [clojure.string :as str]))

(defn- host-prefix?
  "True when `url` opens with `prefix` and continues with a host boundary, so
   `http://localhost.evil.example` is not a loopback destination."
  [url prefix]
  (and (str/starts-with? url prefix)
       (let [next-char (nth url (count prefix) nil)]
         (or (nil? next-char)
             (contains? #{\: \/ \? \#} next-char)))))

(def ^:private loopback-prefixes
  ["http://localhost" "https://localhost"
   "http://127.0.0.1" "https://127.0.0.1"
   "http://[::1]" "https://[::1]"])

(defn- loopback-url?
  [url]
  (some #(host-prefix? url %) loopback-prefixes))

(defn- windows-absolute-path?
  [path]
  (and (<= 3 (count path))
       (= \: (nth path 1))
       (contains? #{\\ \/} (nth path 2))))

(defn- path-destination?
  "A destination that names a file rather than a network location. A leading
   `/` is reserved for application routes, so a machine-local file is authored
   as a `file://` URI; workdir-relative and Windows absolute paths stay implicit."
  [destination]
  (or (str/starts-with? (str/lower-case destination) "file:")
      (str/starts-with? destination "./")
      (str/starts-with? destination "../")
      (windows-absolute-path? destination)
      (not (str/includes? destination ":"))))

(defn destination-kind
  "The semantic kind of one Markdown destination:

   - `:external` complete HTTP(S) URL
   - `:local-service` HTTP(S) URL on the loopback interface
   - `:app-route` `/`-prefixed path; the host still decides whether it owns it
   - `:workspace-file` path on this machine: a `file://` URI, an absolute path, or
     a workdir-relative one
   - `:anchor` in-document `#fragment`
   - `:mailto` email address
   - `:unknown` anything the client refuses to act on

   `:unknown` covers every other scheme (`javascript:`, `vscode:`, ...) and
   protocol-relative `//host/path`, which belongs to the page's origin rather
   than to the product."
  [destination]
  (if-not (and (string? destination) (not (str/blank? destination)))
    :unknown
    (let [destination (str/trim destination)
          lower (str/lower-case destination)]
      (cond
        (str/starts-with? destination "#") :anchor
        (str/starts-with? destination "//") :unknown
        (str/starts-with? destination "/") :app-route
        (loopback-url? lower) :local-service
        (or (str/starts-with? lower "http://")
            (str/starts-with? lower "https://")) :external
        (str/starts-with? lower "mailto:") :mailto
        (path-destination? destination) :workspace-file
        :else :unknown))))
