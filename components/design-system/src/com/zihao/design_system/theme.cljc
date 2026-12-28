(ns com.zihao.design-system.theme
  "CSS custom properties and validation for static design tokens.")

(defn token-name
  [token-key]
  (let [token-key (keyword token-key)]
    (str "--web-ui-"
         (when-let [token-ns (namespace token-key)]
           (str token-ns "-"))
         (name token-key))))

(defn resolve-variants [base dimensions selections]
  (reduce (fn [result {:keys [id default variants]}]
            (let [requested (get selections id)
                  selected (if (contains? variants requested) requested default)]
              (-> result
                  (assoc-in [:selections id] selected)
                  (update :tokens merge (get variants selected)))))
          {:tokens base :selections {}}
          dimensions))

(defn theme-style
  [resolved-tokens]
  (into {}
        (map (fn [[token-key value]] [(token-name token-key) value]))
        resolved-tokens))

(defn role-style
  "Slot variables, each a reference to the semantic token that supplies it."
  [role-contract bindings]
  (into {}
        (map (fn [[role-key definition]]
               (let [token-key (get bindings role-key (:default definition))]
                 [(str "--web-ui-role-" (name (keyword role-key)))
                  (str "var(" (token-name token-key) ")")])))
        role-contract))

(defn- issue
  [code path message]
  {:code code :path path :message message})

(defn- invalid-value
  [path message]
  [(issue :invalid-token-value path message)])

(defn- validate-color
  [path value]
  (when-not (and (string? value)
                 (or (re-matches #"#[0-9a-fA-F]{6}([0-9a-fA-F]{2})?" value)
                     (re-matches #"(?i)rgb\(\s*[\d.%]+\s+[\d.%]+\s+[\d.%]+(\s*/\s*[\d.]+%?)?\s*\)" value)))
    (invalid-value path "Color tokens accept hex or rgb() values.")))

(defn- validate-scalar
  [path value]
  (when-not (or (number? value)
                (and (string? value)
                     (re-matches #"-?[\d.]+(px|rem|em|%|ms|s)?" value)))
    (invalid-value path "Scale tokens accept numbers or scalar CSS values.")))

(defn- validate-text
  [path value]
  (when-not (and (string? value) (not (re-find #"[;{}<>]" value)))
    (invalid-value path "Text tokens cannot contain CSS delimiters.")))

(defn- validate-font-family
  [path value]
  (when-not (and (string? value)
                 (re-matches #"[\w\s\-]+(?:\s*,\s*(?:\"[\w\s\-]+\"|[\w\s\-]+))*" value))
    (invalid-value path "Font tokens accept local font-family stacks only.")))

(defn- validate-responsive-size
  [path value]
  (when-not (and (string? value)
                 (or (re-matches #"[\d.]+(px|rem|em|%)" value)
                     (re-matches #"clamp\([\d.]+(px|rem|em|%),\s*[\d.]+(px|rem|em|%|vw|vh),\s*[\d.]+(px|rem|em|%)\)" value)))
    (invalid-value path "Responsive sizes accept a scalar or bounded clamp().")))

(defn- validate-easing
  [path value]
  (when-not (and (string? value)
                 (or (contains? #{"linear" "ease" "ease-in" "ease-out" "ease-in-out"} value)
                     (re-matches #"cubic-bezier\([\d.\-]+,\s*[\d.\-]+,\s*[\d.\-]+,\s*[\d.\-]+\)" value)))
    (invalid-value path "Motion easing accepts standard keywords or cubic-bezier().")))

(defn- validate-elevation
  [path value]
  (when-not (and (string? value)
                 (not (re-find #"(?i)(?:url|calc|attr|image|gradient)\s*\(" value))
                 (not (re-find #"var\(\s*--(?!(?:web-ui)-)" value))
                 (not (re-find #"var\(\s*--web-ui-(?!color-(?:surface|focus)\))" value))
                 (not (re-find #"[;{}<>]" value))
                 (re-matches #"[\w\s.,#%()/+-]+" value))
    (invalid-value path "Elevation accepts bounded shadow and focus-ring expressions.")))

(defn validate-tokens
  "Validate static token values against a token contract."
  [contract tokens path]
  (if-not (map? tokens)
    [(issue :invalid-tokens path "Expected a token map.")]
    (into []
          (mapcat
           (fn [[token-key value]]
             (let [token-path (conj path token-key)
                   token-key (keyword token-key)
                   kind (get contract token-key)]
               (cond
                 (nil? kind) [(issue :unknown-token token-path "Unknown semantic token.")]
                 (nil? value) (invalid-value token-path "Token values cannot be nil.")
                 (= :color kind) (validate-color token-path value)
                 (= :scalar kind) (validate-scalar token-path value)
                 (= :text kind) (validate-text token-path value)
                 (= :font-family kind) (validate-font-family token-path value)
                 (= :responsive-size kind) (validate-responsive-size token-path value)
                 (= :easing kind) (validate-easing token-path value)
                 (= :elevation kind) (validate-elevation token-path value)
                 :else [(issue :invalid-token-contract token-path "Unsupported token contract kind.")]))))
          tokens)))
