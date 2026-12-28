(ns com.zihao.agent-inbox.interface.schema)

(def schema
  {:inbox/consumed? #:db{:valueType :db.type/boolean}
   :inbox/delivery #:db{:valueType :db.type/keyword}
   :inbox/id #:db{:valueType :db.type/string, :unique :db.unique/value}
   :inbox/kind #:db{:valueType :db.type/keyword}
   :inbox/payload #:db{:noindex true}
   :inbox/position #:db{:valueType :db.type/long, :unique :db.unique/value}
   :inbox/thread #:db{:valueType :db.type/ref}
   :trigger/creator-agent-id #:db{:valueType :db.type/string}
   :trigger/creator-bot-id #:db{:valueType :db.type/string}
   :trigger/creator-kind #:db{:valueType :db.type/keyword}
   :trigger/due-at #:db{:valueType :db.type/long}
   :trigger/id #:db{:valueType :db.type/string, :unique :db.unique/identity}
   :trigger/kind #:db{:valueType :db.type/keyword}
   :trigger/owner #:db{:valueType :db.type/ref}
   :trigger/record #:db{:noindex true}
   :trigger/state #:db{:valueType :db.type/keyword}
   :trigger/target #:db{:valueType :db.type/string}
   :trigger/thread #:db{:valueType :db.type/ref}
   :trigger-receipt/key #:db{:valueType :db.type/tuple, :tupleAttrs [:trigger-receipt/thread-id :trigger-receipt/request], :unique :db.unique/value}
   :trigger-receipt/request #:db{:valueType :db.type/string}
   :trigger-receipt/thread-id #:db{:valueType :db.type/string}
   :trigger-receipt/trigger-id #:db{:valueType :db.type/string}})
