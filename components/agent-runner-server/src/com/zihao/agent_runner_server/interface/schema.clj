(ns com.zihao.agent-runner-server.interface.schema)

(def schema
  {:delivery/key #:db{:valueType :db.type/string, :unique :db.unique/value}
   :delivery/phase #:db{:valueType :db.type/keyword}
   :delivery/request #:db{:noindex true}
   :delivery/result #:db{:noindex true}
   :runner/directories #:db{:noindex true}
   :runner/id #:db{:valueType :db.type/string, :unique :db.unique/identity}
   :runner/name #:db{:valueType :db.type/string}
   :runner/owner #:db{:valueType :db.type/ref}
   :runner/paired-user #:db{:valueType :db.type/ref}})
