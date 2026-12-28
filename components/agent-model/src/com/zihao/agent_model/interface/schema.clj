(ns com.zihao.agent-model.interface.schema)

(def schema
  {:model/config #:db{:noindex true}
   :model/id #:db{:valueType :db.type/string, :unique :db.unique/identity}
   :model/owner #:db{:valueType :db.type/ref}
   :model/provider #:db{:valueType :db.type/ref}
   :provider/config #:db{:noindex true}
   :provider/credential #:db{:valueType :db.type/string, :noindex true}
   :provider/deleted? #:db{:valueType :db.type/boolean}
   :provider/id #:db{:valueType :db.type/string, :unique :db.unique/identity}
   :provider/owner #:db{:valueType :db.type/ref}})
