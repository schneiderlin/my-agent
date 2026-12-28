(ns com.zihao.my-agent-articles.main
  (:require [com.zihao.my-agent-articles.surface :as surface]
            [re-frame.adapter.reagent :as reagent-adapter]
            [re-frame.core :as rf]
            [re-frame.ssr :as ssr]
            [reagent.core :as r]))

(defonce root (reagent-adapter/client-root))

(defn start! [render-demo]
  (rf/init! reagent-adapter/adapter)
  (let [mounted? (r/atom false)]
    ;; Keep the SSR slots empty until React has adopted the article markup.
    (surface/register! (fn [id index]
                         (when @mounted? (render-demo id index))))
    (rf/make-frame {:id :rf/default :platform :client})
    (when (ssr/hydrate! {:frame :rf/default :render-tree-fn #((rf/view :articles/page))})
      (let [page (r/create-class {:component-did-mount (fn [_] (reset! mounted? true))
                                  :reagent-render (fn [] [(rf/view :articles/page)])})]
        (reagent-adapter/render!
         root
         [rf/frame-provider {:frame :rf/default} [page]]
         (.getElementById js/document "app")
         {:hydrate? true})))))
