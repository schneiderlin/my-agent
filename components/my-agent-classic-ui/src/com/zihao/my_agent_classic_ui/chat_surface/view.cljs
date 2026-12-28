(ns com.zihao.my-agent-classic-ui.chat-surface.view
  (:require
   [re-frame.core :as rf]
   [com.zihao.my-agent-classic-ui.conversation.view :as conversation-view]
   [com.zihao.my-agent-classic-ui.thread-title.view :as thread-title-view]
   [re-frame.views]))

(def id ::panel)

(defn render
  [{:keys [active-thread-id running? conversation composer-element thread-title root-path]}]
  [:main.content-shell.rf2-shell__chat
   {:class "agent-chat"
    :data-module "chat-surface"
    :data-region "conversation"
    :data-active-thread-id (or active-thread-id "")}
   [thread-title-view/panel (assoc thread-title :root-path root-path)]
   (if running?
     [:div.status.running.agent-chat__running-status {:role "status" :aria-live "polite"}
      "LLM running..."]
     [:div.status.hidden.agent-chat__idle-status {:role "status" :aria-live "polite"} ""])
   [conversation-view/panel (assoc conversation :root-path root-path)]
   composer-element])

(rf/reg-view* id {:doc "Agent Web RF2 hostable chat surface."} render)

(def view (rf/view id))

(defn panel
  [surface]
  [view surface])
