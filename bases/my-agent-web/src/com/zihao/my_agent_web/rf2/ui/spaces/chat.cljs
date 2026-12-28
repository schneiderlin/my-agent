(ns com.zihao.my-agent-web.rf2.ui.spaces.chat
  (:require [com.zihao.agent-rf2-chat-surface.interface :as chat]
            [com.zihao.agent-rf2-chat-surface.interface.composer :as composer]
            [com.zihao.agent-rf2-chat-surface.interface.conversation :as conversation]
            [com.zihao.my-agent-web.rf2.i18n :as i18n]))

(defn- history-item [bots index item]
  (if (map? item)
    (if (= :tool (:type item)) item (chat/project-markdown item))
    (let [[author _ text] item]
      (chat/project-markdown {:type (if (bots author) :assistant :user)
                              :step-id (str "message-" index) :content text}))))

(defn props [{:keys [page threads messages bots drafts collapsed live? revisions pending detail]} emit]
  (when (#{:space :thread} (first page))
    (let [[kind id] page
          items (messages page)
          key [page (if live? (get revisions page 0) (count items))]
          thread (threads id)
          t (i18n/translator :zh)
          placeholder (if (= kind :space) "发消息到群聊，可 @Bot" (t :composer/placeholder))]
      {:translate (fn [k] (if (= k :composer/placeholder) placeholder (t k)))
       :editor {:active-thread-id (name id) :value-key key :draft-seed (get drafts page [])
                :can-send? (not pending) :submitting? (boolean pending)
                :running? (= :running (or (keyword (:status detail)) (:status thread)))
                :submit-shortcut (chat/submit-shortcut {})}
       :history {:active-thread-id (name id) :read-only? true :t t :known-message? i18n/known-message?
                 :empty-message (or (:summary thread) "还没有消息。")
                 :items (mapv (partial history-item bots) (range) items)
                 :collapsed-tool-sections (get collapsed page #{})}
       :chat-dispatch (fn [[event arg payload draft]]
                        (cond
                          (= event composer/submit) (do (emit [:draft key (:draft payload)])
                                                       (emit [:send (:text payload)]))
                          (= event composer/checkpoint) (emit [:draft key draft])
                          (= event composer/cancel) (emit [:status :stopped])
                          (= event conversation/toggle-tool-section-requested-id) (emit [:toggle-tool arg])))})))
