(ns com.zihao.agent-session.interface.schema)

(def schema
  {:call/id #:db{:valueType :db.type/string}
   :call/key #:db{:valueType :db.type/tuple, :tupleAttrs [:call/round :call/id], :unique :db.unique/value}
   :call/name #:db{:valueType :db.type/string}
   :call/ordinal #:db{:valueType :db.type/long}
   :call/request #:db{:noindex true}
   :call/round #:db{:valueType :db.type/ref}
   :compaction/cut-round #:db{:valueType :db.type/long}
   :compaction/cut-turn #:db{:valueType :db.type/long}
   :compaction/key #:db{:valueType :db.type/tuple, :tupleAttrs [:compaction/thread :compaction/sequence], :unique :db.unique/value}
   :compaction/record #:db{:noindex true}
   :compaction/sequence #:db{:valueType :db.type/long}
   :compaction/thread #:db{:valueType :db.type/ref}
   :execution/id #:db{:valueType :db.type/long, :unique :db.unique/value}
   :execution/round-number #:db{:valueType :db.type/long}
   :execution/snapshot #:db{:noindex true}
   :execution/started-at #:db{:valueType :db.type/long}
   :execution/turn #:db{:valueType :db.type/ref}
   :message/annotations #:db{:noindex true}
   :message/attachments #:db{:noindex true}
   :message/content #:db{:valueType :db.type/string}
   :message/copied-from #:db{:valueType :db.type/string}
   :message/created-at #:db{:valueType :db.type/long}
   :message/external-id #:db{:valueType :db.type/string}
   :message/files #:db{:noindex true}
   :message/id #:db{:valueType :db.type/string, :unique :db.unique/identity}
   :message/internal-content #:db{:valueType :db.type/string, :noindex true}
   :message/key #:db{:valueType :db.type/tuple, :tupleAttrs [:message/turn :message/position], :unique :db.unique/value}
   :message/origin #:db{:valueType :db.type/string}
   :message/position #:db{:valueType :db.type/long}
   :message/role #:db{:valueType :db.type/keyword}
   :message/round #:db{:valueType :db.type/ref}
   :message/source-details #:db{:noindex true}
   :message/source-kind #:db{:valueType :db.type/keyword}
   :message/source-thread-id #:db{:valueType :db.type/string}
   :message/thread #:db{:valueType :db.type/ref}
   :message/turn #:db{:valueType :db.type/ref}
   :result/call #:db{:valueType :db.type/ref, :unique :db.unique/value}
   :result/output #:db{:noindex true}
   :round/ended-at #:db{:valueType :db.type/long}
   :round/error #:db{:noindex true}
   :round/key #:db{:valueType :db.type/tuple, :tupleAttrs [:round/turn :round/number], :unique :db.unique/value}
   :round/model-state #:db{:noindex true}
   :round/number #:db{:valueType :db.type/long}
   :round/started-at #:db{:valueType :db.type/long}
   :round/status #:db{:valueType :db.type/keyword}
   :round/turn #:db{:valueType :db.type/ref}
   :tag/color #:db{:valueType :db.type/string}
   :tag/created-at #:db{:valueType :db.type/long}
   :tag/id #:db{:valueType :db.type/string, :unique :db.unique/identity}
   :tag/key #:db{:valueType :db.type/tuple, :tupleAttrs [:tag/owner :tag/name], :unique :db.unique/value}
   :tag/name #:db{:valueType :db.type/string}
   :tag/owner #:db{:valueType :db.type/ref}
   :thread/activity-at #:db{:valueType :db.type/long}
   :thread/agent-id #:db{:valueType :db.type/string}
   :thread/archived? #:db{:valueType :db.type/boolean}
   :thread/bot #:db{:valueType :db.type/ref}
   :thread/control #:db{:noindex true}
   :thread/created-at #:db{:valueType :db.type/long}
   :thread/ever-shared? #:db{:valueType :db.type/boolean}
   :thread/fork-position #:db{:noindex true}
   :thread/forked? #:db{:valueType :db.type/boolean}
   :thread/handle-key #:db{:valueType :db.type/tuple, :tupleTypes [:db.type/string :db.type/string], :unique :db.unique/value}
   :thread/held? #:db{:valueType :db.type/boolean}
   :thread/hidden? #:db{:valueType :db.type/boolean}
   :thread/id #:db{:valueType :db.type/string, :unique :db.unique/identity}
   :thread/internal-title #:db{:valueType :db.type/string, :noindex true}
   :thread/kind #:db{:valueType :db.type/keyword}
   :thread/metadata #:db{:noindex true}
   :thread/model-id #:db{:valueType :db.type/string}
   :thread/model-label #:db{:valueType :db.type/string}
   :thread/owner #:db{:valueType :db.type/ref}
   :thread/parent-id #:db{:valueType :db.type/string}
   :thread/private-parent #:db{:valueType :db.type/ref}
   :thread/runner #:db{:valueType :db.type/ref}
   :thread/status #:db{:valueType :db.type/keyword}
   :thread/stopping? #:db{:valueType :db.type/boolean}
   :thread/tags #:db{:valueType :db.type/ref, :cardinality :db.cardinality/many}
   :thread/title #:db{:valueType :db.type/string}
   :thread/waiting-for-answer? #:db{:valueType :db.type/boolean}
   :thread/workdir #:db{:valueType :db.type/string}
   :tombstone/thread-id #:db{:valueType :db.type/string, :unique :db.unique/value}
   :turn/cancellation #:db{:noindex true}
   :turn/ended-at #:db{:valueType :db.type/long}
   :turn/execution-state #:db{:noindex true}
   :turn/key #:db{:valueType :db.type/tuple, :tupleAttrs [:turn/thread :turn/number], :unique :db.unique/value}
   :turn/number #:db{:valueType :db.type/long}
   :turn/started-at #:db{:valueType :db.type/long}
   :turn/status #:db{:valueType :db.type/keyword}
   :turn/thread #:db{:valueType :db.type/ref}})
