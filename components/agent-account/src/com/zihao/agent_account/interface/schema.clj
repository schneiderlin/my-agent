(ns com.zihao.agent-account.interface.schema)

(def schema
  {:cooldown/address #:db{:valueType :db.type/string, :unique :db.unique/value}
   :cooldown/sent-at #:db{:valueType :db.type/long}
   :credential/created-at #:db{:valueType :db.type/long}
   :credential/id #:db{:valueType :db.type/string, :unique :db.unique/value}
   :credential/revoked? #:db{:valueType :db.type/boolean}
   :credential/runner #:db{:valueType :db.type/ref}
   :credential/token-hash #:db{:valueType :db.type/string, :unique :db.unique/value}
   :credential/user #:db{:valueType :db.type/ref}
   :grant/browser-hash #:db{:valueType :db.type/string}
   :grant/expires-at #:db{:valueType :db.type/long}
   :grant/identity-value #:db{:valueType :db.type/string}
   :grant/kind #:db{:valueType :db.type/keyword}
   :grant/return-to #:db{:valueType :db.type/string, :noindex true}
   :grant/runner-id #:db{:valueType :db.type/string}
   :grant/token-hash #:db{:valueType :db.type/string, :unique :db.unique/value}
   :grant/user #:db{:valueType :db.type/ref}
   :grant/user-code #:db{:valueType :db.type/string, :unique :db.unique/value}
   :identity/key #:db{:valueType :db.type/tuple, :tupleAttrs [:identity/kind :identity/value], :unique :db.unique/value}
   :identity/kind #:db{:valueType :db.type/keyword}
   :identity/user #:db{:valueType :db.type/ref}
   :identity/value #:db{:valueType :db.type/string}
   :login/created-at #:db{:valueType :db.type/long}
   :login/expires-at #:db{:valueType :db.type/long}
   :login/id #:db{:valueType :db.type/string, :unique :db.unique/value}
   :login/token-hash #:db{:valueType :db.type/string, :unique :db.unique/value}
   :login/user #:db{:valueType :db.type/ref}
   :store/local-credential #:db{:valueType :db.type/ref}
   :user/active? #:db{:valueType :db.type/boolean}
   :user/created-at #:db{:valueType :db.type/long}
   :user/id #:db{:valueType :db.type/string, :unique :db.unique/identity}
   :user/label #:db{:valueType :db.type/string}
   :user/role #:db{:valueType :db.type/keyword}})
