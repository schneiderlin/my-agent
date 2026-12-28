(ns com.zihao.my-agent-graphite-ui.thread-peek.placement
  "Where one Thread peek hangs off the thing it describes.

   This is the decision only: geometry (left/top, viewport clamping, keeping the
   card attached while the list scrolls) is applied by the host's anchored
   position helper. Keeping the choice pure makes the rule testable without a
   DOM, and the rule is the whole reason the card exists in a second position.

   This rule is shared by every surface that names a Thread — a selector row and
   a conversation's sender chip both anchor the same card — so it decides from
   the anchor's box, not from what the anchor is.

   The card opens to the right of its anchor. Vertically it hangs from one of the
   anchor's two edges:

   - `start` — the row's top edge. The normal case: the card reads as a column
     beside the row.
   - `end` — the row's bottom edge, so the card grows upward and its bottom
     rests on the row. A row near the window bottom has no room below, and
     hanging from the bottom keeps the card glued to its row instead of
     detaching from it (or jumping to the top of the panel).")

(def gap
  "Horizontal space between the row's right edge and the card, in px."
  8)

(def margin
  "Space kept between the card and the viewport edges, in px."
  12)

(def ^:private min-capped-height
  "A card capped shorter than this is not worth showing a column in; it would be
    a sliver with scrollbars. The viewport can only get this tight on very small
    windows, where the surrounding UI is already scrolling."
  120)

(defn- room
  [row viewport-height]
  {:below (- viewport-height (:bottom row) margin)
   :above (- (:top row) margin)})

(defn preview-placement
  "Decides the card's vertical anchor for `row` (viewport coordinates).

   `card-height` is the card's natural height, so the decision follows the
   content: a card with the tag editor open flips sooner than a bare one.

   Returns `{:align \"start\"|\"end\"}` plus `:max-height` (px) when neither side
   has room for the whole card. In that last case the card takes the roomier
   side and scrolls inside, so it never leaves the viewport and never detaches
   from its row."
  [{:keys [row viewport-height card-height]}]
  (let [{:keys [above below]} (room row viewport-height)]
    (cond
      (<= card-height below) {:align "start"}
      (<= card-height above) {:align "end"}
      (> above below) {:align "end" :max-height (max min-capped-height above)}
      :else {:align "start" :max-height (max min-capped-height below)})))
