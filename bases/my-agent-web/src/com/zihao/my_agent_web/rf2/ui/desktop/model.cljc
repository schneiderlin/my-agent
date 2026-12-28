(ns com.zihao.my-agent-web.rf2.ui.desktop.model
  (:require
   [com.zihao.my-agent-web.rf2.ui.desktop.paths :as paths]))

(def open-details-action "desktop/open-details")
(def close-details-action "desktop/close-details")
(def set-rail-width-action "desktop/set-rail-width")

(def rail-width-default
  "Default desktop thread rail width in CSS pixels. Keep the matching value in
   the `--my-agent-rail-width` fallback declared by the ledger style recipe."
  296)

(def rail-width-min 240)
(def rail-width-max 520)
(def rail-width-step 16)
(def rail-width-storage-key "my-agent-web.rail-width")

(defn open-details
  [db]
  (assoc-in db paths/details-open-path true))

(defn close-details
  [db]
  (assoc-in db paths/details-open-path false))

(defn- not-a-number?
  [width]
  #?(:clj (Double/isNaN (double width))
     :cljs (js/isNaN width)))

(defn clamp-rail-width
  "Coerce a dragged/restored rail width into the supported pixel range.

   A NaN width would otherwise round to 0 and pin the rail to its minimum."
  [width]
  (cond
    (not (number? width)) rail-width-default
    (not-a-number? width) rail-width-default
    :else (-> width (max rail-width-min) (min rail-width-max) double Math/round long)))

(defn rail-width
  [db]
  (clamp-rail-width (get-in db paths/rail-width-path)))

(defn set-rail-width
  [db width]
  (assoc-in db paths/rail-width-path (clamp-rail-width width)))
