(ns com.zihao.agent-rf2-chat-surface.interface.conversation
  (:require [com.zihao.agent-rf2-chat-surface.ui.conversation.item :as conversation-item]
            #?(:cljs [com.zihao.agent-rf2-chat-surface.markdown :as markdown])
            #?(:cljs [com.zihao.agent-rf2-chat-surface.ui.thread-open :as thread-open])
            [com.zihao.agent-rf2-chat-surface.link :as link]
            [com.zihao.agent-rf2-chat-surface.ui.conversation.model :as model]
            [com.zihao.agent-rf2-chat-surface.session.row :as row]
            [com.zihao.agent-rf2-chat-surface.ui.conversation.shared :as shared]
            [com.zihao.agent-rf2-chat-surface.ui.tool-result.model :as tool-model]))

(def item-id conversation-item/item-id)
(defn thread-reference [chip class-name on-open-thread anchor-row-id]
  #?(:cljs (thread-open/reference (assoc-in chip [:attrs :class] class-name)
                                 {:thread (:thread chip) :anchor-row-id anchor-row-id}
                                 on-open-thread)
     :clj nil))
(def item-key conversation-item/item-key)
(def row-id conversation-item/row-id)
(defn copyable-block [icon t]
  #?(:cljs (partial markdown/copyable-block icon t) :clj nil))
(defn user-references [body ctx]
  #?(:cljs (markdown/user-references body ctx) :clj body))
(defn assistant-body [item body]
  #?(:cljs (if (and (:receiving-assistant-output? item) (not (:error item)))
             [markdown/streaming-body (:content item) body]
             body)
     :clj body))
(def destination-kind link/destination-kind)
(def copy-step-reference-action model/copy-step-reference-action)
(def copy-step-reference-requested-id model/copy-step-reference-requested-id)
(def derived-assistant-error-text model/derived-assistant-error-text)
(def diff-context-for model/diff-context-for)
(def diff-enhancement model/diff-enhancement)
(def diff-request-key model/diff-request-key)
(def expand-diff-gap-action model/expand-diff-gap-action)
(def expand-diff-gap-requested-id model/expand-diff-gap-requested-id)
(def expanded-review-rows model/expanded-review-rows)
(def fork-action model/fork-action)
(def fork-requested-id model/fork-requested-id)
(def regenerate-action model/regenerate-action)
(def regenerate-requested-id model/regenerate-requested-id)
(def retryable-assistant-error? model/retryable-assistant-error?)
(def retry-action model/retry-action)
(def retry-requested-id model/retry-requested-id)
(def step-reference model/step-reference)
(def thread-chip model/thread-chip)
(def toggle-all-diff-context-action model/toggle-all-diff-context-action)
(def toggle-all-diff-context-requested-id model/toggle-all-diff-context-requested-id)
(def toggle-tool-section-requested-id model/toggle-tool-section-requested-id)
(def tool-section-expanded? model/tool-section-expanded?)
(def tool-section-key model/tool-section-key)
(def truncate-action model/truncate-action)
(def truncate-cancelled-id model/truncate-cancelled-id)
(def truncate-confirmed-id model/truncate-confirmed-id)
(def truncate-requested-id model/truncate-requested-id)
(def from-source row/from-source)
(def group-consecutive-tool-items shared/group-consecutive-tool-items)
(def reorder-items-for-display shared/reorder-items-for-display)
(def tool-group? shared/tool-group?)
(def tool-group-summary shared/tool-group-summary)
(def compact-summary tool-model/compact-summary)
(def tool-arg-blocks tool-model/tool-arg-blocks)
(def tool-event tool-model/tool-event)
(def item-event tool-model/item-event)
(def tool-thread-ref tool-model/tool-thread-ref)
