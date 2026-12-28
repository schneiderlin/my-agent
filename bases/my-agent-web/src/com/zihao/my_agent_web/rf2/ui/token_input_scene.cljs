(ns com.zihao.my-agent-web.rf2.ui.token-input-scene
  "Playbook scenes for the shared token input.

   The composer's editor, chips and suggestion menu are `@ui-sdk/web` elements, so
   the states worth looking at are: an empty editor, a draft that already holds
   tokens, and a draft with a live `$skill` source behind its trigger."
  (:require
   [com.zihao.agent-rf2-chat-surface.ui.composer.model :as composer-model]
   [com.zihao.my-agent-classic-ui.interface.playbook :as classic]
   [com.zihao.my-agent-graphite-ui.interface.playbook :as graphite]
   [com.zihao.my-agent-minimal-ui.interface.playbook :as minimal]
   [com.zihao.my-agent-web.rf2.ui.design-system :as ds]
   [com.zihao.re-frame-playbook.interface :as pb]
   [reagent.core :as r]
   [re-frame.core :as rf]))

(defn- fixture-skill-items
  []
  [{:value "quality"
    :label "$quality"
    :keywords ["Enforce high-quality code" "repo" "workspace"]}
   {:value "release"
    :label "$release"
    :keywords ["Cut a release" "server" "server-skills"]}
   {:value "impeccable"
    :label "$impeccable"
    :keywords ["Shape and review product interfaces" "repo" "workspace"]}])

(defn- token-input-demo
  "One live token input: the element owns the text, the scene only seeds it and
   reads it back — the same contract the composer uses."
  [{:keys [initial-draft suggestions? preview-theme]}]
  (r/with-let [handle* (r/atom nil)
               live* (r/atom initial-draft)
               checkpoint* (r/atom nil)
               seed-key* (r/atom 0)
               skill-items* (r/atom (fixture-skill-items))]
    [:div {:style {:display "flex" :flex-direction "column" :gap "8px"
                   :padding "16px" :max-width "640px"}}
     [:div {:style {:font-size "12px" :opacity 0.7}}
      (if suggestions?
        (str "live: " (pr-str @live*))
        "Type, then press $ for the Thread's skills.")]
     [:div {:style {:font-size "12px" :opacity 0.7}}
      (str "checkpoint: " (pr-str @checkpoint*))]
     [(case (:design-system preview-theme)
        :minimal minimal/token-input
        :graphite graphite/token-input
        classic/token-input)
      {:id "playbook-token-input"
       :initial-value initial-draft
       :value-key [:playbook @seed-key*]
       :handle handle*
       ;; The echo is a read-only report of what the element already holds; the
       ;; scene never writes it back.
       :on-change (fn [value _details] (reset! live* value))
       :on-blur (fn [_event]
                  (let [^js controller (:api @handle*)]
                    (reset! checkpoint* (some-> controller (.getText)))))
       :submit-shortcut "enter"
       :triggers (when suggestions? [composer-model/skill-trigger])
       :sources (when suggestions? (composer-model/completion-sources @skill-items*))
       :attrs {:data-playbook "token-input"}
       :editor-attrs {:placeholder "Type your message... ($skill)"}
       :menu-empty {:text "No matches"}}]]))

(def scene-id ::token-input)

(rf/reg-view*
 scene-id
 (fn [props]
   [ds/theme (:preview-theme props) [token-input-demo props]]))

(def scenes
  (pb/module-scenes
   {:app-ns "my-agent-web"
    :module-id :token-input
    :component scene-id
    :title "Token input"
    :scope :component
    :states
    [[:empty {:initial-draft [] :suggestions? true}
      {:title "Token input · empty"}]
     [:with-tokens {:initial-draft ["explain "
                                    {:type "skill" :value "quality" :label "$quality"}
                                    " and "
                                    {:type "file" :value "src/routes.ts" :label "routes.ts"}
                                    " please"]
                    :suggestions? true}
      {:title "Token input · tokens"}]
     [:no-suggestions {:initial-draft ["plain text only"]
                       :suggestions? false}
      {:title "Token input · no source, no menu"}]]}))
