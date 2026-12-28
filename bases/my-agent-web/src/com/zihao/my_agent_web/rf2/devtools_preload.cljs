(ns com.zihao.my-agent-web.rf2.devtools-preload
  "Dev-only instrumentation; mount the Xray overlay only with `?xray=1`.

  Loaded through the `my-agent-web-rf2` build's `:devtools :preloads`, so a
  release bundle never contains it. Xray's default launch surface is its
  true-inline panel, which needs the host app to provide a
  `[data-rf-xray-host]` layout column; this app's layout is product-owned, so
  the overlay surface is used instead and no layout markup changes.

  Loading the Xray preload also enables epoch history (its install sequence
  registers the epoch collector), which is what makes per-event app-db and
  subscription reads available in the panel."
  (:require
   [day8.re-frame2-xray.config :as xray-config]
   [day8.re-frame2-xray.keybinding :as xray-keybinding]
   [day8.re-frame2-xray.mount :as xray-mount]
   ;; Side-effect require: its boot block runs Xray's documented install
   ;; sequence (handler registry, trace + epoch collectors, browser API
   ;; exports, hotkeys, persisted settings) and schedules an inline auto-open.
   [day8.re-frame2-xray.preload]
   [re-frame.interop :as rf-interop]))

(def ^:private retry-interval-ms 50)

;; The same readiness budget Xray's own inline auto-open allows (120 × 50ms):
;; a preload loads before the host calls `rf/init!`, so the substrate adapter
;; the overlay renders through only exists a few ticks later.
(def ^:private retry-limit 120)

(defn- mount-overlay-when-ready!
  [attempt]
  (cond
    (xray-mount/visible?)
    nil

    ;; `open-overlay!` returns nil while no substrate adapter is installed and
    ;; the mounted state once it rendered, so a non-nil result is success.
    (some? (xray-mount/open-overlay!))
    nil

    (< attempt retry-limit)
    (js/setTimeout #(mount-overlay-when-ready! (inc attempt)) retry-interval-ms)

    :else
    (.error js/console
            (str "[my-agent devtools] Xray overlay did not mount: no re-frame2 "
                 "substrate adapter was installed within "
                 (* retry-limit retry-interval-ms)
                 "ms. Check that the app calls rf/init! before rendering."))))

(when rf-interop/debug-enabled?
  ;; The Xray preload's boot block already scheduled its inline auto-open.
  ;; Switching it off here — in the same tick, before its first 50ms retry —
  ;; keeps it from reporting the missing `[data-rf-xray-host]` host and from
  ;; racing the overlay mount below.
  (xray-config/set-auto-open! false)
  ;; My Agent owns Cmd/Ctrl+K. Opt out of Xray's global keydown listener
  ;; and remove it if Xray's preload has already installed it.
  (xray-config/set-keybinding-enabled! false)
  (xray-keybinding/detach!)
  (when (= "1" (.get (js/URLSearchParams. (.-search js/location)) "xray"))
    (mount-overlay-when-ready! 0)))
