(ns com.zihao.my-agent-web.rf2.async-reply-test
  (:require [cljs.test :refer [deftest is]]
            [com.zihao.agent-rf2-chat-surface.session.model :as session]
            [com.zihao.my-agent-web.rf2.ui.admin.event :as admin]
            [com.zihao.my-agent-web.rf2.ui.admin.model :as accounts]
            [com.zihao.my-agent-web.rf2.ui.learning-machine.event :as learning]
            [com.zihao.my-agent-web.rf2.ui.learning-machine.fixtures :as fixtures]
            [com.zihao.my-agent-web.rf2.ui.learning-machine.model :as lesson]
            [com.zihao.my-agent-web.rf2.ui.providers.event :as provider]
            [com.zihao.my-agent-web.rf2.ui.providers.model :as models]
            [com.zihao.my-agent-web.rf2.ui.settings.event :as settings]
            [com.zihao.my-agent-web.rf2.ui.settings.sub :as settings-sub]
            [re-frame.core :as rf]
            [re-frame.registrar :as registrar]))

(defn- event [db id & args]
  ((registrar/handler :event id) {:db db} (into [id] args)))

(deftest failed-design-system-save-restores-the-shell-selection
  (let [initial (:db (event {} settings/loaded-id {:design-system "graphite" :enter-to-send false}))
        {saving :db [[_ callbacks]] :fx} (event initial settings/update-preference-id :design-system :classic)
        failed (:db (apply event saving (conj (:on-failure callbacks) {:code :offline})))
        selection #(rf/compute-sub [settings-sub/design-system-id] %)]
    (is (= {:design-system "classic"} (get-in callbacks [:request :body])))
    (is (= :classic (selection saving)))
    (is (= :graphite (selection failed)))
    (is (false? (get-in failed [:account-preferences :enter-to-send?])))))

(deftest provider-reply-reconciles-only-its-original-resource-and-editor
  (let [a (assoc (models/new-provider "a") :draft? false :models [{:id "model-a"}])
        b (assoc a :id "b" :models [{:id "model-b"}])
        db (models/assoc-state {} {:selected-provider "a"
                                   :model-status {:missionary? true :custom-providers [a b]}})
        editing (:db (event db provider/edit-provider-id a))
        {saving :db [[_ callbacks]] :fx}
        (event editing provider/save-provider-id
               (assoc (get-in (models/state editing) [:provider-editor :draft]) :name "Saved A"))
        other (-> saving
                  (event provider/select-provider-id "b") :db
                  (event provider/edit-provider-id b) :db)
        success #(apply event % (conj (:on-success callbacks) (assoc (dissoc a :models) :name "Saved A")))
        failure #(apply event % (conj (:on-failure callbacks) 500))
        applied (models/state (:db (success other)))]
    (is (= "b" (:selected-provider applied)))
    (is (= (:provider-editor (models/state other)) (:provider-editor applied)))
    (is (= [(assoc a :name "Saved A") b] (get-in applied [:model-status :custom-providers])))
    (is (= other (:db (failure other))))
    (is (nil? (:provider-editor (models/state (:db (success saving))))))
    (is (= {:error :save-failed :pending? false}
           (select-keys (:provider-editor (models/state (:db (failure saving)))) [:error :pending?])))))

(deftest learning-failure-does-not-replace-a-new-question-submission
  (let [db (fixtures/roadmap-shell-state :desktop false)
        thread fixtures/shell-thread-id
        other "another-thread"
        submit (fn [db text]
                 (-> db (event learning/update-free-text-id text) :db (event learning/submit-id)))
        {saving :db [[_ [_ a]]] :fx} (submit db "first answer")
        next-db (-> saving
                    (assoc :active-thread-id other)
                    (assoc-in [:resources (session/session-key other)]
                              (get-in db [:resources (session/session-key thread)])))
        {next-saving :db [[_ [_ b]]] :fx} (submit next-db "second answer")
        fail (fn [db {:keys [intent on-failure]}]
               (:db (apply event db (conj on-failure {:intent intent :error {:message "Rejected"}}))))]
    (is (empty? (:fx (event saving learning/submit-id))))
    (is (= next-saving (fail next-saving a)))
    (let [state (lesson/derived-state (fail next-saving b))]
      (is (= :error (:interaction-status state)))
      (is (= "second answer" (get-in state [:answer-draft :free-text])))
      (is (= "Rejected" (get-in state [:validation :message]))))))

(deftest admin-list-and-field-mutations-reconcile-in-flight-replies
  (let [initial {:user-id "a" :active true :admin-label "Old"}
        reload #(event % admin/reload-id)
        read-id #(second (first (:fx %)))
        first-read (reload {})
        second-read (reload (:db first-read))
        deliver #(event (:db %1) admin/loaded-id (read-id %1) %2)
        snapshot (:db (deliver second-read [initial]))
        read-before-write (reload snapshot)
        label (event (:db read-before-write) admin/account-changed-id {:user-id "a" :admin-label "New"})
        active (event (:db label) admin/account-changed-id {:user-id "a" :active false})
        expected (assoc initial :active false :admin-label "New")]
    (is (= snapshot (:db (event snapshot admin/loaded-id (read-id first-read) []))))
    (is (= snapshot (:db (event snapshot admin/load-failed-id (read-id first-read) 403))))
    (is (= [expected] (get-in (:db active) (conj accounts/state-path :accounts))))
    (is (= (:db active) (:db (event (:db active) admin/loaded-id (read-id read-before-write) [initial]))))
    (is (= {:status :ready :accounts [expected]}
           (get-in (:db (deliver active [expected])) accounts/state-path)))))
