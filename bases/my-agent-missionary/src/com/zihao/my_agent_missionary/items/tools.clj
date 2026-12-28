(ns com.zihao.my-agent-missionary.items.tools
  (:require [com.zihao.my-agent-missionary.items.model :as model]
            [missionary.core :as m]))

(def ^:private text-field {"type" "string"})
(def ^:private strings-field {"type" "array" "items" text-field})
(def ^:private operations
  ["create" "edit" "comment" "edit-comment" "link" "unlink" "ask" "cancel" "close" "reopen"])

(def read-tool
  {:name "item_read"
   :description "List the owner's 40 most recently updated personal tickets, or pass item (ID) for its current version and last 20 activities."
   :input-schema {"type" "object" "properties" {"item" text-field}}})

(def write-tool
  {:name "item_write"
   :description (str "Update one personal ticket without sending a chat message. Supply item ID except for create. "
                     "Create takes title; edit replaces title, description and labels with the current version. "
                     "Comment and ask take body. Ask is asynchronous; recommended must match a choice. "
                     "Cancel takes a question ID in ref. Edit-comment takes ref, version and body. "
                     "Link/unlink take kind and target (ID, URL, or 'self' for this thread). Close cancels pending questions.")
   :input-schema {"type" "object" "required" ["op"]
                  "properties" {"op" {"type" "string" "enum" operations}
                                "item" text-field "title" text-field "description" text-field "labels" strings-field
                                "version" {"type" "integer"} "ref" text-field "body" text-field
                                "choices" strings-field "recommended" text-field
                                "kind" {"type" "string" "enum" ["url" "item" "thread"]} "target" text-field}}})

(def definitions [read-tool write-tool])
(def tool-names (set (map :name definitions)))

(defn- command [thread args]
  (let [{:keys [op kind target] :as data}
        (into {} (for [field (keys (get-in write-tool [:input-schema "properties"]))
                       :let [k (keyword field) v (get args field (get args k))]
                       :when (some? v)] [k v]))]
    (model/valid! (some #{op} operations))
    (cond-> (if (= op "create") (merge {:description "" :labels []} data) data)
      (and (= kind "thread") (= target "self")) (assoc :target thread))))

(defn tasks [{:keys [agent!]} thread handle {:keys [user-id collaboration agent-definition]}]
  (let [enabled (into #{} (keep #(when-not (:runner-plugin-id %) (:name %))) (:tools agent-definition))]
    (when-not (or (:space collaboration) (= :conversation (:kind collaboration)))
      (select-keys
        {"item_read" (fn [_ {:keys [args]}]
                       (m/via m/blk
                         (agent! user-id thread collaboration handle nil
                                 (if-some [id (get args "item" (:item args))] {:op "read" :item id} {:op "list"}))))
         "item_write" (fn [{:keys [turn round]} {:keys [id args]}]
                        (m/via m/blk
                          (let [{:keys [op version] :as data} (command thread args)
                                result (agent! user-id thread collaboration handle [turn round id] data)]
                            (case op
                              ("create" "comment") (assoc result :version 1)
                              ("edit" "edit-comment") (assoc result :version (inc version))
                              result))))}
        enabled))))
