(ns com.zihao.my-agent-minimal-ui.conversation.media
  (:require [clojure.string :as str]
            [com.zihao.re-frame-component.interface.controls :as control]))

(defn previews [items]
  (when (seq items)
    [:div.minimal-chat__media
     (for [{:keys [id mime url download-url download-label label]} items]
       ^{:key id}
       [:figure {:data-media-id id :style {:margin 0}}
        (cond
          (str/starts-with? mime "video/")
          [:video {:controls true :plays-inline true :preload "metadata" :src url
                   :aria-label label :style {:max-width "100%" :max-height "60dvh"}}]
          (str/starts-with? mime "image/")
          [control/link {:href url :target "_blank"}
           [:img {:src url :alt label :style {:max-width "100%" :max-height "60dvh"}}]])
        [:figcaption [control/link {:href (or download-url url) :download true}
                      (or download-label "Download")]]])]))
