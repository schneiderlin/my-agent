(ns com.zihao.agent-graph.merge
  "Translate a batch of local proposal ids into account ids before resolving any edges."
  (:require [com.zihao.agent-graph.fold :as fold]))

(defn- relations [prior proposals ids source-id now new-id]
  (let [index (into {} (map (juxt fold/derivation identity)) prior)
        resolve-edge (fn [{:keys [premises conclusion]}]
                       (let [ends (distinct (map ids premises)) target (ids conclusion)]
                         (when (and target (seq ends) (every? some? ends) (not (some #{target} ends)))
                           {:premises (vec ends) :conclusion target})))
        candidates (keep resolve-edge proposals)
        grouped (group-by fold/derivation candidates)]
    (into []
          (keep (fn [key]
                  (let [stored (index key)]
                    (when-not (some #(= source-id (:chat-id %)) (:provenance stored))
                      (assoc (first (grouped key)) :id (or (:id stored) (new-id "arg_"))
                             :created-at now :provenance [{:chat-id source-id :message-id ""}])))))
          (distinct (map fold/derivation candidates)))))

(defn plan [{:keys [nodes chains]} {:keys [source-id findings verdicts new-id now notes? folded-at coverage]}]
  (let [existing (into {} (map (juxt :id :id)) nodes)
        claims (:propositions findings)
        assigned (into {} (for [{:keys [id]} claims]
                            [id (or (existing (get verdicts id)) (new-id "n_"))]))
        assertions (mapv (fn [{:keys [id name statement aliases message-id]}]
                           {:id (assigned id) :name name :statement statement :aliases (vec aliases)
                            :created-at now :provenance [{:chat-id source-id :message-id (or message-id "")}]})
                         claims)
        proposed (relations chains (:chains findings) (merge existing assigned) source-id now new-id)
        ;; Keep historical evidence, including a new citation for a known inference.
        ;; Only discard new shortcuts, never rewrite an existing account's ledger.
        known (set (map fold/derivation chains))
        novel (remove (comp known fold/derivation) proposed)
        survivors (set (map fold/derivation (fold/simplify-chains chains novel)))
        accepted (filterv (comp (into known survivors) fold/derivation) proposed)
        dropped (- (count proposed) (count accepted))]
    {:nodes assertions :chains accepted
     :coverage (if notes? [] (vec coverage))
     :checkpoint (when notes? {:chat-id source-id :folded-at folded-at})
     :stats {:nodes (count (remove existing (vals assigned))) :chains (count accepted)
             :dropped-chains (when (pos? dropped) dropped)}}))
