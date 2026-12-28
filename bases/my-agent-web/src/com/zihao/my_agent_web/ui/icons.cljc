(ns com.zihao.my-agent-web.ui.icons)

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

   :pencil
   [[:path {:d "M21.17 6.83 17.17 2.83 3 17v4h4L21.17 6.83z"}]
    [:path {:d "M15 5l4 4"}]]

   :chevron-left
   [[:path {:d "m15 18-6-6 6-6"}]]

   :chevron-right
   [[:path {:d "m9 18 6-6-6-6"}]]

   :chevron-down
   [[:path {:d "m6 9 6 6 6-6"}]]

   :settings
   [[:path {:d "M12.22 2h-.44a2 2 0 0 0-2 2v.18a2 2 0 0 1-1 1.73l-.43.25a2 2 0 0 1-2 0l-.15-.08a2 2 0 0 0-2.73.73l-.22.38a2 2 0 0 0 .73 2.73l.15.1a2 2 0 0 1 1 1.72v.51a2 2 0 0 1-1 1.74l-.15.09a2 2 0 0 0-.73 2.73l.22.38a2 2 0 0 0 2.73.73l.15-.08a2 2 0 0 1 2 0l.43.25a2 2 0 0 1 1 1.73V20a2 2 0 0 0 2 2h.44a2 2 0 0 0 2-2v-.18a2 2 0 0 1 1-1.73l.43-.25a2 2 0 0 1 2 0l.15.08a2 2 0 0 0 2.73-.73l.22-.38a2 2 0 0 0-.73-2.73l-.15-.09a2 2 0 0 1-1-1.74v-.51a2 2 0 0 1 1-1.72l.15-.1a2 2 0 0 0 .73-2.73l-.22-.38a2 2 0 0 0-2.73-.73l-.15.08a2 2 0 0 1-2 0l-.43-.25a2 2 0 0 1-1-1.73V4a2 2 0 0 0-2-2z"}]
    [:circle {:cx "12" :cy "12" :r "3"}]]

   :trash-2
   [[:path {:d "M3 6h18"}]
    [:path {:d "M8 6V4a2 2 0 0 1 2-2h4a2 2 0 0 1 2 2v2"}]
    [:path {:d "M19 6l-1 14a2 2 0 0 1-2 2H8a2 2 0 0 1-2-2L5 6"}]
    [:path {:d "M10 11v6"}]
    [:path {:d "M14 11v6"}]]

   :star
   [[:path {:d "M12 2l3.09 6.26L22 9.27l-5 4.87L18.18 21 12 17.77 5.82 21 7 14.14l-5-4.87 6.91-1.01L12 2z"}]]

   :x
   [[:path {:d "M18 6 6 18"}]
    [:path {:d "M6 6l12 12"}]]

   :play
   [[:polygon {:points "6 3 20 12 6 21 6 3" :fill "currentColor" :stroke "none"}]]

   :skip-back
   [[:polygon {:points "19 20 9 12 19 4 19 20" :fill "currentColor" :stroke "none"}]
    [:line {:x1 "5" :y1 "19" :x2 "5" :y2 "5"}]]

   :skip-forward
   [[:polygon {:points "5 4 15 12 5 20 5 4" :fill "currentColor" :stroke "none"}]
    [:line {:x1 "19" :y1 "5" :x2 "19" :y2 "19"}]]

   :volume-2
   [[:polygon {:points "11 5 6 9 2 9 2 15 6 15 11 19 11 5" :fill "currentColor" :stroke "none"}]
    [:path {:d "M15.54 8.46a5 5 0 0 1 0 7.07"}]
    [:path {:d "M19.07 4.93a10 10 0 0 1 0 14.14"}]]

   :maximize-2
   [[:polyline {:points "15 3 21 3 21 9"}]
    [:polyline {:points "9 21 3 21 3 15"}]
    [:line {:x1 "21" :y1 "3" :x2 "14" :y2 "10"}]
    [:line {:x1 "3" :y1 "21" :x2 "10" :y2 "14"}]]

   :paperclip
   [[:path {:d "m21.44 11.05-9.19 9.19a6 6 0 0 1-8.49-8.49l8.57-8.57A4 4 0 1 1 18 8.84l-8.59 8.57a2 2 0 0 1-2.83-2.83l8.49-8.48"}]]

   :send
   [[:path {:d "m22 2-7 20-4-9-9-4Z"}]
    [:path {:d "M22 2 11 13"}]]

   :filter
   [[:polygon {:points "22 3 2 3 10 12.46 10 19 14 21 14 12.46 22 3"}]]

   :lock
   [[:rect {:x "3" :y "11" :width "18" :height "11" :rx "2" :ry "2"}]
    [:path {:d "M7 11V7a5 5 0 0 1 10 0v4"}]]

   :alert-triangle
   [[:path {:d "m21.73 18-8-14a2 2 0 0 0-3.48 0l-8 14A2 2 0 0 0 4 21h16a2 2 0 0 0 1.73-3Z"}]
    [:path {:d "M12 9v4"}]
    [:path {:d "M12 17h.01"}]]

   :flag
   [[:path {:d "M4 15s1-1 4-1 5 2 8 2 4-1 4-1V3s-1 1-4 1-5-2-8-2-4 1-4 1z"}]
    [:line {:x1 "4" :y1 "22" :x2 "4" :y2 "15"}]]

   :scale
   [[:path {:d "m16 16 3-8 3 8c-.87.65-1.92 1-3 1s-2.13-.35-3-1Z"}]
    [:path {:d "m2 16 3-8 3 8c-.87.65-1.92 1-3 1s-2.13-.35-3-1Z"}]
    [:path {:d "M7 21h10"}]
    [:path {:d "M12 3v18"}]
    [:path {:d "M3 7h2c2 0 5-1 7-2 2 1 5 2 7 2h2"}]]

   :target
   [[:circle {:cx "12" :cy "12" :r "10"}]
    [:circle {:cx "12" :cy "12" :r "6"}]
    [:circle {:cx "12" :cy "12" :r "2"}]]

   :activity
   [[:polyline {:points "22 12 18 12 15 21 9 3 6 12 2 12"}]]

   :download
   [[:path {:d "M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4"}]
    [:polyline {:points "7 10 12 15 17 10"}]
    [:line {:x1 "12" :y1 "15" :x2 "12" :y2 "3"}]]

   :share-2
   [[:circle {:cx "18" :cy "5" :r "3"}]
    [:circle {:cx "6" :cy "12" :r "3"}]
    [:circle {:cx "18" :cy "19" :r "3"}]
    [:line {:x1 "8.59" :y1 "13.51" :x2 "15.42" :y2 "17.49"}]
    [:line {:x1 "15.41" :y1 "6.51" :x2 "8.59" :y2 "10.49"}]]

   :more-vertical
   [[:circle {:cx "12" :cy "12" :r "1" :fill "currentColor"}]
    [:circle {:cx "12" :cy "5" :r "1" :fill "currentColor"}]
    [:circle {:cx "12" :cy "19" :r "1" :fill "currentColor"}]]

   :plus
   [[:path {:d "M5 12h14"}]
    [:path {:d "M12 5v14"}]]

   :search
   [[:circle {:cx "11" :cy "11" :r "8"}]
    [:path {:d "m21 21-4.3-4.3"}]]

   :eye
   [[:path {:d "M2 12s3-7 10-7 10 7 10 7-3 7-10 7-10-7-10-7Z"}]
    [:circle {:cx "12" :cy "12" :r "3"}]]

   :link-2
   [[:path {:d "M9 17H7A5 5 0 0 1 7 7h2"}]
    [:path {:d "M15 7h2a5 5 0 1 1 0 10h-2"}]
    [:line {:x1 "8" :y1 "12" :x2 "16" :y2 "12"}]]

   :check-circle
   [[:path {:d "M22 11.08V12a10 10 0 1 1-5.93-9.14"}]
    [:polyline {:points "22 4 12 14.01 9 11.01"}]]

   :circle
   [[:circle {:cx "12" :cy "12" :r "10"}]]

   :circle-dot
   [[:circle {:cx "12" :cy "12" :r "10"}]
    [:circle {:cx "12" :cy "12" :r "1" :fill "currentColor"}]]

   :scissors
   [[:circle {:cx "6" :cy "6" :r "3"}]
    [:circle {:cx "6" :cy "18" :r "3"}]
    [:line {:x1 "20" :y1 "4" :x2 "8.12" :y2 "15.88"}]
    [:line {:x1 "14.47" :y1 "14.48" :x2 "20" :y2 "20"}]
    [:line {:x1 "8.12" :y1 "8.12" :x2 "12" :y2 "12"}]]

   :music
   [[:path {:d "M9 18V5l12-2v13"}]
    [:circle {:cx "6" :cy "18" :r "3"}]
    [:circle {:cx "18" :cy "16" :r "3"}]]

   :image
   [[:rect {:x "3" :y "3" :width "18" :height "18" :rx "2" :ry "2"}]
    [:circle {:cx "9" :cy "9" :r "2"}]
    [:path {:d "m21 15-3.086-3.086a2 2 0 0 0-2.828 0L6 21"}]]

   :camera
   [[:path {:d "M14.5 4h-5L7 7H4a2 2 0 0 0-2 2v9a2 2 0 0 0 2 2h16a2 2 0 0 0 2-2V9a2 2 0 0 0-2-2h-3l-2.5-3z"}]
    [:circle {:cx "12" :cy "13" :r "3"}]]

   :box
   [[:path {:d "M21 8a2 2 0 0 0-1-1.73l-7-4a2 2 0 0 0-2 0l-7 4A2 2 0 0 0 3 8v8a2 2 0 0 0 1 1.73l7 4a2 2 0 0 0 2 0l7-4A2 2 0 0 0 21 16Z"}]
    [:path {:d "m3.3 7 8.7 5 8.7-5"}]
    [:path {:d "M12 22V12"}]]

   :map-pin
   [[:path {:d "M20 10c0 6-8 12-8 12s-8-6-8-12a8 8 0 0 1 16 0Z"}]
    [:circle {:cx "12" :cy "10" :r "3"}]]

   :mic
   [[:path {:d "M12 2a3 3 0 0 0-3 3v7a3 3 0 0 0 6 0V5a3 3 0 0 0-3-3Z"}]
    [:path {:d "M19 10v2a7 7 0 0 1-14 0v-2"}]
    [:line {:x1 "12" :y1 "19" :x2 "12" :y2 "22"}]]

   :palette
   [[:circle {:cx "13.5" :cy "6.5" :r ".5" :fill "currentColor"}]
    [:circle {:cx "17.5" :cy "10.5" :r ".5" :fill "currentColor"}]
    [:circle {:cx "8.5" :cy "7.5" :r ".5" :fill "currentColor"}]
    [:circle {:cx "6.5" :cy "12.5" :r ".5" :fill "currentColor"}]
    [:path {:d "M12 2C6.5 2 2 6.5 2 12s4.5 10 10 10c.926 0 1.648-.746 1.648-1.688 0-.437-.18-.835-.437-1.125-.29-.289-.438-.652-.438-1.125a1.64 1.64 0 0 1 1.668-1.668h1.996c3.051 0 5.555-2.503 5.555-5.554C21.965 6.012 17.461 2 12 2z"}]]

   :film
   [[:rect {:x "2" :y "2" :width "20" :height "20" :rx "2.18" :ry "2.18"}]
    [:line {:x1 "7" :y1 "2" :x2 "7" :y2 "22"}]
    [:line {:x1 "17" :y1 "2" :x2 "17" :y2 "22"}]
    [:line {:x1 "2" :y1 "12" :x2 "22" :y2 "12"}]
    [:line {:x1 "2" :y1 "7" :x2 "7" :y2 "7"}]
    [:line {:x1 "2" :y1 "17" :x2 "7" :y2 "17"}]
    [:line {:x1 "17" :y1 "17" :x2 "22" :y2 "17"}]
    [:line {:x1 "17" :y1 "7" :x2 "22" :y2 "7"}]]

   :sparkles
   [[:path {:d "m12 3-1.912 5.813a2 2 0 0 1-1.275 1.275L3 12l5.813 1.912a2 2 0 0 1 1.275 1.275L12 21l1.912-5.813a2 2 0 0 1 1.275-1.275L21 12l-5.813-1.912a2 2 0 0 1-1.275-1.275L12 3Z"}]]

   :refresh-cw
   [[:path {:d "M21 12a9 9 0 0 0-9-9 9.75 9.75 0 0 0-6.74 2.74L3 8"}]
    [:path {:d "M3 3v5h5"}]
    [:path {:d "M3 12a9 9 0 0 0 9 9 9.75 9.75 0 0 0 6.74-2.74L21 16"}]
    [:path {:d "M16 16h5v5"}]]

   :clock
   [[:circle {:cx "12" :cy "12" :r "10"}]
    [:polyline {:points "12 6 12 12 16 14"}]]

   :user
   [[:path {:d "M19 21v-2a4 4 0 0 0-4-4H9a4 4 0 0 0-4 4v2"}]
    [:circle {:cx "12" :cy "7" :r "4"}]]

   :users
   [[:path {:d "M16 21v-2a4 4 0 0 0-4-4H6a4 4 0 0 0-4 4v2"}]
    [:circle {:cx "9" :cy "7" :r "4"}]
    [:path {:d "M22 21v-2a4 4 0 0 0-3-3.87"}]
    [:path {:d "M16 3.13a4 4 0 0 1 0 7.75"}]]

   :layers
   [[:polygon {:points "12 2 2 7 12 12 22 7 12 2"}]
    [:polyline {:points "2 17 12 22 22 17"}]
    [:polyline {:points "2 12 12 17 22 12"}]]

   :bookmark
   [[:path {:d "m19 21-7-4-7 4V5a2 2 0 0 1 2-2h10a2 2 0 0 1 2 2v16z"}]]

   :file-text
   [[:path {:d "M14.5 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V7.5L14.5 2z"}]
    [:polyline {:points "14 2 14 8 20 8"}]
    [:line {:x1 "16" :y1 "13" :x2 "8" :y2 "13"}]
    [:line {:x1 "16" :y1 "17" :x2 "8" :y2 "17"}]
    [:line {:x1 "10" :y1 "9" :x2 "8" :y2 "9"}]]

   :arrow-left
   [[:path {:d "m12 19-7-7 7-7"}]
    [:path {:d "M19 12H5"}]]

   :arrow-right
   [[:path {:d "M5 12h14"}]
    [:path {:d "m12 5 7 7-7 7"}]]

   :ban
   [[:circle {:cx "12" :cy "12" :r "10"}]
    [:line {:x1 "4.93" :y1 "4.93" :x2 "19.07" :y2 "19.07"}]]

   :sliders-horizontal
   [[:line {:x1 "21" :y1 "4" :x2 "14" :y2 "4"}]
    [:line {:x1 "10" :y1 "4" :x2 "3" :y2 "4"}]
    [:line {:x1 "21" :y1 "12" :x2 "12" :y2 "12"}]
    [:line {:x1 "8" :y1 "12" :x2 "3" :y2 "12"}]
    [:line {:x1 "21" :y1 "20" :x2 "16" :y2 "20"}]
    [:line {:x1 "12" :y1 "20" :x2 "3" :y2 "20"}]
    [:line {:x1 "14" :y1 "2" :x2 "14" :y2 "6"}]
    [:line {:x1 "8" :y1 "10" :x2 "8" :y2 "14"}]
    [:line {:x1 "16" :y1 "18" :x2 "16" :y2 "22"}]]

   :layout-grid
   [[:rect {:x "3" :y "3" :width "7" :height "7"}]
    [:rect {:x "14" :y "3" :width "7" :height "7"}]
    [:rect {:x "14" :y "14" :width "7" :height "7"}]
    [:rect {:x "3" :y "14" :width "7" :height "7"}]]

   :zap
   [[:polygon {:points "13 2 3 14 12 14 11 22 21 10 12 10 13 2"}]]

   :git-compare
   [[:circle {:cx "18" :cy "18" :r "3"}]
    [:circle {:cx "6" :cy "6" :r "3"}]
    [:path {:d "M13 6h3a2 2 0 0 1 2 2v7"}]
    [:path {:d "M11 18H8a2 2 0 0 1-2-2V9"}]]})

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
