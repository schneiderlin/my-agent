(ns com.zihao.my-agent-graphite-ui.shell-style
  (:require [com.zihao.my-agent-graphite-ui.shared-attrs :as sx]))

(def attrs sx/recipe-attrs)

(defn merge-attrs [props recipe & variants]
  (sx/merge-ui-attrs props (apply attrs recipe variants)))
