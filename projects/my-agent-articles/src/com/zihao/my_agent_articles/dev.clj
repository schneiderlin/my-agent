(ns com.zihao.my-agent-articles.dev
  "Local Ring preview. Production keeps serving the static article export."
  (:require [clojure.java.io :as io]
            [clojure.string :as str]
            [com.zihao.my-agent-articles.content :as content]
            [com.zihao.my-agent-articles.export :as export]))

(defn- revision [root stylesheet]
  (let [files (filter #(and (.isFile %) (str/ends-with? (.getName %) ".md"))
                      (file-seq root))]
    (str (hash (mapv (juxt str #(.lastModified %) #(.length %))
                     (sort (conj (vec files) stylesheet)))))))

(defn wrap-articles [handler {:keys [article-content-root origin]}]
  (let [root (io/file article-content-root)
        stylesheet (io/file (io/resource "public/articles-assets/styles.css"))]
    (fn [{:keys [uri request-method] :as request} respond raise]
      (let [[_ slug] (re-matches #"/articles(?:/([a-z0-9-]+))?/?" uri)]
        (cond
          (and (= request-method :get) (= uri "/articles/_revision"))
          (respond {:status 200
                    :headers {"content-type" "text/plain; charset=utf-8"
                              "cache-control" "no-store"}
                    :body (revision root stylesheet)})

          (and (#{:get :head} request-method)
               (or slug (= uri "/articles") (= uri "/articles/")))
          (try
            (let [stamp (revision root stylesheet)
                  articles (content/read-articles root)
                  article (when slug (some #(when (= slug (:slug %)) %) articles))
                  page (cond article :detail slug :not-found :else :index)
                  state {:page page :uri uri :articles articles :article article}
                  head (str "<script src=\"/articles-assets/dev-reload.js\" data-revision=\"" stamp "\" defer></script>")]
              (respond (cond-> (assoc-in (export/render-page state origin head)
                                         [:headers "cache-control"] "no-store")
                         (= page :not-found) (assoc :status 404)
                         (= request-method :head) (assoc :body nil))))
            (catch Exception e (raise e)))

          :else (handler request respond raise))))))
