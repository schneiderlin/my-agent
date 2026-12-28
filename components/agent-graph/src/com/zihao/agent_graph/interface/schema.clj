(ns com.zihao.agent-graph.interface.schema)

(def schema
  {:concept/created-at #:db{:valueType :db.type/long}
   :concept/id #:db{:valueType :db.type/string}
   :concept/is-a #:db{:valueType :db.type/ref, :cardinality :db.cardinality/many}
   :concept/key #:db{:valueType :db.type/tuple, :tupleAttrs [:concept/owner :concept/id], :unique :db.unique/value}
   :concept/name #:db{:valueType :db.type/string}
   :concept/owner #:db{:valueType :db.type/ref}
   :concept/part-of #:db{:valueType :db.type/ref, :cardinality :db.cardinality/many}
   :concept/prerequisite #:db{:valueType :db.type/ref, :cardinality :db.cardinality/many}
   :concept/related #:db{:valueType :db.type/ref, :cardinality :db.cardinality/many}
   :concept/revision #:db{:valueType :db.type/long}
   :coverage/fingerprint #:db{:valueType :db.type/string}
   :coverage/key #:db{:valueType :db.type/tuple, :tupleAttrs [:coverage/source :coverage/unit], :unique :db.unique/value}
   :coverage/processed-at #:db{:valueType :db.type/long}
   :coverage/source #:db{:valueType :db.type/ref}
   :coverage/tokens #:db{:valueType :db.type/long}
   :coverage/unit #:db{:valueType :db.type/string}
   :derivation/conclusion #:db{:valueType :db.type/ref}
   :derivation/created-at #:db{:valueType :db.type/long}
   :derivation/id #:db{:valueType :db.type/string, :unique :db.unique/identity}
   :derivation/owner #:db{:valueType :db.type/ref}
   :derivation/premises #:db{:valueType :db.type/ref, :cardinality :db.cardinality/many}
   :evidence/concept #:db{:valueType :db.type/ref}
   :evidence/derivation #:db{:valueType :db.type/ref}
   :evidence/id #:db{:valueType :db.type/string, :unique :db.unique/identity}
   :evidence/locator #:db{:noindex true}
   :evidence/message #:db{:valueType :db.type/ref}
   :evidence/message-id #:db{:valueType :db.type/string}
   :evidence/proposition #:db{:valueType :db.type/ref}
   :evidence/source #:db{:valueType :db.type/ref}
   :evidence/version #:db{:valueType :db.type/string}
   :proposition/concepts #:db{:valueType :db.type/ref, :cardinality :db.cardinality/many}
   :proposition/created-at #:db{:valueType :db.type/long}
   :proposition/id #:db{:valueType :db.type/string}
   :proposition/key #:db{:valueType :db.type/tuple, :tupleAttrs [:proposition/owner :proposition/id], :unique :db.unique/value}
   :proposition/name #:db{:valueType :db.type/string}
   :proposition/owner #:db{:valueType :db.type/ref}
   :proposition/revision #:db{:valueType :db.type/long}
   :proposition/statement #:db{:valueType :db.type/string}
   :source/id #:db{:valueType :db.type/string}
   :source/key #:db{:valueType :db.type/tuple, :tupleAttrs [:source/owner :source/kind :source/id], :unique :db.unique/value}
   :source/kind #:db{:valueType :db.type/keyword}
   :source/label #:db{:valueType :db.type/string}
   :source/metadata #:db{:noindex true}
   :source/owner #:db{:valueType :db.type/ref}
   :source/thread #:db{:valueType :db.type/ref}
   :source/version #:db{:valueType :db.type/string}
   :wording/concept #:db{:valueType :db.type/ref}
   :wording/evidence #:db{:valueType :db.type/ref, :cardinality :db.cardinality/many}
   :wording/id #:db{:valueType :db.type/string, :unique :db.unique/identity}
   :wording/kind #:db{:valueType :db.type/keyword}
   :wording/proposition #:db{:valueType :db.type/ref}
   :wording/text #:db{:valueType :db.type/string}})
