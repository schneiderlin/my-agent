(ns com.zihao.my-agent-web.rf2.route
  (:require
   [clojure.string :as str]
   [com.zihao.re-frame-component.interface :as rfc]))

(def chat-page-id :pages/chat)
(def spaces-page-id :pages/spaces)
(def items-page-id :pages/items)
(def providers-page-id :pages/providers)
(def agent-config-page-id :pages/agent-config)
(def settings-page-id :pages/settings)
(def admin-page-id :pages/admin)
(def admin-thread-index-page-id :pages/admin-thread-index)
(def admin-threads-page-id :pages/admin-threads)
(def knowledge-graph-page-id :pages/knowledge-graph)

(defn settings-page? [page-id]
  (contains? #{settings-page-id providers-page-id agent-config-page-id} page-id))

(def general-settings-section-id :settings/general)
(def knowledge-settings-section-id :settings/knowledge)
(def account-settings-section-id :settings/account)
(def appearance-settings-section-id :settings/appearance)
(def agent-settings-section-id :settings/agent)
(def agents-settings-section-id :settings/agents)
(def plugins-settings-section-id :settings/plugins)
(def providers-settings-section-id :settings/providers)
(def current-machine-settings-section-id :settings/current-machine)

(def route-path [:ui :route])

(def ^:private static-paths
  #{"/" "/app" "/providers" "/agent-config" "/settings" "/settings/account"
    "/settings/general" "/settings/knowledge"
    "/settings/appearance" "/settings/agent" "/settings/agents" "/settings/providers"
    "/settings/current-machine" "/settings/plugins" "/admin" "/admin/threads"
    "/knowledge-graph" "/spaces" "/items"})

(defn- decode-component
  [value]
  #?(:clj (java.net.URLDecoder/decode (str value) "UTF-8")
     :cljs (js/decodeURIComponent (str/replace (str value) "+" " "))))

(defn- encode-component
  [value]
  #?(:clj (java.net.URLEncoder/encode (str value) "UTF-8")
     :cljs (js/encodeURIComponent (str value))))

(defn location-parts
  [location]
  (let [[pathname query-string] (str/split (str (or location "/")) #"\?" 2)
        query (->> (str/split (or query-string "") #"&")
                   (keep (fn [part]
                           (when-not (str/blank? part)
                             (let [[key value] (str/split part #"=" 2)]
                               [(keyword (decode-component key))
                                (decode-component (or value ""))]))))
                   (into {}))]
    {:pathname (if (str/blank? pathname) "/" pathname)
     :query query}))

(defn normalize-pathname
  [pathname]
  (let [pathname (str (or pathname "/"))]
    (if (empty? pathname) "/" pathname)))

(defn page-id-for-path
  [location]
  (let [pathname (:pathname (location-parts location))
        segments (->> (str/split (normalize-pathname pathname) #"/")
                      (remove empty?)
                      vec)]
    (cond
      (and (<= 4 (count segments) 5)
           (= ["admin" "accounts"] (subvec segments 0 2))
           (= "threads" (nth segments 3 nil))) admin-threads-page-id
      :else
      (case pathname
        "/providers" providers-page-id
        "/agent-config" agent-config-page-id
        "/settings" settings-page-id
        "/settings/general" settings-page-id
        "/settings/knowledge" settings-page-id
        "/settings/account" settings-page-id
        "/settings/appearance" settings-page-id
        "/settings/agent" settings-page-id
        "/settings/agents" settings-page-id
        "/settings/plugins" settings-page-id
        "/settings/providers" settings-page-id
        "/settings/current-machine" settings-page-id
        "/admin" admin-page-id
        "/admin/threads" admin-thread-index-page-id
        "/knowledge-graph" knowledge-graph-page-id
        "/spaces" spaces-page-id
        "/items" items-page-id
        chat-page-id))))

(defn internal-path?
  "True only for routes the My Agent SPA can resolve without a Server 404."
  [location]
  (let [pathname (:pathname (location-parts location))
        segments (->> (str/split (normalize-pathname pathname) #"/")
                      (remove empty?)
                      vec)]
    (or (contains? static-paths pathname)
        (and (<= 4 (count segments) 5)
             (= ["admin" "accounts"] (subvec segments 0 2))
             (= "threads" (nth segments 3 nil))))))

(defn route-params-for-path
  [location]
  (let [pathname (:pathname (location-parts location))
        segments (->> (str/split (normalize-pathname pathname) #"/")
                      (remove empty?)
                      vec)]
    (when (= admin-threads-page-id (page-id-for-path pathname))
      {:user-id (nth segments 2)
       :thread-id (nth segments 4 nil)})))

(defn admin-threads-path
  ([user-id]
   (str "/admin/accounts/" user-id "/threads"))
  ([user-id thread-id]
   (str (admin-threads-path user-id) "/" thread-id)))

(defn with-query
  [pathname query]
  (let [query-string (->> query
                          (remove (fn [[_ value]] (or (nil? value) (str/blank? (str value)))))
                          (sort-by (comp name key))
                          (map (fn [[key value]]
                                 (str (encode-component (name key)) "=" (encode-component value))))
                          (str/join "&"))]
    (if (str/blank? query-string) pathname (str pathname "?" query-string))))

(defn admin-thread-index-path
  ([] "/admin/threads")
  ([query] (with-query "/admin/threads" query)))

(defn admin-thread-index-return-path
  [value]
  (when (and (string? value)
             (= "/admin/threads" (:pathname (location-parts value))))
    value))

(defn settings-section-for-path
  [pathname]
  (case pathname
    ("/settings" "/settings/general") general-settings-section-id
    "/settings/knowledge" knowledge-settings-section-id
    "/providers" providers-settings-section-id
    "/agent-config" agent-settings-section-id
    "/settings/agent" agent-settings-section-id
    "/settings/agents" agents-settings-section-id
    "/settings/plugins" plugins-settings-section-id
    "/settings/providers" providers-settings-section-id
    "/settings/current-machine" current-machine-settings-section-id
    "/settings/appearance" appearance-settings-section-id
    account-settings-section-id))

(defn settings-section-href
  [section-id]
  (case section-id
    :settings/general "/settings/general"
    :settings/knowledge "/settings/knowledge"
    :settings/agent "/settings/agent"
    :settings/agents "/settings/agents"
    :settings/plugins "/settings/plugins"
    :settings/providers "/settings/providers"
    :settings/current-machine "/settings/current-machine"
    :settings/appearance "/settings/appearance"
    "/settings/account"))

(defn route-state
  [location]
  (let [{:keys [pathname query]} (location-parts location)
        pathname (normalize-pathname pathname)]
    {:pathname pathname
     :query query
     :page-id (page-id-for-path pathname)
     :params (route-params-for-path pathname)
     :settings-section-id (settings-section-for-path pathname)}))

(defn route
  [db]
  (or (get-in db route-path) (route-state "/")))

(defn- settings-entry? [section available? reason previous next-route]
  (let [shared-route #(when % (assoc % :id (:page-id %) :path (:pathname %)))
        {:keys [entering-scope? reactivate? scope]}
        (rfc/router-activation-transition {:reason reason
                                           :previous-route (shared-route previous)
                                           :route (shared-route next-route)
                                           :scope-fn :settings-section-id})]
    (and available? (= section scope)
         (or entering-scope? reactivate?))))

(def agents-entry? (partial settings-entry? agents-settings-section-id))
(def plugins-entry? (partial settings-entry? plugins-settings-section-id))
