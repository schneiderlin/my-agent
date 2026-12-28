(ns com.zihao.my-agent-articles.export
  (:require [clojure.edn :as edn]
            [clojure.java.io :as io]
            [clojure.string :as str]
            [com.zihao.my-agent-articles.content :as content]
            [com.zihao.my-agent-articles.surface :as surface]
            [re-frame.core :as rf]
            [re-frame.ssr :as ssr]
            [re-frame.ssr.ring :as ssr-ring])
  (:gen-class))

(defn- escape-html [x]
  (str/escape (str x) {\& "&amp;" \< "&lt;" \> "&gt;" \" "&quot;"}))

(defn render-page [state base-url extra-head]
  (rf/init! ssr/adapter)
  (surface/register! nil)
  (let [state (cond-> state
                (= :detail (:page state))
                (assoc :markdown-presentation
                       (-> "my-agent-articles/folio-markdown.edn" io/resource slurp edn/read-string)))
        title (if-let [article (:article state)]
                (str (:title article) " — My Agent") "Articles — My Agent")
        description (or (some-> state :article :description) "Notes and demonstrations from My Agent.")
        canonical (str base-url (:uri state))
        handler (ssr-ring/ssr-handler
                 {:initial-events [[:articles/initialize state]]
                  :root-view (fn [] ((rf/view :articles/page)))
                  :payload [:articles/page :articles/state]
                  :head (str "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">"
                             "<title>" (escape-html title) "</title>"
                             "<meta name=\"description\" content=\"" (escape-html description) "\">"
                             "<link rel=\"canonical\" href=\"" (escape-html canonical) "\">"
                             "<meta property=\"og:title\" content=\"" (escape-html title) "\">"
                             "<meta property=\"og:description\" content=\"" (escape-html description) "\">"
                             "<meta property=\"og:url\" content=\"" (escape-html canonical) "\">"
                             "<link rel=\"alternate\" type=\"application/rss+xml\" href=\"/articles/feed.xml\">"
                             "<link rel=\"stylesheet\" href=\"/styles/my-agent-reset.css\">"
                             "<link rel=\"stylesheet\" href=\"/agent-chat/styles.css\">"
                             "<link rel=\"stylesheet\" href=\"/styles/stylex.css\">"
                             "<link rel=\"stylesheet\" href=\"/articles-assets/styles.css\">"
                             "<script src=\"/styles/my-agent-stylex.js\"></script>"
                             extra-head)
                  :script-src "/articles-assets/main.js"})]
    (handler {:request-method :get :uri "/articles"})))

(defn- sitemap [base-url articles]
  (str "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
       "<urlset xmlns=\"http://www.sitemaps.org/schemas/sitemap/0.9\">"
       "<url><loc>" (escape-html (str base-url "/")) "</loc></url>"
       (apply str (map #(str "<url><loc>" (escape-html (str base-url "/articles/" (:slug %)))
                             "</loc><lastmod>" (:date %) "</lastmod></url>") articles))
       "</urlset>"))

(defn- feed [base-url articles]
  (str "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
       "<rss version=\"2.0\"><channel><title>My Agent Articles</title><link>"
       (escape-html (str base-url "/")) "</link><description>Notes and demonstrations from My Agent.</description>"
       (apply str (map #(str "<item><title>" (escape-html (:title %)) "</title><link>"
                             (escape-html (str base-url "/articles/" (:slug %)))
                             "</link><guid>" (escape-html (str base-url "/articles/" (:slug %)))
                             "</guid><description>" (escape-html (:description %)) "</description></item>") articles))
       "</channel></rss>"))

(defn export!
  ([output content-root js-root]
   (export! output content-root js-root "https://my-agent.chat"))
  ([output content-root js-root base-url]
   (let [base-url (str/replace base-url #"/$" "")
         articles (content/read-articles content-root)
         pages (into [{:path "articles/index.html"
                       :state {:page :index :uri "/" :articles articles}}
                      {:path "articles/404/index.html"
                       :state {:page :not-found :uri "/articles/404"}}]
                     (map (fn [article]
                            {:path (str "articles/" (:slug article) "/index.html")
                             :state {:page :detail
                                     :uri (str "/articles/" (:slug article))
                                     :article article}})) articles)]
     (doseq [{:keys [path state]} pages]
       (let [target (io/file output path) result (render-page state base-url nil)]
         (io/make-parents target)
         (spit target (:body result))))
     (spit (io/file output "articles/sitemap.xml") (sitemap base-url articles))
     (spit (io/file output "articles/feed.xml") (feed base-url articles))
     (let [asset-root (io/file output "articles-assets")]
       (.mkdirs asset-root)
       (io/copy (io/file js-root "main.js") (io/file asset-root "main.js"))
       (with-open [input (io/input-stream (io/resource "public/articles-assets/styles.css"))]
         (io/copy input (io/file asset-root "styles.css"))))
     {:articles (count articles) :output (.getCanonicalPath (io/file output))})))

(defn -main [& [output content-root js-root base-url]]
  (println (pr-str (export! (or output "bases/my-agent-web/resources/public")
                            (or content-root "content/my-agent/articles")
                            (or js-root "bases/my-agent-articles/resources/public/articles-assets")
                            (or base-url "https://my-agent.chat")))))
