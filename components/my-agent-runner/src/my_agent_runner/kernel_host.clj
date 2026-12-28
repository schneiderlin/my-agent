(ns my-agent-runner.kernel-host
  "Admitted cell capabilities. Identity comes only from the Runner registry.

   This is a router: file and media calls are generic tools, and process calls
   use the managed execution capability."
  (:require [my-agent-runner.files :as files]
            [my-agent-runner.tools :as tools]
            [my-agent-runner.tools.execution :as execution]))

(defn utf8-prefix [text limit]
  (let [bytes (.getBytes (or text "") "UTF-8")
        n (alength bytes)
        end (if (<= n limit) n
              (loop [i limit]
                (if (and (pos? i) (= 0x80 (bit-and 0xC0 (bit-and 0xFF (aget bytes i)))))
                  (recur (dec i)) i)))]
    (String. bytes 0 (int end) "UTF-8")))

(defn execute!
  [{:keys [process-registry] :as deps} cell {:keys [kind args]}]
  (let [{:keys [workdir]} cell
        {:keys [path old-str new-str]} args]
    (case kind
      :files/edit
      (select-keys (files/edit! workdir path old-str new-str false)
                   [:path :changed? :replacements])

      (:process/start :process/status :process/read-output :process/wait :process/kill)
      (execution/host! process-registry deps cell {:kind kind :args args})

      :media/show-image
      (let [image (files/read-image workdir path)
            delivery ((:attach! deps) cell {:kind "image" :image image})]
        (merge {:path (files/resolve-path workdir path) :media-type (:media_type image)} delivery))

      :media/render
      (let [result (tools/execute! {:workdir workdir
                                    :tool (assoc args :kind :render-media :media-kind "html")})]
        (if-let [image (:image result)]
          (merge {:path path :rendered? true} ((:attach! deps) cell {:kind "image" :image image}))
          (throw (ex-info (:message result) {:code :render-failed}))))

      (throw (ex-info "Unsupported kernel host capability" {:code :unsupported-host-operation})))))
