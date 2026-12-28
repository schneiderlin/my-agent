(ns com.zihao.my-agent-articles.site
  (:require [com.zihao.my-agent-articles.main :as articles]
            [com.zihao.my-agent-web.rf2.ui.thread-collaboration.scenes :as collaboration]
            [re-frame.core :as rf]
            [reagent.core :as r]))

(def ^:private demos
  (into {} (map (fn [{:keys [id] :as scene}]
                  [(str "thread-collaboration-" (name id)) scene]))
        collaboration/scenes))

(defn- scene-host [{:keys [id initial-events component args]} index]
  (let [frame* (r/atom nil)]
    (r/create-class
     {:component-did-mount
      (fn [_]
        (reset! frame* (rf/make-frame {:id (keyword "article-demo" (str (name id) "-" index))
                                       :initial-events initial-events})))
      :component-will-unmount
      (fn [_]
        (when-let [frame @frame*] (rf/destroy-frame! frame)))
      :reagent-render
      (fn [_ _]
        (when-let [frame @frame*]
          [rf/frame-provider {:frame frame}
           [(rf/view component) args]]))})))

(defn ^:export main []
  (articles/start! (fn [id index]
                     (when-let [scene (get demos id)]
                       [scene-host scene index]))))

(defn ^:dev/after-load reload-page!
  "Reload the server HTML and the replacement client code together."
  []
  (.reload js/location))
