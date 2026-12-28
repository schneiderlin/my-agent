(ns com.zihao.my-agent-minimal-ui.icons)

(def ^:private base-attrs
  {:xmlns "http://www.w3.org/2000/svg"
   :viewBox "0 0 24 24"
   :fill "none"
   :stroke "currentColor"
   :stroke-width "2"
   :stroke-linecap "round"
   :stroke-linejoin "round"
   :aria-hidden "true"
   :focusable "false"})

(def ^:private icon-paths
  {:copy
   [[:rect {:x "9" :y "9" :width "13" :height "13" :rx "2" :ry "2"}]
    [:path {:d "M5 15H4a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2h9a2 2 0 0 1 2 2v1"}]]

   :check
   [[:path {:d "M20 6 9 17l-5-5"}]]

   :circle-question-mark
   [[:circle {:cx 12 :cy 12 :r 10}]
    [:path {:d "M9 9a3 3 0 1 1 5 2.24C13 12 12 12.5 12 14M12 17h.01"}]]

   :search
   [[:circle {:cx 10.5 :cy 10.5 :r 7.5}]
    [:path {:d "m16 16 5 5"}]]

   :sliders
   [[:path {:d "M3 7h3m5 0h10M3 17h10m5 0h3"}]
    [:circle {:cx 8.5 :cy 7 :r 2.5}]
    [:circle {:cx 15.5 :cy 17 :r 2.5}]]

   :plus
   [[:path {:d "M4 12h16M12 4v16"}]]

   :pencil
   [[:path {:d "M21.17 6.83 17.17 2.83 3 17v4h4L21.17 6.83z"}]
    [:path {:d "M15 5l4 4"}]]

   :terminal
   [[:path {:d "m4 5 7 7-7 7M13 19h7"}]]

   :file
   [[:path {:d "M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8zM14 2v6h6M8 13h8M8 17h5"}]]

   :box
   [[:path {:d "m12 2 9 5v10l-9 5-9-5V7zM3 7l9 5 9-5M12 12v10"}]]

   :chevron-left
   [[:path {:d "m15 18-6-6 6-6"}]]

   :arrow-up
   [[:path {:d "m18 15-6-6-6 6"}]]

   :arrow-down
   [[:path {:d "m6 9 6 6 6-6"}]]

   :image
   [[:rect {:x "3" :y "3" :width "18" :height "18" :rx "2" :ry "2"}]
    [:circle {:cx "8.5" :cy "8.5" :r "1.5"}]
    [:path {:d "m21 15-5-5L5 21"}]]

   :stop
   [[:rect {:x "6" :y "6" :width "12" :height "12" :rx "2"
            :fill "currentColor" :stroke "none"}]]

   :rotate-ccw
   [[:path {:d "M3 12a9 9 0 1 0 3-6.7L3 8"}]
    [:path {:d "M3 3v5h5"}]]

   :more-horizontal
   [[:circle {:cx "5" :cy "12" :r "1" :fill "currentColor" :stroke "none"}]
    [:circle {:cx "12" :cy "12" :r "1" :fill "currentColor" :stroke "none"}]
    [:circle {:cx "19" :cy "12" :r "1" :fill "currentColor" :stroke "none"}]]

   :git-branch
   [[:line {:x1 "6" :y1 "3" :x2 "6" :y2 "15"}]
    [:circle {:cx "18" :cy "6" :r "3"}]
    [:circle {:cx "6" :cy "18" :r "3"}]
    [:path {:d "M18 9a9 9 0 0 1-9 9"}]]

   :send
   [[:line {:x1 "22" :y1 "2" :x2 "11" :y2 "13"}]
    [:polygon {:points "22 2 15 22 11 13 2 9 22 2"}]]

   :settings
   [[:path {:d "M12.22 2h-.44a2 2 0 0 0-2 2v.18a2 2 0 0 1-1 1.73l-.43.25a2 2 0 0 1-2 0l-.15-.08a2 2 0 0 0-2.73.73l-.22.38a2 2 0 0 0 .73 2.73l.15.1a2 2 0 0 1 1 1.72v.51a2 2 0 0 1-1 1.74l-.15.09a2 2 0 0 0-.73 2.73l.22.38a2 2 0 0 0 2.73.73l.15-.08a2 2 0 0 1 2 0l.43.25a2 2 0 0 1 1 1.73V20a2 2 0 0 0 2 2h.44a2 2 0 0 0 2-2v-.18a2 2 0 0 1 1-1.73l.43-.25a2 2 0 0 1 2 0l.15.08a2 2 0 0 0 2.73-.73l.22-.38a2 2 0 0 0-.73-2.73l-.15-.09a2 2 0 0 1-1-1.74v-.51a2 2 0 0 1 1-1.72l.15-.1a2 2 0 0 0 .73-2.73l-.22-.38a2 2 0 0 0-2.73-.73l-.15.08a2 2 0 0 1-2 0l-.43-.25a2 2 0 0 1-1-1.73V4a2 2 0 0 0-2-2z"}]
    [:circle {:cx "12" :cy "12" :r "3"}]]

   :trash-2
   [[:path {:d "M3 6h18"}]
    [:path {:d "M8 6V4a2 2 0 0 1 2-2h4a2 2 0 0 1 2 2v2"}]
    [:path {:d "M19 6l-1 14a2 2 0 0 1-2 2H8a2 2 0 0 1-2-2L5 6"}]
    [:path {:d "M10 11v6"}]
    [:path {:d "M14 11v6"}]]

   :bot
   [[:g {:fill "currentColor" :stroke "none" :transform "scale(0.857)"}
     [:path {:d "M13 4h2v4h-2zM3 14h22v5H3z"}]
     [:circle {:cx 14 :cy 4 :r 2}]
     [:rect {:x 5 :y 8 :width 18 :height 15 :rx 6}]
     [:path {:d "M10 14v3m8-3v3" :stroke "white" :stroke-width 2.6 :stroke-linecap "round"}]]]

   :star
   [[:path {:d "M12 2l3.09 6.26L22 9.27l-5 4.87L18.18 21 12 17.77 5.82 21 7 14.14l-5-4.87 6.91-1.01L12 2z"}]]

   :sparkles
   [[:path {:d "M12 2l1.5 5.5h5l-4 3 1.5 5.5-4-3-4 3 1.5-5.5-4-3h5z"}]]

   :x
   [[:path {:d "M18 6 6 18"}]
    [:path {:d "M6 6l12 12"}]]})

(defn icon
  ([name] (icon name nil))
  ([name {:keys [size class title]}]
   (when-let [paths (get icon-paths name)]
     (into
      [:svg (cond-> (merge base-attrs
                           {:width (or size 14)
                            :height (or size 14)
                            :class (or class "ui-icon")})
              title (assoc :aria-label title
                           :role "img"
                           :aria-hidden "false"))]
      paths))))
