(ns com.zihao.my-agent-missionary.business-schema)

(def schema
  {:store/desktop-generation #:db{:valueType :db.type/uuid}
   :native/initialization #:db{:noindex true}
   :activity/author #:db{:valueType :db.type/ref}
   :activity/body #:db{:valueType :db.type/string}
   :activity/created-at #:db{:valueType :db.type/long}
   :activity/details #:db{:noindex true}
   :activity/id #:db{:valueType :db.type/string, :unique :db.unique/value}
   :activity/item #:db{:valueType :db.type/ref}
   :activity/kind #:db{:valueType :db.type/keyword}
   :activity/position #:db{:valueType :db.type/long, :unique :db.unique/value}
   :activity/question-state #:db{:valueType :db.type/keyword}
   :activity/source-thread-id #:db{:valueType :db.type/string}
   :activity/target #:db{:valueType :db.type/ref}
   :activity/version #:db{:valueType :db.type/long}
   :avatar/image #:db{:valueType :db.type/bytes, :noindex true}
   :avatar/target #:db{:valueType :db.type/ref, :unique :db.unique/value}
   :avatar/version #:db{:valueType :db.type/string, :unique :db.unique/value}
   :blob/bytes #:db{:valueType :db.type/bytes, :noindex true}
   :blob/key #:db{:valueType :db.type/tuple, :tupleAttrs [:blob/owner :blob/sha256], :unique :db.unique/value}
   :blob/owner #:db{:valueType :db.type/ref}
   :blob/sha256 #:db{:valueType :db.type/string}
   :bot/definition-id #:db{:valueType :db.type/string}
   :bot/id #:db{:valueType :db.type/string, :unique :db.unique/identity}
   :bot/name #:db{:valueType :db.type/string}
   :bot/owner #:db{:valueType :db.type/ref}
   :bot/settings #:db{:noindex true}
   :bot/tool-ids #:db{:noindex true}
   :compute/generation #:db{:valueType :db.type/string}
   :compute/key #:db{:valueType :db.type/tuple, :tupleAttrs [:compute/scope-id :compute/machine], :unique :db.unique/value}
   :compute/machine #:db{:valueType :db.type/string}
   :compute/provider #:db{:valueType :db.type/ref}
   :compute/quota #:db{:valueType :db.type/long}
   :compute/scope-id #:db{:valueType :db.type/string}
   :definition/id #:db{:valueType :db.type/string}
   :definition/key #:db{:valueType :db.type/tuple, :tupleAttrs [:definition/owner :definition/id], :unique :db.unique/value}
   :definition/name #:db{:valueType :db.type/string}
   :definition/owner #:db{:valueType :db.type/ref}
   :definition/prompt #:db{:valueType :db.type/string, :noindex true}
   :definition/tool-ids #:db{:noindex true}
   :extraction/details #:db{:noindex true}
   :extraction/duration-ms #:db{:valueType :db.type/long}
   :extraction/id #:db{:valueType :db.type/string, :unique :db.unique/value}
   :extraction/recorded-at #:db{:valueType :db.type/long}
   :extraction/retryable? #:db{:valueType :db.type/boolean}
   :extraction/source #:db{:valueType :db.type/ref}
   :extraction/started-at #:db{:valueType :db.type/long}
   :extraction/status #:db{:valueType :db.type/keyword}
   :image/blob #:db{:valueType :db.type/ref}
   :image/id #:db{:valueType :db.type/string, :unique :db.unique/identity}
   :image/media-type #:db{:valueType :db.type/string}
   :image/name #:db{:valueType :db.type/string}
   :image/owner #:db{:valueType :db.type/ref}
   :item/description #:db{:valueType :db.type/string}
   :item/id #:db{:valueType :db.type/string, :unique :db.unique/identity}
   :item/labels #:db{:noindex true}
   :item/links #:db{:noindex true}
   :item/owner #:db{:valueType :db.type/ref}
   :item/status #:db{:valueType :db.type/keyword}
   :item/title #:db{:valueType :db.type/string}
   :item/updated-at #:db{:valueType :db.type/long}
   :item/version #:db{:valueType :db.type/long}
   :item-receipt/command #:db{:noindex true}
   :item-receipt/entry-id #:db{:valueType :db.type/string}
   :item-receipt/item-id #:db{:valueType :db.type/string}
   :item-receipt/key #:db{:valueType :db.type/tuple, :tupleAttrs [:item-receipt/owner :item-receipt/request], :unique :db.unique/value}
   :item-receipt/owner #:db{:valueType :db.type/ref}
   :item-receipt/request #:db{:valueType :db.type/string}
   :link/bot #:db{:valueType :db.type/ref}
   :link/generation #:db{:valueType :db.type/string}
   :link/space #:db{:valueType :db.type/ref}
   :link/thread #:db{:valueType :db.type/ref, :unique :db.unique/value}
   :membership/generation #:db{:valueType :db.type/string}
   :membership/key #:db{:valueType :db.type/tuple, :tupleAttrs [:membership/space :membership/user], :unique :db.unique/value}
   :membership/space #:db{:valueType :db.type/ref}
   :membership/user #:db{:valueType :db.type/ref}
   :post/author-id #:db{:valueType :db.type/string}
   :post/body #:db{:valueType :db.type/string}
   :post/created-at #:db{:valueType :db.type/long}
   :post/kind #:db{:valueType :db.type/keyword}
   :post/seq #:db{:valueType :db.type/long, :unique :db.unique/value}
   :post/space #:db{:valueType :db.type/ref}
   :sandbox/grant-id #:db{:valueType :db.type/string}
   :sandbox/member-generation #:db{:valueType :db.type/string}
   :sandbox/machine #:db{:valueType :db.type/string}
   :sandbox/owner #:db{:valueType :db.type/ref}
   :sandbox/provider #:db{:valueType :db.type/string}
   :sandbox/state #:db{:valueType :db.type/keyword}
   :sandbox/thread #:db{:valueType :db.type/ref, :unique :db.unique/value}
   :sandbox/touched-at #:db{:valueType :db.type/long}
   :space/creator #:db{:valueType :db.type/ref}
   :space/id #:db{:valueType :db.type/string, :unique :db.unique/identity}
   :space/name #:db{:valueType :db.type/string}
   :subscription/bot #:db{:valueType :db.type/ref}
   :subscription/generation #:db{:valueType :db.type/string}
   :subscription/key #:db{:valueType :db.type/tuple, :tupleAttrs [:subscription/space :subscription/bot], :unique :db.unique/value}
   :subscription/session-id #:db{:valueType :db.type/string, :unique :db.unique/value}
   :subscription/space #:db{:valueType :db.type/ref}
   :user/auditor-model-id #:db{:valueType :db.type/string}
   :user/extractor-model-id #:db{:valueType :db.type/string}
   :user/graph-settings-at #:db{:valueType :db.type/long}
   :user/preferences #:db{:noindex true}
   :wake/bot #:db{:valueType :db.type/ref}
   :wake/created-at #:db{:valueType :db.type/long}
   :wake/space #:db{:valueType :db.type/ref}})

;; Optional only. UTF-16 [start,end); normalized Float32 LE, no duplicate text.
(def semantic-extension
  {:chunk/target {:db/valueType :db.type/ref}
   :chunk/field {:db/valueType :db.type/keyword}
   :chunk/ordinal {:db/valueType :db.type/long}
   :chunk/generation {:db/valueType :db.type/string}
   :chunk/key {:db/valueType :db.type/tuple :db/tupleAttrs [:chunk/target :chunk/field :chunk/ordinal :chunk/generation] :db/unique :db.unique/value}
   :chunk/fingerprint {:db/valueType :db.type/string}
   :chunk/start {:db/valueType :db.type/long}
   :chunk/end {:db/valueType :db.type/long}
   :chunk/status {:db/valueType :db.type/keyword}
   :chunk/vector {:db/valueType :db.type/bytes :db/noindex true}})
