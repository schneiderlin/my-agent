(ns com.zihao.re-frame-runtime.interface.view-test-support
  (:require [clojure.string :as str]
            [re-frame.core :as rf]
            [reagent.ratom :as ratom])
  (:require-macros [com.zihao.re-frame-runtime.interface.view-test-support
                    :refer [with-view-test]]))

(def ^:dynamic *events* nil)
(def ^:dynamic *instances* nil)

(defn dispatched-events [] @*events*)

(defn call-with-view-test [{:keys [subs]} run]
  (let [answers (into {} (map (fn [[query value]] [query (atom value)])) subs)
        subscribe (fn [query & _]
                    (or (get answers query)
                        (throw (ex-info (str "Missing subscription: " (pr-str query)) {:query query}))))
        events (atom [])
        record! (fn [event & _] (swap! events conj event) nil)]
    (rf/with-new-frame [_ (rf/make-frame {})]
      (binding [*events* events
                *instances* (atom ())]
        ;; RF2's macros and captured frame operations both call these vars.
        (with-redefs [rf/subscribe-impl subscribe
                      rf/dispatch-impl record!
                      rf/dispatch-sync-impl record!]
          (try
            (run)
            (finally
              ;; with-let cleanup may dispatch, so dispose before restoring RF2.
              (doseq [instance @*instances*]
                (ratom/dispose! instance)))))))))

(defn render [[view & args]]
  (when-not *instances*
    (throw (ex-info "render requires with-view-test" {})))
  ;; A plain reaction dereferenced outside React would not track with-let.
  (let [instance (ratom/make-reaction #(apply view args) :auto-run true)]
    (swap! *instances* conj instance)
    @instance
    instance))

(defn- node-props [[_ attrs]] (when (map? attrs) attrs))

(defn props [locator] (node-props (locator)))

(defn disabled? [locator] (boolean (:disabled (props locator))))

(defn- nodes [tree]
  (lazy-seq
   (cond
     (vector? tree)
     (cons tree (when (keyword? (first tree))
                  (mapcat nodes (rest tree))))
     (seq? tree) (mapcat nodes tree))))

(defn- locator [ui selector matches?]
  (fn []
    (let [hits (take 2 (filter matches? (nodes @ui)))]
      (when-not (= 1 (count hits))
        (throw (ex-info (str (if (seq hits) "Ambiguous" "Missing") " Hiccup node: " selector)
                        {:selector selector})))
      (first hits))))

(defn by-component
  ([ui component] (by-component ui component {}))
  ([ui component expected]
   (locator ui {:component (.-name component) :props expected}
            #(and (identical? component (first %))
                  (= expected (select-keys (node-props %) (keys expected)))))))

(defn- role-of [[tag attrs]]
  (when (keyword? tag)
    (or (some-> (when (map? attrs) (:role attrs)) keyword)
        (case (first (str/split (name tag) #"[.#]"))
          "button" :button
          "textarea" :textbox
          "input" (when (contains? #{nil "text"} (:type attrs)) :textbox)
          nil))))

(defn by-role
  ([ui role] (by-role ui role {}))
  ([ui role {:keys [name]}]
   (locator ui {:role role :name name}
            #(and (= role (role-of %))
                  (or (nil? name) (= (str name) (:aria-label (node-props %))))))))

(defn- handler-for [attrs callback]
  (let [handler (get attrs callback)]
    (when-not (fn? handler)
      (throw (ex-info (str "Missing callback: " callback) {:callback callback})))
    handler))

(defn invoke! [locator callback & args]
  (apply (handler-for (props locator) callback) args))

(defn click!
  ([locator] (click! locator #js {:preventDefault (fn [])}))
  ([locator event]
   (let [attrs (props locator)]
     (when (:disabled attrs)
       (throw (ex-info "Cannot click a disabled control" {})))
     ((handler-for attrs :on-click) event))))
