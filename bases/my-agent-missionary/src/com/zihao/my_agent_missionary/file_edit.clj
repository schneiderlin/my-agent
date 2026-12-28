(ns com.zihao.my-agent-missionary.file-edit
  "Model-facing edit schemas, shared by ordinary files and Router memory."
  (:require [clojure.string :as str]))

(defn- tool [name description properties required]
  {:name name :description description
   :input-schema {"type" "object" "properties" properties
                  "required" required "additionalProperties" false}})

(defn- replacement [memory?]
  (tool (if memory? "edit_memory" "edit_file")
        (if memory?
          "Replace exact text in this Thread's memory. Use an empty old_string only to create missing memory."
          "Replace one exact, uniquely occurring text span in a file.")
        (cond-> {"old_string" {"type" "string" "description" "Exact text that must occur once."}
                 "new_string" {"type" "string"}
                 "replace_all" {"type" "boolean"}}
          (not memory?) (assoc "path" {"type" "string"}))
        (cond-> ["old_string" "new_string"] (not memory?) (conj "path"))))

(def file-tool (replacement false))
(def memory-tool (replacement true))

(defn- patch [memory?]
  (tool (if memory? "edit_memory" "apply_patch")
        (if memory?
          "Apply a patch to this Thread's memory. Use only the virtual path memory.md, with Add File for missing memory or Update File for existing memory."
          "Apply a patch to workspace files using the apply_patch format.")
        {"patch" {"type" "string"
                  "description" "Start with *** Begin Patch, then *** Add File: or *** Update File: and its path. Add lines start with +; update hunks start with @@ and use space for context, - for removed lines, + for added lines. End with *** End Patch."}}
        ["patch"]))

(defn for-model
  "Select the wire schema for each declared edit capability. Retargeting to a
   different model can select the other schema without granting new edits."
  [definition {:keys [remote-model]}]
  (let [gpt? (some->> remote-model str/lower-case (re-find #"(?:^|/)gpt(?:-|$)"))]
    (update definition :tools
            (fn [tools]
              (mapv (fn [{:keys [name] :as current}]
                      (case name
                        ("edit_file" "apply_patch") (if gpt? (patch false) file-tool)
                        "edit_memory" (if gpt? (patch true) memory-tool)
                        current))
                    tools)))))
