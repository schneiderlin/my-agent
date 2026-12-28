(ns com.zihao.agent-db.interface.schema)

(def schema
  {:counter/key #:db{:valueType :db.type/string, :unique :db.unique/identity}
   :counter/last #:db{:valueType :db.type/long}
   :store/import-manifest #:db{:noindex true}
   :store/key #:db{:valueType :db.type/keyword, :unique :db.unique/identity}
   :store/version #:db{:valueType :db.type/long}})
