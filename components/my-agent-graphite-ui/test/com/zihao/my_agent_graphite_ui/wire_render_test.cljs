(ns com.zihao.my-agent-graphite-ui.wire-render-test
  (:require
   [clojure.test :refer [deftest is testing]]
   [com.zihao.agent-rf2-chat-surface.markdown :as markdown]
   [com.zihao.agent-rf2-chat-surface.wire :as wire]
   [com.zihao.my-agent-graphite-ui.conversation.render :as render]))

;; Wire key conversion itself is covered by `wire-test` on the JVM. These tests
;; stay on the wire -> render contract, which is what a real response feeds.

(deftest conversation-images-render-after-real-wire-parsing
  (doseq [item-type ["user" "tool"]]
    (testing (str item-type " images keep the render contract")
      (let [wire-payload {"thread_id" "thread-1"
                          "items" [{"type" item-type
                                    "step_id" "image-item"
                                    "content" "inspect"
                                    "tool" (when (= "tool" item-type) "view_media")
                                    "images" [{"asset_id" "upload-1" "alt" "image.png"}]}]}
            payload (wire/decode-value wire-payload)
            image (get-in payload [:items 0 :images 0])
            node (render/render {:active-thread-id "thread-1"
                                 :items (:items payload)})
            nodes (tree-seq coll? seq node)
            img (first (filter #(and (vector? %) (= :img (first %))) nodes))
            link (first (filter #(and (map? %) (= "image/open-original" (:data-action %))) nodes))]
        (is (= {:asset-id "upload-1" :alt "image.png"} image))
        (is (not (contains? image :asset_id)))
        (is (= "/api/assets/upload-1/raw" (get-in img [1 :src])))
        (is (= "image.png" (get-in img [1 :alt])))
        (is (= "/api/assets/upload-1/raw" (:href link)))
        (is (= "_blank" (:target link)))))))

(deftest markdown-content-renders-through-the-local-projection
  (let [payload (wire/decode-value
                 {"type" "assistant"
                  "step_id" "assistant-1"
                  "content" "Use `ls` for **listing**."})
        projected (markdown/project payload)
        node (render/render {:active-thread-id "thread-1" :items [projected]})
        nodes (tree-seq coll? seq node)]
    (is (some #(and (vector? %) (= :code (first %))) nodes))
    (is (some #(and (vector? %) (= :strong (first %))) nodes))
    (is (some #{"markdown"} (keep #(when (map? %) (:data-markdown %)) nodes))
        "the renderer marks the projected path, not a plain-text fallback")))

(deftest a-legacy-server-projection-no-longer-renders
  (let [payload (wire/decode-value
                 {"type" "assistant"
                  "step_id" "assistant-2"
                  "content" "**bold** text"
                  "content_render" {"format" "hiccup"
                                    "hiccup" ["div" ["p" "ignored"]]}})
        node (render/render {:active-thread-id "thread-1" :items [payload]})
        nodes (tree-seq coll? seq node)]
    (is (not-any? #(and (vector? %) (= :p (first %))) nodes)
        "the browser owns Markdown; a Server-shaped render tree is inert data")
    (is (some #(= "**bold** text" %) nodes))))
