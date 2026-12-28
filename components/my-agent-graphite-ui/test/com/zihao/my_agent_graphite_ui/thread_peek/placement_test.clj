(ns com.zihao.my-agent-graphite-ui.thread-peek.placement-test
  (:require [clojure.test :refer [deftest is testing]]
            [com.zihao.my-agent-graphite-ui.thread-peek.placement :as placement]))

(defn- row
  "A row at `top` with the sidebar row height, in viewport coordinates."
  [top]
  {:top top :bottom (+ top 38)})

(deftest a-card-with-room-below-hangs-from-the-row-top
  (testing "the normal case keeps the card's top edge on the row's top edge"
    (is (= {:align "start"}
           (placement/preview-placement {:row (row 400)
                                         :viewport-height 1000
                                         :card-height 400})))))

(deftest a-card-without-room-below-hangs-from-the-row-bottom
  (testing "the card flips to the row's bottom edge instead of leaving the row"
    ;; The regression this rule exists for: a row near the window bottom used to
    ;; lose its anchor and render at the top of the panel.
    (is (= {:align "end"}
           (placement/preview-placement {:row (row 800)
                                         :viewport-height 1000
                                         :card-height 400})))
    (testing "a card that exactly fills the room below still hangs from the top"
      (is (= {:align "start"}
             (placement/preview-placement {:row (row 550)
                                           :viewport-height 1000
                                           :card-height 400}))))))

(deftest a-card-that-fits-on-neither-side-is-capped-to-the-roomier-side
  (testing "a tall card (open tag editor) in a short window keeps its row"
    (let [{:keys [align max-height]} (placement/preview-placement
                                      {:row (row 500)
                                       :viewport-height 600
                                       :card-height 700})]
      (is (= "end" align))
      (testing "the cap is the space above the row, so the card ends at the row"
        (is (= 488 max-height)))))
  (testing "the cap never shrinks below a usable column"
    ;; 118px to the row, 70px below it: both sides are too short to show a card.
    (is (= {:align "end" :max-height 120}
           (placement/preview-placement {:row (row 130)
                                         :viewport-height 250
                                         :card-height 800})))))

(deftest card-height-decides-not-an-estimate
  (testing "a short card stays below a row that a tall one would have to leave"
    (let [options {:row (row 560) :viewport-height 1000}]
      (is (= {:align "start"} (placement/preview-placement
                               (assoc options :card-height 350))))
      (is (= {:align "end"} (placement/preview-placement
                             (assoc options :card-height 410)))))))
