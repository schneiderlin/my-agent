(ns com.zihao.my-agent-missionary.media-test
  (:require [clojure.test :refer [deftest is]]
            [com.zihao.agent-session.interface :as runtime]
            [missionary.core :as m]
            [next.jdbc :as jdbc]
            [com.zihao.agent-runner-server.interface :as runner]
            [com.zihao.my-agent-missionary.media :as media])
  (:import [java.nio.file Files]))

(deftest rejected-image-does-not-skip-its-sibling-or-end-the-thread
  (let [calls (atom []) histories (atom [])
        service (media/service {:images {:save! (fn [& _] (throw (AssertionError. "Unexpected save")))}})
        delivery {:execute-task (fn [key _ _]
                                  (m/sp (swap! calls conj (last key))
                                        {:kind "succeeded" :image {:name "a.png" :media_type "image/png"
                                                                   :data_base64 "!"}}))}
        session (runtime/start!
                  {:tool-task (runner/tool-task delivery {:session-id "test" :result->value (partial media/project! nil service "u")}
                                {"memory" (fn [_ _] (m/sp (swap! calls conj "b") "schema"))})
                   :round-task (fn [journal _]
                                 (m/sp (if (= 1 (count (swap! histories conj journal)))
                                         {:stop-reason "ToolUse" :content []
                                          :tool-calls [{:id "a" :name "render_media"} {:id "b" :name "memory"}]}
                                         {:stop-reason "Complete" :content [] :text "ok"})))})]
    (try
      (m/? ((:submit! session) "Render"))
      (m/? ((:submit! session) "Continue"))
      (m/? ((:stop! session)))
      (m/? (:result session))
      (is (= ["a" "b"] @calls))
      (is (= 3 (count @histories)))
      (is (re-find #"image unavailable" (:text (nth (second @histories) 2))))
      (is (= "schema" (:text (peek (second @histories)))))
      (is (= "Continue" (:text (peek (last @histories)))))
      (finally ((:shutdown! session))))))

(deftest durable-owned-images-and-repeatable-tool-projection
  (let [path (Files/createTempFile "product-media" ".sqlite" (make-array java.nio.file.attribute.FileAttribute 0))
        db (jdbc/get-datasource {:dbtype "sqlite" :dbname (str path)})
        image {:name "diagram.png" :media_type "image/png" :data_base64 "AQIDBA=="}]
    (try
      (let [service (media/service db)
            uploaded ((:upload! service) "alice" image)
            result {:kind "succeeded" :output "image" :image image}
            projected ((:tool-result! service) "alice" ["s" 2 3 "t"] result)
            again ((:tool-result! (media/service db)) "alice" ["s" 2 3 "t"] result)]
        (is (= projected again))
        (let [key ["s" 2 3 "t"]
              call {:name "view_media" :args {"path" (str "asset:" (:id uploaded))}}]
          (runner/initialize-deliveries! db)
          (runner/accept-delivery! db key {:runner-id "r"})
          (runner/complete-delivery! db key result)
          (is (= projected (media/project! db service "alice" key result)))
          (let [{:keys [phase result]} (runner/delivery-row db key)]
            (is (= :ack phase))
            (is (= projected result (media/project! db (media/service db) "alice" key result))))
          (is (= [uploaded] (:media ((media/asset-view service "alice" call)))))
          (is (thrown? Exception ((media/asset-view service "bob" call))))
          (is (nil? (media/asset-view service "alice" (assoc call :args {:path "./file.png"}))))
          (is (thrown? Exception ((media/asset-view service "alice" (assoc-in call [:args :scale] 2))))))
        (is (= "tool-790bc63fac6634ebff34b769c42f95d4ff087d638c913ff56ee5faa80c0fa001"
               (media/tool-image-id "alice" ["s" 2 3 "t"])
               (get-in projected [:media 0 :id])))
        (is (not= (:id uploaded) (get-in projected [:media 0 :id])))
        (is (= [image] (media/runner-images (:model-image! service) "alice" [uploaded])))
        ;; The model-facing read is the stored bytes: the model adapter decides
        ;; how one image becomes provider media.
        (let [model-read ((:model-image! (media/service db)) "alice" (:id uploaded))]
          (is (= [1 2 3 4] (vec (:bytes model-read))))
          (is (= uploaded (dissoc model-read :bytes))))
        (is (= :image_not_found
               (try ((:model-image! (media/service db)) "bob" (:id uploaded))
                    (catch clojure.lang.ExceptionInfo e (:code (ex-data e))))))
        (is (= [1 2 3 4] (vec (:bytes ((:read! service) "alice" (:id uploaded))))))
        (is (= :image_not_found
               (try ((:read! service) "bob" (:id uploaded))
                    (catch clojure.lang.ExceptionInfo e (:code (ex-data e))))))
        ;; The administrator read ignores ownership and still reports the owner.
        (let [any ((:read-any! service) (:id uploaded))]
          (is (= "alice" (:user-id any)))
          (is (= [1 2 3 4] (vec (:bytes any)))))
        (is (= :image_not_found
               (try ((:read-any! service) "nope")
                    (catch clojure.lang.ExceptionInfo e (:code (ex-data e))))))
        (is (not (contains? projected :image)))
        (is (= :image_conflict
               (try ((:tool-result! service) "alice" ["s" 2 3 "t"]
                      (assoc-in result [:image :data_base64] "BQ=="))
                    (catch clojure.lang.ExceptionInfo e (:code (ex-data e))))))
        ;; Upload and tool projection share bytes; the failed replay leaves none behind.
        (is (= 1 (count (jdbc/execute! db ["SELECT user_id FROM product_image_blobs"])))))
      (finally (Files/deleteIfExists path)))))

(deftest legacy-assets-share-bytes-only-within-an-account
  (let [path (Files/createTempFile "legacy-media" ".sqlite" (make-array java.nio.file.attribute.FileAttribute 0))
        db (jdbc/get-datasource {:dbtype "sqlite" :dbname (str path)})]
    (try
      (jdbc/execute! db ["CREATE TABLE product_images (
                           id TEXT PRIMARY KEY, user_id TEXT NOT NULL, name TEXT NOT NULL,
                           media_type TEXT NOT NULL, bytes BLOB NOT NULL)"])
      (jdbc/execute! db ["INSERT INTO product_images VALUES
                           ('a','alice','first.png','image/png',X'01'),
                           ('b','alice','second.gif','image/gif',X'01'),
                           ('c','bob','other.png','image/png',X'01'),
                           (NULL,'bob','broken.png','image/png',X'02')"])
      ;; SQLite allowed NULL text primary keys. An unaddressable asset must
      ;; abort the migration without losing even the malformed original.
      (is (thrown? java.sql.SQLException (media/service db)))
      (is (= ["01" "01" "01" "02"]
             (mapv (comp first vals) (jdbc/execute! db ["SELECT hex(bytes) FROM product_images ORDER BY rowid"]))))
      (jdbc/execute! db ["UPDATE product_images SET id='d' WHERE id IS NULL"])
      (let [uploaded ((:upload! (media/service db)) "alice"
                      {:name "first.png" :media_type "image/png" :data_base64 "AQ=="})
            service (media/service db)]
        (is (not= "a" (:id uploaded)))
        (is (= uploaded ((:describe! service) "alice" (:id uploaded))))
        (is (= ["first.png" "second.gif" "other.png"]
               (mapv #(-> ((:read-any! service) %) :name) ["a" "b" "c"])))
        (is (= {:id "b" :name "second.gif" :media_type "image/gif" :bytes [1]}
               (update ((:read! service) "alice" "b") :bytes vec)))
        (is (= [2] (vec (:bytes ((:read! service) "bob" "d")))))
        (is (= ["alice" "bob" "bob"]
               (mapv (comp first vals) (jdbc/execute! db ["SELECT user_id FROM product_image_blobs ORDER BY user_id"])))))
      (finally (Files/deleteIfExists path)))))

(deftest invalid-image-rejected-before-publication
  (let [path (Files/createTempFile "product-media-invalid" ".sqlite" (make-array java.nio.file.attribute.FileAttribute 0))
        db (jdbc/get-datasource {:dbtype "sqlite" :dbname (str path)})
        service (media/service db)]
    (try
      (doseq [[code image] [[:invalid_image {:name "x" :media_type "text/plain" :data_base64 "AQ=="}]
                           [:invalid_image {:name "x" :media_type "image/png" :data_base64 "?"}]
                           [:image_too_large {:name "x" :media_type "image/png" :data_base64 ""}]]]
        (is (= code
               (try ((:upload! service) "u" image)
                    (catch clojure.lang.ExceptionInfo e (:code (ex-data e)))))))
      (finally (Files/deleteIfExists path)))))
