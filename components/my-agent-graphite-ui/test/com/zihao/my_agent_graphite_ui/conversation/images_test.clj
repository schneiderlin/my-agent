(ns com.zihao.my-agent-graphite-ui.conversation.images-test
  (:require
   [clojure.test :refer [deftest is]]
   [com.zihao.my-agent-graphite-ui.conversation.render :as shared]))

(defn- nodes
  [node]
  (tree-seq #(or (vector? %) (seq? %)) seq node))

(defn- attrs-for-action
  [hiccup action]
  (some #(when (and (map? %)
                    (= action (:data-action %)))
           %)
        (nodes hiccup)))

(deftest history-image-links-to-full-size-asset
  (let [attrs (attrs-for-action
               (shared/render-user-images
                [{:asset-id "asset-1" :alt "diagram.png"}])
               "image/open-original")]
    (is (= "/api/assets/asset-1/raw" (:href attrs)))
    (is (= "_blank" (:target attrs)))
    (is (= "noopener noreferrer" (:rel attrs)))))

(deftest history-image-metadata-and-stable-key-use-canonical-id
  (let [node (shared/render-user-images [{:asset-id "asset-1" :alt "image.png"}])
        thumbnail (first (nth node 2))
        img (first (filter #(and (vector? %) (= :img (first %))) (nodes node)))]
    (is (= "asset-1-image.png" (:key (meta thumbnail))))
    (is (= "/api/assets/asset-1/raw" (get-in img [1 :src])))
    (is (= "image.png" (get-in img [1 :alt])))
    (is (= "lazy" (get-in img [1 :loading])))
    (is (= 1 (count (filter #{"image.png"} (nodes node)))))))

(deftest history-image-without-id-keeps-filename-placeholder
  (let [node (shared/render-user-images [{:alt "image.png"}])]
    (is (nil? (attrs-for-action node "image/open-original")))
    (is (not-any? #(and (vector? %) (= :img (first %))) (nodes node)))
    (is (some #(and (vector? %) (= :div (first %)) (= "image.png" (last %)))
              (nodes node))
        "The missing thumbnail itself shows the filename, independently of the caption.")))
