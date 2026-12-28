(ns com.zihao.my-agent-missionary.spaces.windows-native
  "Only explicitly offered bare metal. No ordinary Runner ID is a Native offer."
  (:require [com.zihao.my-agent-missionary.spaces.store :as store]
            [com.zihao.my-agent-missionary.threads :as threads]
            [missionary.core :as m]))

(defn provider [catalogue runners]
  (letfn [(target [uid machine]
            (when-let [[_ id] (and (string? machine) (re-matches #"windows-native:(.+)" machine))]
              (let [row (get ((:snapshot ((:for-user catalogue) uid))) id)]
                (when (:online? row) {:runner-id id :name (:display-name row)}))))
          (control! [action {:keys [provider machine thread]}]
            (let [{:keys [runner-id] :as row} (target provider machine)]
              (store/require! runner-id :sandbox_unavailable)
              (let [reply (m/? (threads/query runners runner-id :windows-native {:action action :thread thread}))]
                (store/require! (= "windows-native" (:type reply)) :sandbox_unavailable)
                (assoc row :type (:type reply) :isolated false :shell-instructions (:shell_instructions reply)))))
          (available [uid machine]
            (try (control! "probe" {:provider uid :machine machine})
                 (catch clojure.lang.ExceptionInfo _ nil)))]
    {:available? available :runner? true
     :tools #{"read_file" "grep" "glob" "write_file" "edit_file" "apply_patch" "bash"
              "execution_status" "execution_cancel" "view_media" "render_media"}
     :create! (partial control! "create") :sleep! (partial control! "sleep")
     :resume! (partial control! "resume") :destroy! (partial control! "destroy")
     :execute! (fn [{:keys [provider machine]} _ _]
                 (let [{:keys [runner-id]} (target provider machine)]
                   (store/require! runner-id :sandbox_unavailable)
                   {:runner-id runner-id :sandbox "windows-native"}))}))
