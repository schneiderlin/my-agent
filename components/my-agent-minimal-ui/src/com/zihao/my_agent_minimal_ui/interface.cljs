(ns com.zihao.my-agent-minimal-ui.interface
  (:require [com.zihao.design-system.interface.controls :as primitives]
            [com.zihao.my-agent-minimal-ui.settings.view :as settings-view]
            [com.zihao.my-agent-minimal-ui.admin.view :as admin-view]
            [com.zihao.my-agent-minimal-ui.admin-threads.view :as admin-threads-view]
            [com.zihao.my-agent-minimal-ui.admin-thread-index.view :as admin-thread-index-view]
            [com.zihao.my-agent-minimal-ui.controls :as controls]
            [com.zihao.my-agent-minimal-ui.settings.preferences :as settings-preferences]
            [com.zihao.my-agent-minimal-ui.composer.view :as composer-view]
            [com.zihao.my-agent-minimal-ui.conversation.render :as render]
            [com.zihao.my-agent-minimal-ui.conversation.view :as conversation-view]
            [com.zihao.my-agent-minimal-ui.desktop.view :as desktop]
            [com.zihao.my-agent-minimal-ui.details.view :as details]
            [com.zihao.my-agent-minimal-ui.icons :as icons]
            [com.zihao.my-agent-minimal-ui.items.view :as items]
            [com.zihao.my-agent-minimal-ui.triggers.view :as triggers]
            [com.zihao.my-agent-minimal-ui.mobile.view :as mobile]
            [com.zihao.my-agent-minimal-ui.spaces.view :as spaces]
            [com.zihao.my-agent-minimal-ui.thread-list.view :as threads]
            [com.zihao.my-agent-minimal-ui.thread-peek.view :as peek]
            [com.zihao.my-agent-minimal-ui.thread-attention.view :as attention]
            [com.zihao.my-agent-minimal-ui.thread-selector.view :as selector]
            [com.zihao.my-agent-minimal-ui.thread-title.view :as title]
            [com.zihao.my-agent-minimal-ui.tokens :as tokens]))

(defn theme-root [selections child]
  [primitives/theme-root (tokens/theme-attrs selections)
   [:<>
    (for [face (tokens/font-stylesheets selections)]
      ^{:key face} [:link {:rel "stylesheet"
                          :href (or (some-> (.getElementsByName js/document (str "font-" face))
                                            (.item 0) .-content)
                                    (str "/fonts/" face "/face.css"))}])
    child]])

(def desktop-shell desktop/render)
(def workspace-layout desktop/workspace-layout)
(def mobile-shell mobile/render)
(def items-workspace items/render)
(def items-navigation items/navigation)
(def triggers-workspace triggers/render)
(def spaces-workspace spaces/render)
(def spaces-navigation spaces/navigation)
(def spaces-dialog spaces/directory-dialog)
(def thread-details details/render)
(def thread-list threads/panel)
(def new-thread threads/new-thread)
(def composer composer-view/panel)
(def thread-input composer-view/thread-input)
(def thread-title title/panel)
(def thread-attention attention/indicator)
(def thread-selector selector/panel)
(def conversation conversation-view/panel)
(def markdown-link render/markdown-link-node)
(def markdown-hiccup render/markdown-hiccup)
(def markdown-presentation render/markdown-presentation)
(def icon icons/icon)

(def conversation-render render/render)
(def thread-peek-host peek/host)

(def combobox controls/combobox)
(def settings-select controls/settings-select)
(def preference-switch controls/preference-switch)
(def command-panel controls/command-panel)
(def shortcut-field controls/shortcut-field)
(def profile-selector controls/profile-selector)
(def conversation-settings settings-preferences/conversation-settings)
(def general-panel settings-preferences/general-panel)
(def account-panel settings-preferences/account-panel)
(def appearance-panel settings-preferences/appearance-panel)

(def settings-shell settings-view/shell)
(def current-machine settings-view/current-machine)
(def notification settings-view/notification)
(def admin admin-view/render)
(def admin-threads admin-threads-view/render)
(def admin-thread-index admin-thread-index-view/render)
(def settings-preview settings-view/preview)
