(ns com.zihao.agent-rf2-chat-surface.turn-trajectory
  "Pure logic for collapsed turn-trajectory conversation items.

  A `:turn-trajectory` item summarizes the intermediate rounds of one agent
  turn (`:item-count`); the full per-round items are lazily loaded through the
  `chat/turn-trajectory` query op. This namespace owns the item type, the op
  contract, turn identity, expanded-set semantics, and the render model.

  It is deliberately free of re-frame, resource-layer, and styling
  dependencies: each host app decides where the expanded set and the loaded
  resource state live in app-db, wires its own toggle event and loading
  mechanism, and renders the model with its own `:item-renderer` and styles.")

(def item-type :turn-trajectory)

(def capability :turn-trajectories)

(def op "chat/turn-trajectory")

(defn item?
  [item]
  (= item-type (:type item)))

(defn turn-key
  [thread-id turn-id]
  [thread-id turn-id])

(defn load-descriptor
  "Query payload for loading one turn's intermediate items. Hosts attach this
  descriptor to their own loading and cache identity."
  [thread-id turn-id]
  {:op op
   :input {:thread-id thread-id
           :turn-id turn-id}})

(defn expanded?
  [expanded-set thread-id turn-id]
  (contains? (or expanded-set #{}) (turn-key thread-id turn-id)))

(defn toggle
  [expanded-set thread-id turn-id]
  (let [expanded-set (or expanded-set #{})
        key (turn-key thread-id turn-id)]
    (if (contains? expanded-set key)
      (disj expanded-set key)
      (conj expanded-set key))))

(defn render-model
  "Builds the view model for one trajectory item.

  `expanded?` is the host's expanded state for this turn. `resource-state` is
  the host loading layer's {:status :data :error} map for this turn's
  trajectory load; :status is one of :idle :loading :success :error
  :unsupported. Items are only exposed when the loaded response matches the
  requested thread and turn, so a stale response for another turn cannot leak
  into this item."
  [expanded? resource-state thread-id turn-id item-count]
  (let [response (:data resource-state)
        matching-response? (and (= thread-id (:thread-id response))
                                (= turn-id (:turn-id response)))]
    {:thread-id thread-id
     :turn-id turn-id
     :item-count item-count
     :expanded? (boolean expanded?)
     :status (:status resource-state :idle)
     :error (:error resource-state)
     :items (if matching-response? (vec (or (:items response) [])) [])}))
