(ns com.zihao.my-agent-articles.surface
  (:require [clojure.string :as str]
            [com.zihao.agent-rf2-chat-surface.interface :as chat]
            [com.zihao.my-agent-classic-ui.interface.article :as article]
            [com.zihao.markdown-rendering.interface :as markdown]
            [re-frame.core :as rf]))

(def diff-request-key "article-diff-context")

(def diff-fixture
  {:status :ready
   :review-diff
   {:version 2 :renderer :difftastic
    :header [{:text "src/greeting.clj" :role :meta}]
    :rows [{:kind :line :left [{:text "37  " :role :line-number} {:text "(defn greet [name]"}]
            :right [{:text "37  " :role :line-number} {:text "(defn greet [name]"}]}
           {:kind :line :changed? true
            :left [{:text "38  " :role :line-number} {:text "  (str \"Hello \" name))" :role :remove}]
            :right [{:text "38  " :role :line-number} {:text "  (str \"Hello, \" name \"!\"))" :role :add}]}
           {:kind :gap :id "gap-tail" :trailing? true
            :left-start 39 :right-start 39 :left-count 28 :right-count 28}]}})

(defn- source-lines [changed-line]
  (str/join "\n"
            (map (fn [line]
                   (cond
                     (= 37 line) "(defn greet [name]"
                     (= 38 line) changed-line
                     :else (str "; helper context line " line)))
                 (range 1 67))))

(def ui-diff
  {:old (source-lines "  (str \"Hello \" name))")
   :new (source-lines "  (str \"Hello, \" name \"!\"))")})

(defn- demo-view []
  (let [state @(rf/subscribe [:articles/state])
        context (get (chat/conversation-diff-context state) diff-request-key {})]
    [:section.article-demo {:aria-label "Interactive diff example"}
     [:div.article-demo__label "INTERACTIVE EXAMPLE"]
     [:div.agent-chat
      (article/conversation-diff
       ui-diff diff-fixture context diff-request-key
       #?(:cljs (let [dispatch (:dispatch (rf/capture-frame))]
                  (fn [[id & args]]
                    (dispatch (into [id {:root-path [:articles/state]}] args))))
          :clj nil))]]))

(defn- block-view [render-demo presentation index {:keys [type id hiccup]}]
  (case type
    :demo (if (= id "diff-context")
            [(rf/view :articles/diff-demo)]
            [:div.article-demo {:data-article-demo id}
             (when render-demo (render-demo id index))])
    :markdown [:div.article-prose (:markdown-content presentation)
               (markdown/render hiccup {:presentation presentation
                                        ;; The server has already normalized public article links.
                                        :render-link (fn [{:keys [attrs children]}]
                                                       (into [:a attrs] children))})]
    nil))

(defn- page-view [render-demo {:keys [page articles article markdown-presentation]}]
  [:div.articles-site {:style article/style}
   [:header.articles-masthead
    [:a.articles-brand {:href "/"} "MY AGENT"]
    [:nav [:a {:href "/login"} "Sign in"]]]
   [:main
    (case page
      :index
      [:section.articles-index
       [:h1 "Articles"]
       [:p.articles-lede "Product notes, implementation details, and small interactive demonstrations."]
       [:ol.article-list
        (for [{:keys [slug title date description]} articles]
          ^{:key slug}
          [:li [:a {:href (str "/articles/" slug)}
                [:time date] [:h2 title]
                (when (seq description) [:p description])]])]]

      :detail
      [:article.article-page
       [:a.article-back {:href "/articles"} "← All articles"]
       [:header [:time (:date article)] [:h1 (:title article)]
        (when (seq (:description article)) [:p (:description article)])]
       (into [:div.article-body] (map-indexed (partial block-view render-demo markdown-presentation)) (:blocks article))]

      [:section.articles-index
       [:h1 "Article not found"]
       [:p.articles-lede "This article is not published. Return to the article index to keep reading."]
       [:a.article-back {:href "/articles"} "← All articles"]])]
   (when (= page :index)
     [:footer {:style {:padding "0 28px 24px" :text-align "center" :font-size "14px"}}
      [:a.article-back {:href "https://beian.miit.gov.cn/" :style {:margin-bottom 0}}
       "粤ICP备2026189818号"]])])

(defn register! [render-demo]
  #?(:clj
     (rf/reg-event :articles/initialize {:platforms #{:server}}
                   (fn [{:keys [db]} [_ page-state]]
                     {:db (assoc db :articles/page page-state :articles/state {})})))
  (rf/reg-sub :articles/page (fn [db _] (:articles/page db)))
  (rf/reg-sub :articles/state (fn [db _] (:articles/state db)))
  (rf/reg-view* :articles/diff-demo demo-view)
  (rf/reg-view* :articles/page (fn [] (page-view render-demo @(rf/subscribe [:articles/page]))))
  :ok)
