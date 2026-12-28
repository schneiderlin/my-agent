(ns com.zihao.my-agent-missionary.spaces.conversation
  (:require [clojure.string :as str]
            [com.zihao.agent-inbox.interface :as inbox]
            [com.zihao.agent-sqlite.interface :as sqlite]
            [com.zihao.cell.interface :as cell :refer [hint]]
            [com.zihao.my-agent-missionary.spaces.store :as store]
            [missionary.core :as m]))

(def delivery {:human :steer :agent :enqueue :space :enqueue})

(def trigger
  {:id :space/trigger
   :doc "只对新消息决定是否唤醒。忽略自己，按 Bot 策略和本群一分钟的剩余额度判断。"
   :schema {:input [:map [:author :string] [:kind :keyword] [:body :string] [:bot :map] [:remaining :int]]
            :output :boolean}
   :impl (fn [_ {:keys [author kind body bot remaining]}]
           (and (pos? remaining) (not (and (= :bot kind) (= author (:id bot))))
                (case (get-in bot [:settings :trigger])
                  :all true
                  :mentions (str/includes? body (str "@" (:name bot)))
                  :off false)))})

(defn- append! [tx {:keys [space author kind body now]}]
  (store/one tx "INSERT INTO space_posts(space,author,kind,body,created) VALUES (?,?,?,?,?) RETURNING seq"
             space author (name kind) (store/text! body 16384) now))

(defn- subscribers [tx space]
  (store/rows tx "SELECT * FROM space_subscriptions WHERE space=? AND generation IS NOT NULL" space))

(defn- admit! [tx {:keys [author kind body now]} {:keys [session bot space]} seq-no]
  (store/one tx "INSERT INTO space_wakes VALUES (?,?,?)" space bot now)
  (inbox/enqueue! tx session delivery :space
                  {:text (str "[" (name kind) " " author ", #" seq-no "] " body)
                   :time now :source {:kind :space}})
  session)

(def publish
  {:id :space/publish
   :doc "消息与各订阅的 Inbox 同时提交。只有主动发布的文本进入群聊；返回需要通知的内部会话。"
   :requires [:append! :subscribers :admit! :remaining]
   :schema {:input [:map [:space :string] [:body :string] [:author :string] [:kind [:enum :human :bot]]]
            :output [:map [:seq :int] [:wake [:vector :string]]]}
   :impl (fn [{:keys [call append! subscribers admit! remaining]} {:keys [space] :as post}]
           (let [receipt (hint "保存真实作者和群消息。" (append! post))]
             (assoc receipt :wake
                    (hint "只投递给当前订阅中决定唤醒的 Bot。"
                      (into [] (keep (fn [{:keys [bot] :as sub}]
                                      (when (call bot trigger (assoc post :bot (:identity sub) :remaining (remaining bot)))
                                        (admit! post sub (:seq receipt)))))
                            (subscribers space))))))})

(defn wake! [sessions id]
  ;; The Inbox is durable. A wake failure must not invite a duplicate post.
  ((m/sp (when-let [runtime (m/? (m/via m/blk ((:session-for! sessions) id)))]
           (m/? ((:mail-ready! runtime)))))
   (fn [_]) #(swap! (:recovery-errors sessions) assoc id %)))

(defn post! [{:keys [db sessions clock wake-limit revision]} space actor body]
  (let [now (clock)
        {:keys [wake] :as receipt}
        (sqlite/with-write-transaction [tx db]
          (let [[kind author] (if (string? actor)
                                (do (store/member! tx space actor) [:human actor])
                                (do (store/require! (= space (:space actor)) :unknown_space)
                                    (store/active! tx actor)
                                    [:bot (:bot actor)]))]
            (store/one tx "DELETE FROM space_wakes WHERE created<=?" (- now 60000))
            (cell/invoke publish
              {:append! (partial append! tx)
               :subscribers (fn [s] (mapv #(assoc % :identity (store/bot tx (:bot %))) (subscribers tx s)))
               :remaining (fn [bot]
                            (- wake-limit (:n (store/one tx "SELECT count(*) n FROM space_wakes WHERE space=? AND bot=?" space bot))))
               :admit! (partial admit! tx)}
              {:space space :kind kind :author author :body body :now now})))]
    (reset! revision [:post space])
    (doseq [id wake] (wake! sessions id))
    (dissoc receipt :wake)))
