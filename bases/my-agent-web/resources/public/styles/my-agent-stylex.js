(() => {
  // node_modules/@stylexjs/stylex/lib/es/stylex.mjs
  var styleq = {};
  var hasRequiredStyleq;
  function requireStyleq() {
    if (hasRequiredStyleq) return styleq;
    hasRequiredStyleq = 1;
    Object.defineProperty(styleq, "__esModule", {
      value: true
    });
    styleq.styleq = void 0;
    var cache = /* @__PURE__ */ new WeakMap();
    var compiledKey = "$$css";
    function createStyleq(options) {
      var disableCache;
      var disableMix;
      var transform;
      if (options != null) {
        disableCache = options.disableCache === true;
        disableMix = options.disableMix === true;
        transform = options.transform;
      }
      return function styleq2() {
        var definedProperties = [];
        var className = "";
        var inlineStyle = null;
        var debugString = "";
        var nextCache = disableCache ? null : cache;
        var styles5 = new Array(arguments.length);
        for (var i = 0; i < arguments.length; i++) {
          styles5[i] = arguments[i];
        }
        while (styles5.length > 0) {
          var possibleStyle = styles5.pop();
          if (possibleStyle == null || possibleStyle === false) {
            continue;
          }
          if (Array.isArray(possibleStyle)) {
            for (var _i = 0; _i < possibleStyle.length; _i++) {
              styles5.push(possibleStyle[_i]);
            }
            continue;
          }
          var style = transform != null ? transform(possibleStyle) : possibleStyle;
          if (style.$$css != null) {
            var classNameChunk = "";
            if (nextCache != null && nextCache.has(style)) {
              var cacheEntry = nextCache.get(style);
              if (cacheEntry != null) {
                classNameChunk = cacheEntry[0];
                debugString = cacheEntry[2];
                definedProperties.push.apply(definedProperties, cacheEntry[1]);
                nextCache = cacheEntry[3];
              }
            } else {
              var definedPropertiesChunk = [];
              for (var prop in style) {
                var value = style[prop];
                if (prop === compiledKey) {
                  var compiledKeyValue = style[prop];
                  if (compiledKeyValue !== true) {
                    debugString = debugString ? compiledKeyValue + "; " + debugString : compiledKeyValue;
                  }
                  continue;
                }
                if (typeof value === "string" || value === null) {
                  if (!definedProperties.includes(prop)) {
                    definedProperties.push(prop);
                    if (nextCache != null) {
                      definedPropertiesChunk.push(prop);
                    }
                    if (typeof value === "string") {
                      classNameChunk += classNameChunk ? " " + value : value;
                    }
                  }
                } else {
                  console.error("styleq: ".concat(prop, " typeof ").concat(String(value), ' is not "string" or "null".'));
                }
              }
              if (nextCache != null) {
                var weakMap = /* @__PURE__ */ new WeakMap();
                nextCache.set(style, [classNameChunk, definedPropertiesChunk, debugString, weakMap]);
                nextCache = weakMap;
              }
            }
            if (classNameChunk) {
              className = className ? classNameChunk + " " + className : classNameChunk;
            }
          } else {
            if (disableMix) {
              if (inlineStyle == null) {
                inlineStyle = {};
              }
              inlineStyle = Object.assign({}, style, inlineStyle);
            } else {
              var subStyle = null;
              for (var _prop in style) {
                var _value = style[_prop];
                if (_value !== void 0) {
                  if (!definedProperties.includes(_prop)) {
                    if (_value != null) {
                      if (inlineStyle == null) {
                        inlineStyle = {};
                      }
                      if (subStyle == null) {
                        subStyle = {};
                      }
                      subStyle[_prop] = _value;
                    }
                    definedProperties.push(_prop);
                    nextCache = null;
                  }
                }
              }
              if (subStyle != null) {
                inlineStyle = Object.assign(subStyle, inlineStyle);
              }
            }
          }
        }
        var styleProps = [className, inlineStyle, debugString];
        return styleProps;
      };
    }
    var styleq$1 = styleq.styleq = createStyleq();
    styleq$1.factory = createStyleq;
    return styleq;
  }
  var styleqExports = /* @__PURE__ */ requireStyleq();
  function props(...styles5) {
    const [className, style, dataStyleSrc] = styleqExports.styleq(styles5);
    const result = {};
    if (className != null && className !== "") {
      result.className = className;
    }
    if (style != null && Object.keys(style).length > 0) {
      result.style = style;
    }
    if (dataStyleSrc != null && dataStyleSrc !== "") {
      result["data-style-src"] = dataStyleSrc;
    }
    return result;
  }
  var env = Object.freeze({});

  // components/design-system/stylex/controls.js
  var controlStyles = {
    themeRoot: {
      "controls__controlStyles.themeRoot": "controls__controlStyles.themeRoot",
      "accentColor-keaTxX": "x7o5uij",
      "caretColor-knGrYV": "xovlnum",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "x43irar",
      "scrollbarColor-k6w4Gs": "xttizdo",
      "::selection_backgroundColor-kgpNbi": "x1iddcp2",
      "::selection_color-kTInxK": "xocuhv2",
      $$css: "my-agent:components/design-system/stylex/controls.js:6"
    },
    typeDisplay: {
      "controls__controlStyles.typeDisplay": "controls__controlStyles.typeDisplay",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "x1xvyemv",
      "fontWeight-k63SB2": "x1f4ww4u",
      "letterSpacing-kb6lSQ": "xskoj4l",
      "lineHeight-kLWn49": "x1g57yjh",
      $$css: "my-agent:components/design-system/stylex/controls.js:17"
    },
    typeHeading: {
      "controls__controlStyles.typeHeading": "controls__controlStyles.typeHeading",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "xypbdpq",
      "fontWeight-k63SB2": "xcdcd16",
      "lineHeight-kLWn49": "xq0jqso",
      $$css: "my-agent:components/design-system/stylex/controls.js:24"
    },
    typeHeadingSmall: {
      "controls__controlStyles.typeHeadingSmall": "controls__controlStyles.typeHeadingSmall",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "x1g2vprg",
      "fontWeight-k63SB2": "x1yfwjns",
      "lineHeight-kLWn49": "x1jfy60e",
      $$css: "my-agent:components/design-system/stylex/controls.js:30"
    },
    typeBody: {
      "controls__controlStyles.typeBody": "controls__controlStyles.typeBody",
      "fontFamily-kMv6JI": "x43irar",
      "fontSize-kGuDYH": "xz46xeh",
      "fontWeight-k63SB2": "x1d0bnvh",
      "lineHeight-kLWn49": "x1xf0c2t",
      $$css: "my-agent:components/design-system/stylex/controls.js:36"
    },
    typeBodySmall: {
      "controls__controlStyles.typeBodySmall": "controls__controlStyles.typeBodySmall",
      "fontFamily-kMv6JI": "x43irar",
      "fontSize-kGuDYH": "x1cup61c",
      "fontWeight-k63SB2": "x6nwwa2",
      "lineHeight-kLWn49": "x1u9v6ox",
      $$css: "my-agent:components/design-system/stylex/controls.js:42"
    },
    typeLabel: {
      "controls__controlStyles.typeLabel": "controls__controlStyles.typeLabel",
      "fontFamily-kMv6JI": "x43irar",
      "fontSize-kGuDYH": "xyeytgb",
      "fontWeight-k63SB2": "xujcg47",
      "lineHeight-kLWn49": "x1e6ixt1",
      $$css: "my-agent:components/design-system/stylex/controls.js:48"
    },
    typeCaption: {
      "controls__controlStyles.typeCaption": "controls__controlStyles.typeCaption",
      "fontFamily-kMv6JI": "x43irar",
      "fontSize-kGuDYH": "x18xktdw",
      "fontWeight-k63SB2": "x1y5hcfz",
      "lineHeight-kLWn49": "xy07zmh",
      $$css: "my-agent:components/design-system/stylex/controls.js:54"
    },
    typeCode: {
      "controls__controlStyles.typeCode": "controls__controlStyles.typeCode",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "xew6w6r",
      "lineHeight-kLWn49": "xqbw90o",
      $$css: "my-agent:components/design-system/stylex/controls.js:60"
    },
    typeMicro: {
      "controls__controlStyles.typeMicro": "controls__controlStyles.typeMicro",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "fontWeight-k63SB2": "x130hnu7",
      "letterSpacing-kb6lSQ": "x1mp0uf0",
      "lineHeight-kLWn49": "x1t6zyan",
      "textTransform-kP9fke": "xtvhhri",
      $$css: "my-agent:components/design-system/stylex/controls.js:65"
    },
    fieldGroup: {
      "controls__controlStyles.fieldGroup": "controls__controlStyles.fieldGroup",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "x1baocgg",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:components/design-system/stylex/controls.js:73"
    },
    fieldLabel: {
      "controls__controlStyles.fieldLabel": "controls__controlStyles.fieldLabel",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "x43irar",
      "fontSize-kGuDYH": "xyeytgb",
      "fontWeight-k63SB2": "xujcg47",
      "lineHeight-kLWn49": "x1e6ixt1",
      $$css: "my-agent:components/design-system/stylex/controls.js:78"
    },
    fieldHint: {
      "controls__controlStyles.fieldHint": "controls__controlStyles.fieldHint",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "x43irar",
      "fontSize-kGuDYH": "x18xktdw",
      "lineHeight-kLWn49": "xy07zmh",
      $$css: "my-agent:components/design-system/stylex/controls.js:85"
    },
    fieldError: {
      "controls__controlStyles.fieldError": "controls__controlStyles.fieldError",
      "color-kMwMTN": "xhlxirx",
      "fontFamily-kMv6JI": "x43irar",
      "fontSize-kGuDYH": "x18xktdw",
      "lineHeight-kLWn49": "xy07zmh",
      $$css: "my-agent:components/design-system/stylex/controls.js:91"
    },
    fieldControl: {
      "controls__controlStyles.fieldControl": "controls__controlStyles.fieldControl",
      "appearance-kysU6D": "xjyslct",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x1yi43by",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "boxSizing-kB7OPa": "x9f619",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "x43irar",
      "fontSize-kGuDYH": "x1cup61c",
      "lineHeight-kLWn49": "x1u9v6ox",
      "minHeight-kAzted": "xu97haq",
      "minWidth-k7Eaqz": "xeuugli",
      "outline-kI3sdo": "xfqlk9i",
      "outlineOffset-kInvED": "x1y3gkto",
      "padding-kmVPX3": "xo9ii7c",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:components/design-system/stylex/controls.js:97"
    },
    fieldControlInvalid: {
      "controls__controlStyles.fieldControlInvalid": "controls__controlStyles.fieldControlInvalid",
      "borderColor-kVAM5u": "x3unyxx",
      $$css: "my-agent:components/design-system/stylex/controls.js:116"
    },
    nativeSelect: {
      "controls__controlStyles.nativeSelect": "controls__controlStyles.nativeSelect",
      "appearance-kysU6D": "x1xb5t5o",
      "paddingRight-kpe85a": "x18qnlg7",
      $$css: "my-agent:components/design-system/stylex/controls.js:119"
    },
    textArea: {
      "controls__controlStyles.textArea": "controls__controlStyles.textArea",
      "minHeight-kAzted": "x6lgdlw",
      "resize-kHenm0": "x288g5",
      $$css: "my-agent:components/design-system/stylex/controls.js:123"
    },
    textAreaCode: {
      "controls__controlStyles.textAreaCode": "controls__controlStyles.textAreaCode",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "xew6w6r",
      "lineHeight-kLWn49": "xqbw90o",
      $$css: "my-agent:components/design-system/stylex/controls.js:127"
    },
    tabs: {
      "controls__controlStyles.tabs": "controls__controlStyles.tabs",
      "alignItems-kGNEyG": "x6s0dn4",
      "borderBottomColor-kL6WhQ": "x1ws6nkb",
      "borderBottomStyle-kfdmCh": "x1q0q8m5",
      "borderBottomWidth-kt9PQ7": "xso031l",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x184kf0g",
      $$css: "my-agent:components/design-system/stylex/controls.js:132"
    },
    tab: {
      "controls__controlStyles.tab": "controls__controlStyles.tab",
      "appearance-kysU6D": "xjyslct",
      "backgroundColor-kWkggS": "xjbqb8w",
      "borderColor-kVAM5u": "x9r1u3d",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xe585br",
      "color-kMwMTN": "xo854b3",
      "cursor-kkrTdU": "x1ypdohk x1s07b3s",
      "fontFamily-kMv6JI": "x43irar",
      "fontSize-kGuDYH": "x1cup61c",
      "fontWeight-k63SB2": "xujcg47",
      "marginBottom-k1K539": "x1jyxor1",
      "minHeight-kAzted": "x1ba4aug",
      "opacity-kSiTet": "x185tz0s",
      "outline-kI3sdo": "xfqlk9i",
      "outlineOffset-kInvED": "x1y3gkto",
      "padding-kmVPX3": "xriykjj",
      $$css: "my-agent:components/design-system/stylex/controls.js:140"
    },
    tabSelected: {
      "controls__controlStyles.tabSelected": "controls__controlStyles.tabSelected",
      "borderBottomColor-kL6WhQ": "x117hk62",
      "color-kMwMTN": "x4j61rs",
      $$css: "my-agent:components/design-system/stylex/controls.js:158"
    },
    button: {
      "controls__controlStyles.button": "controls__controlStyles.button",
      "alignItems-kGNEyG": "x6s0dn4",
      "appearance-kysU6D": "xjyslct",
      "borderRadius-kaIpWk": "x1lpxpf2",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "cursor-kkrTdU": "x1ypdohk x1s07b3s",
      "display-k1xSpc": "x3nfvp2",
      "fontFamily-kMv6JI": "x43irar",
      "fontSize-kGuDYH": "x1cup61c",
      "fontWeight-k63SB2": "xujcg47",
      "gap-kOIVth": "x1baocgg",
      "justifyContent-kjj79g": "xl56j7k",
      "lineHeight-kLWn49": "x1u9v6ox",
      "opacity-kSiTet": "x185tz0s",
      "outline-kI3sdo": "xfqlk9i",
      "outlineOffset-kInvED": "x1hl8ikr",
      "textDecoration-kybGjl": "x1hl2dhg",
      "transitionDuration-kIyJzY": "xcfkz4t",
      "transitionProperty-k1ekBW": "x1eaenvl",
      "transitionTimingFunction-kAMwcw": "x15qba8o",
      "whiteSpace-khDVqt": "xuxw1ft",
      $$css: "my-agent:components/design-system/stylex/controls.js:162"
    },
    buttonSm: {
      "controls__controlStyles.buttonSm": "controls__controlStyles.buttonSm",
      "minHeight-kAzted": "xu97haq",
      "padding-kmVPX3": "xjgu6mc",
      $$css: "my-agent:components/design-system/stylex/controls.js:185"
    },
    buttonMd: {
      "controls__controlStyles.buttonMd": "controls__controlStyles.buttonMd",
      "minHeight-kAzted": "x1ba4aug",
      "padding-kmVPX3": "x17q67i7",
      $$css: "my-agent:components/design-system/stylex/controls.js:189"
    },
    buttonPrimary: {
      "controls__controlStyles.buttonPrimary": "controls__controlStyles.buttonPrimary",
      "backgroundColor-kWkggS": "xisamgg x1y2ag8f",
      "borderColor-kVAM5u": "x1kqwip6",
      "color-kMwMTN": "xzn77dy",
      $$css: "my-agent:components/design-system/stylex/controls.js:193"
    },
    buttonSecondary: {
      "controls__controlStyles.buttonSecondary": "controls__controlStyles.buttonSecondary",
      "backgroundColor-kWkggS": "xbfg7vj x1ylul73",
      "borderColor-kVAM5u": "x1yi43by",
      "color-kMwMTN": "xzam3hi",
      $$css: "my-agent:components/design-system/stylex/controls.js:198"
    },
    buttonDanger: {
      "controls__controlStyles.buttonDanger": "controls__controlStyles.buttonDanger",
      "backgroundColor-kWkggS": "xp2euoe x2nrtib",
      "borderColor-kVAM5u": "x3unyxx",
      "color-kMwMTN": "xzn77dy",
      $$css: "my-agent:components/design-system/stylex/controls.js:203"
    },
    buttonGhost: {
      "controls__controlStyles.buttonGhost": "controls__controlStyles.buttonGhost",
      "backgroundColor-kWkggS": "xjbqb8w x1ylul73",
      "borderColor-kVAM5u": "x9r1u3d",
      "color-kMwMTN": "x4j61rs",
      $$css: "my-agent:components/design-system/stylex/controls.js:208"
    },
    iconButton: {
      "controls__controlStyles.iconButton": "controls__controlStyles.iconButton",
      "alignItems-kGNEyG": "x6s0dn4",
      "appearance-kysU6D": "xjyslct",
      "backgroundColor-kWkggS": "xjbqb8w x1ylul73",
      "borderColor-kVAM5u": "x9r1u3d x16znfdb",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xo854b3 x1f0c75h",
      "cursor-kkrTdU": "x1ypdohk x1s07b3s",
      "display-k1xSpc": "x3nfvp2",
      "height-kZKoxP": "x90ne7k",
      "justifyContent-kjj79g": "xl56j7k",
      "opacity-kSiTet": "x185tz0s",
      "outline-kI3sdo": "xfqlk9i",
      "outlineOffset-kInvED": "x1y3gkto",
      "padding-kmVPX3": "x1717udv",
      "width-kzqmXN": "x1691je0",
      $$css: "my-agent:components/design-system/stylex/controls.js:213"
    },
    badge: {
      "controls__controlStyles.badge": "controls__controlStyles.badge",
      "alignItems-kGNEyG": "x6s0dn4",
      "borderRadius-kaIpWk": "xnazypp",
      "display-k1xSpc": "x3nfvp2",
      "fontFamily-kMv6JI": "x43irar",
      "fontSize-kGuDYH": "x18xktdw",
      "fontWeight-k63SB2": "xujcg47",
      "lineHeight-kLWn49": "xy07zmh",
      "minHeight-kAzted": "xe0957l",
      "padding-kmVPX3": "x11m1d50",
      "whiteSpace-khDVqt": "xuxw1ft",
      $$css: "my-agent:components/design-system/stylex/controls.js:232"
    },
    badgeNeutral: {
      "controls__controlStyles.badgeNeutral": "controls__controlStyles.badgeNeutral",
      "backgroundColor-kWkggS": "xq0kyp4",
      "color-kMwMTN": "xo854b3",
      $$css: "my-agent:components/design-system/stylex/controls.js:244"
    },
    badgeSuccess: {
      "controls__controlStyles.badgeSuccess": "controls__controlStyles.badgeSuccess",
      "backgroundColor-kWkggS": "xu1mr6b",
      "color-kMwMTN": "x1kx26uz",
      $$css: "my-agent:components/design-system/stylex/controls.js:245"
    },
    badgeWarning: {
      "controls__controlStyles.badgeWarning": "controls__controlStyles.badgeWarning",
      "backgroundColor-kWkggS": "xzur3x9",
      "color-kMwMTN": "x15u823f",
      $$css: "my-agent:components/design-system/stylex/controls.js:246"
    },
    badgeDanger: {
      "controls__controlStyles.badgeDanger": "controls__controlStyles.badgeDanger",
      "backgroundColor-kWkggS": "xdknhm1",
      "color-kMwMTN": "xhlxirx",
      $$css: "my-agent:components/design-system/stylex/controls.js:247"
    },
    badgeInfo: {
      "controls__controlStyles.badgeInfo": "controls__controlStyles.badgeInfo",
      "backgroundColor-kWkggS": "xdhltx3",
      "color-kMwMTN": "x7xlkyz",
      $$css: "my-agent:components/design-system/stylex/controls.js:248"
    },
    badgeReview: {
      "controls__controlStyles.badgeReview": "controls__controlStyles.badgeReview",
      "backgroundColor-kWkggS": "x1qru5d7",
      "color-kMwMTN": "x11pqodi",
      $$css: "my-agent:components/design-system/stylex/controls.js:249"
    },
    notice: {
      "controls__controlStyles.notice": "controls__controlStyles.notice",
      "backgroundColor-kWkggS": "xq0kyp4",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xzam3hi",
      "display-k1xSpc": "xrvj5dj",
      "fontFamily-kMv6JI": "x43irar",
      "fontSize-kGuDYH": "x1cup61c",
      "gap-kOIVth": "x1i5ola1",
      "lineHeight-kLWn49": "x1u9v6ox",
      "padding-kmVPX3": "xaqiuiy",
      $$css: "my-agent:components/design-system/stylex/controls.js:250"
    },
    noticeSuccess: {
      "controls__controlStyles.noticeSuccess": "controls__controlStyles.noticeSuccess",
      "backgroundColor-kWkggS": "xu1mr6b",
      "borderColor-kVAM5u": "xjwu2bq",
      "color-kMwMTN": "x1kx26uz",
      $$css: "my-agent:components/design-system/stylex/controls.js:263"
    },
    noticeWarning: {
      "controls__controlStyles.noticeWarning": "controls__controlStyles.noticeWarning",
      "backgroundColor-kWkggS": "xzur3x9",
      "borderColor-kVAM5u": "x1rnp7q2",
      "color-kMwMTN": "x15u823f",
      $$css: "my-agent:components/design-system/stylex/controls.js:264"
    },
    noticeDanger: {
      "controls__controlStyles.noticeDanger": "controls__controlStyles.noticeDanger",
      "backgroundColor-kWkggS": "xdknhm1",
      "borderColor-kVAM5u": "x3unyxx",
      "color-kMwMTN": "xhlxirx",
      $$css: "my-agent:components/design-system/stylex/controls.js:265"
    },
    noticeInfo: {
      "controls__controlStyles.noticeInfo": "controls__controlStyles.noticeInfo",
      "backgroundColor-kWkggS": "xdhltx3",
      "borderColor-kVAM5u": "xkeelil",
      "color-kMwMTN": "x7xlkyz",
      $$css: "my-agent:components/design-system/stylex/controls.js:266"
    },
    noticeTitle: {
      "controls__controlStyles.noticeTitle": "controls__controlStyles.noticeTitle",
      "fontWeight-k63SB2": "xujcg47",
      $$css: "my-agent:components/design-system/stylex/controls.js:267"
    },
    dialogOverlay: {
      "controls__controlStyles.dialogOverlay": "controls__controlStyles.dialogOverlay",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "x1ixf6sa",
      "display-k1xSpc": "x78zum5",
      "inset-kpwlN0": "x10a8y8t",
      "justifyContent-kjj79g": "xl56j7k",
      "padding-kmVPX3": "x11etush",
      "position-kVAEAm": "xixxii4",
      "zIndex-kY2c9j": "x1478y4x",
      $$css: "my-agent:components/design-system/stylex/controls.js:270"
    },
    dialogPanel: {
      "controls__controlStyles.dialogPanel": "controls__controlStyles.dialogPanel",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x1yi43by",
      "borderRadius-kaIpWk": "x1a8t66s",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "boxShadow-kGVxlE": "x1op9wgr",
      "color-kMwMTN": "xzam3hi",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "maxHeight-kskxy": "xy2oaap",
      "overflow-kVQacm": "xb3r6kr",
      "width-kzqmXN": "x1cy49o3",
      $$css: "my-agent:components/design-system/stylex/controls.js:280"
    },
    dialogHeader: {
      "controls__controlStyles.dialogHeader": "controls__controlStyles.dialogHeader",
      "alignItems-kGNEyG": "x6s0dn4",
      "borderBottomColor-kL6WhQ": "xu964pa",
      "borderBottomStyle-kfdmCh": "xxdu08m",
      "borderBottomWidth-kt9PQ7": "x2x41l1",
      "display-k1xSpc": "x78zum5",
      "justifyContent-kjj79g": "x1qughib",
      "padding-kmVPX3": "xmasfez",
      $$css: "my-agent:components/design-system/stylex/controls.js:294"
    },
    dialogTitle: {
      "controls__controlStyles.dialogTitle": "controls__controlStyles.dialogTitle",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "xypbdpq",
      "fontWeight-k63SB2": "xcdcd16",
      "lineHeight-kLWn49": "xq0jqso",
      "margin-kogj98": "x1ghz6dp",
      $$css: "my-agent:components/design-system/stylex/controls.js:303"
    },
    dialogBody: {
      "controls__controlStyles.dialogBody": "controls__controlStyles.dialogBody",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "xcu8gk1",
      "minHeight-kAzted": "x2lwn1j",
      "overflowY-kORKVm": "x1odjw0f",
      "padding-kmVPX3": "x1vx3so4",
      $$css: "my-agent:components/design-system/stylex/controls.js:310"
    },
    dialogFooter: {
      "controls__controlStyles.dialogFooter": "controls__controlStyles.dialogFooter",
      "alignItems-kGNEyG": "x6s0dn4",
      "borderTopColor-kLZC3w": "xxxrwdy",
      "borderTopStyle-kPef9Z": "x13fuv20",
      "borderTopWidth-kEafiO": "x178xt8z",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x168ap1u",
      "justifyContent-kjj79g": "x13a6bvl",
      "padding-kmVPX3": "xmasfez",
      $$css: "my-agent:components/design-system/stylex/controls.js:317"
    },
    emptyState: {
      "controls__controlStyles.emptyState": "controls__controlStyles.emptyState",
      "alignItems-kGNEyG": "x6s0dn4",
      "color-kMwMTN": "xo854b3",
      "display-k1xSpc": "xrvj5dj",
      "fontFamily-kMv6JI": "x43irar",
      "fontSize-kGuDYH": "x1cup61c",
      "gap-kOIVth": "x168ap1u",
      "justifyItems-kAPf3g": "x1o2pa38",
      "lineHeight-kLWn49": "x1u9v6ox",
      "minHeight-kAzted": "x7v6ubd",
      "padding-kmVPX3": "x11etush",
      "textAlign-k9WMMc": "x2b8uid",
      $$css: "my-agent:components/design-system/stylex/controls.js:327"
    },
    selectRoot: {
      "controls__controlStyles.selectRoot": "controls__controlStyles.selectRoot",
      "fontFamily-kMv6JI": "x43irar",
      "minWidth-k7Eaqz": "xeuugli",
      "position-kVAEAm": "x1n2onr6",
      $$css: "my-agent:components/design-system/stylex/controls.js:340"
    },
    selectControl: {
      "controls__controlStyles.selectControl": "controls__controlStyles.selectControl",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x1yi43by",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "display-k1xSpc": "xrvj5dj",
      "gridTemplateColumns-kumcoG": "xxfwaov",
      "minHeight-kAzted": "xu97haq",
      "outline-kI3sdo": "x1tpfn1o",
      "outlineOffset-kInvED": "x1y3gkto",
      $$css: "my-agent:components/design-system/stylex/controls.js:345"
    },
    selectInput: {
      "controls__controlStyles.selectInput": "controls__controlStyles.selectInput",
      "backgroundColor-kWkggS": "xjbqb8w",
      "borderStyle-ksu8eU": "xng3xce",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "xjb2p0i",
      "fontSize-kGuDYH": "xyeytgb",
      "fontWeight-k63SB2": "xujcg47",
      "lineHeight-kLWn49": "x1e6ixt1",
      "minWidth-k7Eaqz": "xeuugli",
      "outline-kI3sdo": "x1a2a7pz",
      "padding-kmVPX3": "x14xa1fv",
      "textOverflow-kg5iWk": "xlyipyv",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:components/design-system/stylex/controls.js:358"
    },
    selectAdornment: {
      "controls__controlStyles.selectAdornment": "controls__controlStyles.selectAdornment",
      "alignItems-kGNEyG": "x6s0dn4",
      "color-kMwMTN": "xo854b3",
      "display-k1xSpc": "x3nfvp2",
      "padding-kmVPX3": "x1snxoi2",
      "pointerEvents-kfzvcC": "x47corl",
      $$css: "my-agent:components/design-system/stylex/controls.js:372"
    },
    selectChevron: {
      "controls__controlStyles.selectChevron": "controls__controlStyles.selectChevron",
      "display-k1xSpc": "x1lliihq",
      "transitionDuration-kIyJzY": "xcfkz4t",
      "transitionProperty-k1ekBW": "x11xpdln",
      $$css: "my-agent:components/design-system/stylex/controls.js:379"
    },
    selectMenu: {
      "controls__controlStyles.selectMenu": "controls__controlStyles.selectMenu",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x1yi43by",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "boxShadow-kGVxlE": "xjdkkca",
      "boxSizing-kB7OPa": "x9f619",
      "listStyle-kB88ic": "xe8uvvx",
      "margin-kogj98": "x1hrhwvu",
      "maxHeight-kskxy": "xgil1bq",
      "overflowY-kORKVm": "x1odjw0f",
      "padding-kmVPX3": "x1qgal7",
      "width-kzqmXN": "xh8yej3",
      "zIndex-kY2c9j": "x1355qak",
      $$css: "my-agent:components/design-system/stylex/controls.js:384"
    },
    selectOption: {
      "controls__controlStyles.selectOption": "controls__controlStyles.selectOption",
      "alignItems-kGNEyG": "x6s0dn4",
      "color-kMwMTN": "xzam3hi",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x78zum5",
      "fontFamily-kMv6JI": "x43irar",
      "fontSize-kGuDYH": "xyeytgb",
      "fontWeight-k63SB2": "xo1l8bm",
      "gap-kOIVth": "x168ap1u",
      "lineHeight-kLWn49": "x1e6ixt1",
      "minHeight-kAzted": "x21xpn4",
      "minWidth-k7Eaqz": "xeuugli",
      "padding-kmVPX3": "xaqiuiy",
      $$css: "my-agent:components/design-system/stylex/controls.js:400"
    },
    selectOptionActive: {
      "controls__controlStyles.selectOptionActive": "controls__controlStyles.selectOptionActive",
      "backgroundColor-kWkggS": "xq0kyp4",
      $$css: "my-agent:components/design-system/stylex/controls.js:414"
    },
    selectOptionSelected: {
      "controls__controlStyles.selectOptionSelected": "controls__controlStyles.selectOptionSelected",
      "backgroundColor-kWkggS": "x1ahhr0g",
      "color-kMwMTN": "x4j61rs",
      "fontWeight-k63SB2": "xujcg47",
      $$css: "my-agent:components/design-system/stylex/controls.js:417"
    },
    selectOptionDisabled: {
      "controls__controlStyles.selectOptionDisabled": "controls__controlStyles.selectOptionDisabled",
      "cursor-kkrTdU": "x1h6gzvc",
      "opacity-kSiTet": "x1ekss9e",
      $$css: "my-agent:components/design-system/stylex/controls.js:422"
    },
    selectOptionLayout: {
      "controls__controlStyles.selectOptionLayout": "controls__controlStyles.selectOptionLayout",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "x168ap1u",
      "gridTemplateColumns-kumcoG": "xxfwaov",
      "minWidth-k7Eaqz": "xeuugli",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:components/design-system/stylex/controls.js:426"
    },
    selectOptionCopy: {
      "controls__controlStyles.selectOptionCopy": "controls__controlStyles.selectOptionCopy",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "x195vfkc",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:components/design-system/stylex/controls.js:434"
    },
    selectOptionLabel: {
      "controls__controlStyles.selectOptionLabel": "controls__controlStyles.selectOptionLabel",
      "overflow-kVQacm": "xb3r6kr",
      "textOverflow-kg5iWk": "xlyipyv",
      "whiteSpace-khDVqt": "xuxw1ft",
      $$css: "my-agent:components/design-system/stylex/controls.js:439"
    },
    selectOptionDescription: {
      "controls__controlStyles.selectOptionDescription": "controls__controlStyles.selectOptionDescription",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "xew6w6r",
      "fontWeight-k63SB2": "xo1l8bm",
      "lineHeight-kLWn49": "xqbw90o",
      "overflow-kVQacm": "xb3r6kr",
      "textOverflow-kg5iWk": "xlyipyv",
      "whiteSpace-khDVqt": "xuxw1ft",
      $$css: "my-agent:components/design-system/stylex/controls.js:444"
    },
    selectOptionStatus: {
      "controls__controlStyles.selectOptionStatus": "controls__controlStyles.selectOptionStatus",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "xyeytgb",
      "fontWeight-k63SB2": "xujcg47",
      "whiteSpace-khDVqt": "xuxw1ft",
      $$css: "my-agent:components/design-system/stylex/controls.js:454"
    },
    selectEmpty: {
      "controls__controlStyles.selectEmpty": "controls__controlStyles.selectEmpty",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "x43irar",
      "fontSize-kGuDYH": "xyeytgb",
      "lineHeight-kLWn49": "x1e6ixt1",
      "padding-kmVPX3": "xfg5ibo",
      $$css: "my-agent:components/design-system/stylex/controls.js:460"
    },
    previewPanel: {
      "controls__controlStyles.previewPanel": "controls__controlStyles.previewPanel",
      "backgroundColor-kWkggS": "x1ttc42c",
      "color-kMwMTN": "xzam3hi",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "x12wpag2",
      "alignContent-kfiyM8": "x10ukxgv",
      "minHeight-kAzted": "x1us19tq",
      "padding-kmVPX3": "x11etush",
      $$css: "my-agent:components/design-system/stylex/controls.js:467"
    },
    previewSection: {
      "controls__controlStyles.previewSection": "controls__controlStyles.previewSection",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "xcu8gk1",
      "padding-kmVPX3": "x1vx3so4",
      $$css: "my-agent:components/design-system/stylex/controls.js:476"
    },
    previewRow: {
      "controls__controlStyles.previewRow": "controls__controlStyles.previewRow",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "flexWrap-kwnvtZ": "x1a02dak",
      "gap-kOIVth": "x168ap1u",
      $$css: "my-agent:components/design-system/stylex/controls.js:485"
    },
    previewStack: {
      "controls__controlStyles.previewStack": "controls__controlStyles.previewStack",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "x168ap1u",
      $$css: "my-agent:components/design-system/stylex/controls.js:491"
    },
    previewTypeHeading: {
      "controls__controlStyles.previewTypeHeading": "controls__controlStyles.previewTypeHeading",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "xypbdpq",
      "fontWeight-k63SB2": "xcdcd16",
      "lineHeight-kLWn49": "xq0jqso",
      $$css: "my-agent:components/design-system/stylex/controls.js:495"
    },
    previewTypeBody: {
      "controls__controlStyles.previewTypeBody": "controls__controlStyles.previewTypeBody",
      "fontFamily-kMv6JI": "x43irar",
      "fontSize-kGuDYH": "xz46xeh",
      "fontWeight-k63SB2": "x1d0bnvh",
      "lineHeight-kLWn49": "x1xf0c2t",
      "margin-kogj98": "x1ghz6dp",
      $$css: "my-agent:components/design-system/stylex/controls.js:501"
    },
    previewTypeLabel: {
      "controls__controlStyles.previewTypeLabel": "controls__controlStyles.previewTypeLabel",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "x43irar",
      "fontSize-kGuDYH": "xyeytgb",
      "fontWeight-k63SB2": "xujcg47",
      "lineHeight-kLWn49": "x1e6ixt1",
      $$css: "my-agent:components/design-system/stylex/controls.js:508"
    }
  };

  // components/my-agent-classic-ui/stylex/composer.js
  var composerStyles = {
    composerBand: {
      "composer__composerStyles.composerBand": "composer__composerStyles.composerBand",
      "backgroundColor-kWkggS": "xjbqb8w",
      "boxSizing-kB7OPa": "x9f619",
      "flexShrink-kmuXW": "x2lah0s",
      "paddingBlock-k8WAf4": "x12bvszp",
      "paddingInline-kg3NbH": "x1z083uj",
      "position-kVAEAm": "x1n2onr6",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/composer.js:12"
    },
    composerShell: {
      "composer__composerStyles.composerShell": "composer__composerStyles.composerShell",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "x168ap1u",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/composer.js:20"
    },
    composerBox: {
      "composer__composerStyles.composerBox": "composer__composerStyles.composerBox",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x1yi43by xd4alyq",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "boxSizing-kB7OPa": "x9f619",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "xb9movc",
      "paddingBlock-k8WAf4": "x1h0azhd",
      "paddingInline-kg3NbH": "xuo94py",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/composer.js:26"
    },
    composerEditor: {
      "composer__composerStyles.composerEditor": "composer__composerStyles.composerEditor",
      "backgroundColor-kWkggS": "xjbqb8w",
      "borderStyle-ksu8eU": "xng3xce",
      "boxSizing-kB7OPa": "x9f619",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "xgpeb6w",
      "lineHeight-kLWn49": "xsm23h4",
      "maxHeight-kskxy": "x1hkcv85",
      "minHeight-kAzted": "x1wiwyrm",
      "outline-kI3sdo": "xk2swo9",
      "overflowY-kORKVm": "x1odjw0f",
      "paddingBlock-k8WAf4": "x12mau8q",
      "paddingInline-kg3NbH": "x4fbfiq",
      "resize-kHenm0": "xtt52l0",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/composer.js:42"
    },
    composerToolbar: {
      "composer__composerStyles.composerToolbar": "composer__composerStyles.composerToolbar",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x1baocgg",
      "justifyContent-kjj79g": "x1qughib",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/composer.js:59"
    },
    composerToolbarGroup: {
      "composer__composerStyles.composerToolbarGroup": "composer__composerStyles.composerToolbarGroup",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x1i5ola1",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/composer.js:66"
    },
    composerModelTrigger: {
      "composer__composerStyles.composerModelTrigger": "composer__composerStyles.composerModelTrigger",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "xjbqb8w",
      "borderStyle-ksu8eU": "xng3xce",
      "color-kMwMTN": "xo854b3 x1f0c75h",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x3nfvp2",
      "fontSize-kGuDYH": "x4z9k3i",
      "gap-kOIVth": "x1i5ola1",
      "height-kZKoxP": "x1gnnpzl",
      "maxWidth-ks0D6T": "xucsts",
      "minWidth-k7Eaqz": "xeuugli",
      "paddingInline-kg3NbH": "xzlrgxw",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/composer.js:72"
    },
    composerModelName: {
      "composer__composerStyles.composerModelName": "composer__composerStyles.composerModelName",
      "overflow-kVQacm": "xb3r6kr",
      "textOverflow-kg5iWk": "xlyipyv",
      "whiteSpace-khDVqt": "xuxw1ft",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/composer.js:86"
    },
    composerModelPopover: {
      "composer__composerStyles.composerModelPopover": "composer__composerStyles.composerModelPopover",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "bottom-krVfgx": "xdlbh9d",
      "boxShadow-kGVxlE": "xhey1pd",
      "boxSizing-kB7OPa": "x9f619",
      "color-kMwMTN": "xzam3hi",
      "fontSize-kGuDYH": "x4z9k3i",
      "left-kbCHJM": "xcmu3r9",
      "margin-kogj98": "x1ghz6dp",
      "maxHeight-kskxy": "x1u4bd8g",
      "overflowWrap-kHjlTd": "xj0a0fe",
      "padding-kmVPX3": "x1sk86g5",
      "right-kCIrl2": "xwukr4l",
      "top-k87sOh": "x80663w",
      "width-kzqmXN": "x13fw8lv",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/composer.js:91"
    },
    composerModelRow: {
      "composer__composerStyles.composerModelRow": "composer__composerStyles.composerModelRow",
      "display-k1xSpc": "x78zum5",
      "flexWrap-kwnvtZ": "x1a02dak",
      "gap-kOIVth": "x168ap1u",
      "justifyContent-kjj79g": "x1qughib",
      "marginTop-keoZOQ": "xa47gdo",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/composer.js:111"
    },
    composerIconButton: {
      "composer__composerStyles.composerIconButton": "composer__composerStyles.composerIconButton",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "xjbqb8w x1ylul73",
      "borderStyle-ksu8eU": "xng3xce",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "color-kMwMTN": "xo854b3",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x3nfvp2",
      "height-kZKoxP": "x1gnnpzl",
      "justifyContent-kjj79g": "xl56j7k",
      "opacity-kSiTet": "x1t5pwa4",
      "padding-kmVPX3": "x1717udv",
      "width-kzqmXN": "x1849jeq",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/composer.js:118"
    },
    composerPrimaryButton: {
      "composer__composerStyles.composerPrimaryButton": "composer__composerStyles.composerPrimaryButton",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "xisamgg x1y2ag8f x1oqui1x",
      "borderStyle-ksu8eU": "xng3xce",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "color-kMwMTN": "xzn77dy xncbdvr",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x3nfvp2",
      "height-kZKoxP": "x1gnnpzl",
      "justifyContent-kjj79g": "xl56j7k",
      "opacity-kSiTet": "xk0mbs4",
      "padding-kmVPX3": "x1717udv",
      "width-kzqmXN": "x1849jeq",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/composer.js:135"
    },
    composerDangerButton: {
      "composer__composerStyles.composerDangerButton": "composer__composerStyles.composerDangerButton",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "xdknhm1",
      "borderStyle-ksu8eU": "xng3xce",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "color-kMwMTN": "xhlxirx",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x3nfvp2",
      "height-kZKoxP": "x1gnnpzl",
      "justifyContent-kjj79g": "xl56j7k",
      "padding-kmVPX3": "x1717udv",
      "width-kzqmXN": "x1849jeq",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/composer.js:156"
    },
    composerAttachments: {
      "composer__composerStyles.composerAttachments": "composer__composerStyles.composerAttachments",
      "borderTopColor-kLZC3w": "xxxrwdy",
      "borderTopStyle-kPef9Z": "x13fuv20",
      "borderTopWidth-kEafiO": "x178xt8z",
      "display-k1xSpc": "x1s85apg",
      "flexWrap-kwnvtZ": "x1a02dak",
      "gap-kOIVth": "x168ap1u",
      "paddingTop-kLKAdn": "x1r0yrgj",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/composer.js:169"
    },
    composerAttachmentsVisible: {
      "composer__composerStyles.composerAttachmentsVisible": "composer__composerStyles.composerAttachmentsVisible",
      "display-k1xSpc": "x78zum5",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/composer.js:178"
    },
    composerAttachment: {
      "composer__composerStyles.composerAttachment": "composer__composerStyles.composerAttachment",
      "alignItems-kGNEyG": "x1cy8zhl",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "x1i5ola1",
      "maxWidth-ks0D6T": "x1chcg4z",
      "position-kVAEAm": "x1n2onr6",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/composer.js:181"
    },
    composerAttachmentImage: {
      "composer__composerStyles.composerAttachmentImage": "composer__composerStyles.composerAttachmentImage",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x1yi43by",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "height-kZKoxP": "x14baz6b",
      "objectFit-kVIFPx": "xl1xv1r",
      "width-kzqmXN": "x1d7z9mz",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/composer.js:189"
    },
    composerAttachmentRemove: {
      "composer__composerStyles.composerAttachmentRemove": "composer__composerStyles.composerAttachmentRemove",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "x1l9ydpy",
      "borderColor-kVAM5u": "xsvwg1g",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "x8qahuj",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x78zum5",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "height-kZKoxP": "x17rw0jw",
      "justifyContent-kjj79g": "xl56j7k",
      "padding-kmVPX3": "x1717udv",
      "position-kVAEAm": "x10l6tqk",
      "right-kCIrl2": "x1pzoy33",
      "top-k87sOh": "xndqk7f",
      "width-kzqmXN": "x17z2i9w",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/composer.js:199"
    },
    composerAttachmentName: {
      "composer__composerStyles.composerAttachmentName": "composer__composerStyles.composerAttachmentName",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "overflow-kVQacm": "xb3r6kr",
      "textOverflow-kg5iWk": "xlyipyv",
      "whiteSpace-khDVqt": "xuxw1ft",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/composer.js:219"
    },
    composerError: {
      "composer__composerStyles.composerError": "composer__composerStyles.composerError",
      "backgroundColor-kWkggS": "xdknhm1",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "color-kMwMTN": "xhlxirx",
      "fontSize-kGuDYH": "x1cup61c",
      "lineHeight-kLWn49": "x1u9v6ox",
      "paddingBlock-k8WAf4": "x1i2ekh2",
      "paddingInline-kg3NbH": "xuo94py",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/composer.js:228"
    },
    composerTokenInput: {
      "composer__composerStyles.composerTokenInput": "composer__composerStyles.composerTokenInput",
      "display-k1xSpc": "x1lliihq",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/composer.js:237"
    },
    composerToken: {
      "composer__composerStyles.composerToken": "composer__composerStyles.composerToken",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "xq0kyp4",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "color-kMwMTN": "xzam3hi",
      "display-k1xSpc": "x3nfvp2",
      "fontSize-kGuDYH": "x1cup61c",
      "gap-kOIVth": "x1ed6fcf",
      "lineHeight-kLWn49": "x1dbl2gt",
      "marginInline-kUOVxO": "x1dhlr3c",
      "maxWidth-ks0D6T": "x193iq5w",
      "paddingBlock-k8WAf4": "xsplgde",
      "paddingInline-kg3NbH": "xzlrgxw",
      "verticalAlign-kXLuUW": "x11njtxf",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/composer.js:240"
    },
    composerTokenRemove: {
      "composer__composerStyles.composerTokenRemove": "composer__composerStyles.composerTokenRemove",
      "alignItems-kGNEyG": "x6s0dn4",
      "color-kMwMTN": "xo854b3",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x3nfvp2",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/composer.js:255"
    },
    composerMenu: {
      "composer__composerStyles.composerMenu": "composer__composerStyles.composerMenu",
      "zIndex-kY2c9j": "x1u8a7rm",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/composer.js:261"
    },
    composerMenuContent: {
      "composer__composerStyles.composerMenuContent": "composer__composerStyles.composerMenuContent",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderRadius-kaIpWk": "x1lpxpf2",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "boxShadow-kGVxlE": "xjdkkca",
      "fontSize-kGuDYH": "x1cup61c",
      "maxHeight-kskxy": "x1xiyphd",
      "overflow-kVQacm": "xysyzu8",
      "padding-kmVPX3": "x1qgal7",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/composer.js:264"
    },
    composerMenuItem: {
      "composer__composerStyles.composerMenuItem": "composer__composerStyles.composerMenuItem",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "cursor-kkrTdU": "x1ypdohk",
      "overflow-kVQacm": "xb3r6kr",
      "paddingBlock-k8WAf4": "x1i2ekh2",
      "paddingInline-kg3NbH": "xuo94py",
      "textOverflow-kg5iWk": "xlyipyv",
      "whiteSpace-khDVqt": "xuxw1ft",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/composer.js:276"
    },
    folioAnnotationDock: {
      "composer__composerStyles.folioAnnotationDock": "composer__composerStyles.folioAnnotationDock",
      "position-kVAEAm": "x10l6tqk",
      "bottom-krVfgx": "x10w3d4m",
      "insetInlineStart-kLqNvP": "x169f3pf",
      "maxWidth-ks0D6T": "x199l9p1",
      "zIndex-kY2c9j": "x1u8a7rm",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/composer.js:285"
    },
    folioAnnotationList: {
      "composer__composerStyles.folioAnnotationList": "composer__composerStyles.folioAnnotationList",
      "position-kVAEAm": "x10l6tqk",
      "bottom-krVfgx": "x1jvywgs",
      "insetInlineStart-kLqNvP": "x1o0tod",
      "width-kzqmXN": "x180dqbn",
      "maxHeight-kskxy": "xbe37ce",
      "overflowY-kORKVm": "x1odjw0f",
      "boxSizing-kB7OPa": "x9f619",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x1yi43by",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "boxShadow-kGVxlE": "xjdkkca",
      "padding-kmVPX3": "x9ms5i6",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/composer.js:292"
    }
  };

  // components/my-agent-classic-ui/stylex/recipes.js
  var token = (name) => `var(--web-ui-${name})`;
  var ink = token("color-text");
  var mutedInk = token("color-text-muted");
  var paper = token("color-surface-muted");
  var paperRaised = token("color-surface");
  var paperMuted = token("color-canvas");
  var surfaceSubtle = token("color-surface-subtle");
  var rule = token("color-border");
  var ruleStrong = token("color-border-strong");
  var green = token("color-accent");
  var greenContrast = token("color-accent-contrast");
  var greenWash = token("color-accent-muted");
  var amber = token("color-warning");
  var amberWash = token("color-warning-muted");
  var red = token("color-danger");
  var redWash = token("color-danger-muted");
  var overlay = token("color-overlay");
  var blueInk = token("color-info");
  var blueWash = token("color-info-muted");
  var violetInk = token("color-review");
  var violetWash = token("color-review-muted");
  var sans = token("font-family-sans");
  var display = token("font-family-display");
  var mono = token("font-family-mono");
  var typeMicro = token("type-micro-size");
  var typeCaption = token("type-caption-size");
  var typeLabel = token("type-label-size");
  var typeBodySmall = token("type-body-small-size");
  var typeBody = token("type-body-size");
  var typeBodyLarge = token("type-body-large-size");
  var typeHeadingSmall = token("type-heading-small-size");
  var typeHeading = token("type-heading-size");
  var typeCodeSmall = token("type-code-small-size");
  var typeCodeSmallLineHeight = token("type-code-small-line-height");
  var typeCode = token("type-code-size");
  var typeCodeLineHeight = token("type-code-line-height");
  var radiusControl = token("radius-control");
  var radiusDialog = token("radius-dialog");
  var radiusCircle = token("radius-circle");
  var elevationMenu = token("elevation-menu");
  var elevationDialog = token("elevation-dialog");
  var motionFast = token("motion-fast");
  var folioPaperSoft = `color-mix(in srgb, ${paperRaised} 36%, ${paper} 64%)`;
  var folioPaperMuted = `color-mix(in srgb, ${paperMuted} 55%, ${paper} 45%)`;
  var folioPaperWarm = `color-mix(in srgb, ${paperRaised} 72%, ${amberWash} 28%)`;
  var folioPaperEdge = `color-mix(in srgb, ${paper} 58%, ${rule} 42%)`;
  var folioAccentRule = `color-mix(in srgb, ${green} 42%, ${rule})`;
  var workbenchDividerWidth = token("space-workbench-divider-width");
  var workbenchDividerLine = token("style-workbench-divider-line");
  var workbenchSelectionEdge = token("space-workbench-selection-edge");
  var styles = {
    threadIndexBody: {
      "recipes__styles.threadIndexBody": "recipes__styles.threadIndexBody",
      "--agent-chat-bg": "x1e3db2m",
      "--agent-chat-fg": "x1cloh3g",
      "display-k1xSpc": "x78zum5",
      "flex-kUk6DE": "x98rzlu",
      "flexDirection-kXwgrk": "xdt5ytf",
      "minHeight-kAzted": "x2lwn1j",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:77"
    },
    field: {
      "recipes__styles.field": "recipes__styles.field",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "boxSizing-kB7OPa": "x9f619",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "xjb2p0i",
      "fontSize-kGuDYH": "x1cup61c",
      "minHeight-kAzted": "xu97haq",
      "outline-kI3sdo": "xtyp3i9",
      "outlineOffset-kInvED": "x13iak60",
      "padding-kmVPX3": "x1qmqqgu",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:85"
    },
    mobileListBody: {
      "recipes__styles.mobileListBody": "recipes__styles.mobileListBody",
      "--agent-chat-bg": "x1e3db2m",
      "--agent-chat-fg": "x1cloh3g",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:101"
    },
    mobileEmptyTitle: {
      "recipes__styles.mobileEmptyTitle": "recipes__styles.mobileEmptyTitle",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "x19d36u7",
      "fontWeight-k63SB2": "x1s688f",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:106"
    },
    mobileEmptyHint: {
      "recipes__styles.mobileEmptyHint": "recipes__styles.mobileEmptyHint",
      "fontSize-kGuDYH": "xyeytgb",
      "marginTop-keoZOQ": "x1ok221b",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:112"
    },
    disclosureGlyph: {
      "recipes__styles.disclosureGlyph": "recipes__styles.disclosureGlyph",
      "color-kMwMTN": "xo854b3",
      "flexShrink-kmuXW": "x2lah0s",
      "height-kZKoxP": "x1kpxq89",
      "width-kzqmXN": "xsmyaan",
      "transform-k3aq6I": "x144clck",
      "transitionDuration-kIyJzY": "xgdialr",
      "transitionProperty-k1ekBW": "x11xpdln",
      "@media (prefers-reduced-motion: reduce)_transitionDuration-k6CgDc": "x12w9bfk",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:124"
    },
    empty: {
      "recipes__styles.empty": "recipes__styles.empty",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "xgpeb6w",
      "lineHeight-kLWn49": "x1evy7pa",
      "padding-kmVPX3": "x1n79iv5",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:136"
    },
    emptyTitle: {
      "recipes__styles.emptyTitle": "recipes__styles.emptyTitle",
      "color-kMwMTN": "xzam3hi",
      "fontSize-kGuDYH": "x1jvydc1",
      "fontWeight-k63SB2": "x1s688f",
      "marginBottom-k1K539": "x12nagc",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:143"
    },
    emptyHint: {
      "recipes__styles.emptyHint": "recipes__styles.emptyHint",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:149"
    },
    error: {
      "recipes__styles.error": "recipes__styles.error",
      "backgroundColor-kWkggS": "xdknhm1",
      "borderColor-kVAM5u": "x3unyxx",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xhlxirx",
      "fontSize-kGuDYH": "x1cup61c",
      "lineHeight-kLWn49": "xfrs9s4",
      "padding-kmVPX3": "x1uzaqoa",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:154"
    },
    folioTrajectoryGroup: {
      "recipes__styles.folioTrajectoryGroup": "recipes__styles.folioTrajectoryGroup",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "x1v2ro7d",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:164"
    },
    folioTrajectoryToggle: {
      "recipes__styles.folioTrajectoryToggle": "recipes__styles.folioTrajectoryToggle",
      "alignItems-kGNEyG": "x6s0dn4",
      "appearance-kysU6D": "xjyslct",
      "backgroundColor-kWkggS": "x1u2x198",
      "borderBottomColor-kL6WhQ": "x1ws6nkb",
      "borderBottomStyle-kfdmCh": "x1q0q8m5",
      "borderBottomWidth-kt9PQ7": "xso031l",
      "borderLeftWidth-kZ1KPB": "xyj58a3",
      "borderRightWidth-kWqL5O": "xgfja2r",
      "borderTopColor-kLZC3w": "xxxrwdy",
      "borderTopStyle-kPef9Z": "x13fuv20",
      "borderTopWidth-kEafiO": "x178xt8z",
      "color-kMwMTN": "x4j61rs",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x78zum5",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "fontWeight-k63SB2": "xuv8nkb",
      "gap-kOIVth": "x1j9xkj6",
      "letterSpacing-kb6lSQ": "xwhmn0f",
      "outline-kI3sdo": "xtyp3i9",
      "outlineOffset-kInvED": "x7s97pk",
      "padding-kmVPX3": "x12s40zk",
      "textAlign-k9WMMc": "xdpxx8g",
      "textTransform-kP9fke": "xtvhhri",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:169"
    },
    folioTrajectoryChevron: {
      "recipes__styles.folioTrajectoryChevron": "recipes__styles.folioTrajectoryChevron",
      "fontSize-kGuDYH": "x1cup61c",
      "lineHeight-kLWn49": "xo5v014",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:196"
    },
    folioTrajectoryLabel: {
      "recipes__styles.folioTrajectoryLabel": "recipes__styles.folioTrajectoryLabel",
      "flex-kUk6DE": "x98rzlu",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:200"
    },
    folioTrajectoryItems: {
      "recipes__styles.folioTrajectoryItems": "recipes__styles.folioTrajectoryItems",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "x1v2ro7d",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:203"
    },
    folioTrajectoryImages: {
      "recipes__styles.folioTrajectoryImages": "recipes__styles.folioTrajectoryImages",
      "display-k1xSpc": "x78zum5",
      "flexWrap-kwnvtZ": "x1a02dak",
      "gap-kOIVth": "xmmi0ta",
      "padding-kmVPX3": "xxepmn2",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:208"
    },
    folioTrajectoryStatus: {
      "recipes__styles.folioTrajectoryStatus": "recipes__styles.folioTrajectoryStatus",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "padding-kmVPX3": "xs45064",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:214"
    },
    folioTrajectoryError: {
      "recipes__styles.folioTrajectoryError": "recipes__styles.folioTrajectoryError",
      "color-kMwMTN": "xhlxirx",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "padding-kmVPX3": "xs45064",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:220"
    },
    indexHeader: {
      "recipes__styles.indexHeader": "recipes__styles.indexHeader",
      "alignItems-kGNEyG": "x6s0dn4",
      "borderBottomColor-kL6WhQ": "x1ws6nkb",
      "borderBottomStyle-kfdmCh": "x1q0q8m5",
      "borderBottomWidth-kt9PQ7": "xso031l",
      "display-k1xSpc": "x78zum5",
      "justifyContent-kjj79g": "x1qughib",
      "padding-kmVPX3": "xp7cgd8",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:226"
    },
    indexHeadingGroup: {
      "recipes__styles.indexHeadingGroup": "recipes__styles.indexHeadingGroup",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:235"
    },
    indexCount: {
      "recipes__styles.indexCount": "recipes__styles.indexCount",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "x18xktdw",
      "margin-kogj98": "x1pz56wa",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:238"
    },
    threadCreateButton: {
      "recipes__styles.threadCreateButton": "recipes__styles.threadCreateButton",
      "backgroundColor-kWkggS": "xisamgg",
      "borderColor-kVAM5u": "x1kqwip6",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xzn77dy",
      "cursor-kkrTdU": "x1ypdohk",
      "fontFamily-kMv6JI": "xjb2p0i",
      "fontSize-kGuDYH": "x1cup61c",
      "fontWeight-k63SB2": "x1xlr1w8",
      "minHeight-kAzted": "x21xpn4",
      "outline-kI3sdo": "xtyp3i9",
      "outlineOffset-kInvED": "x7s97pk",
      "padding-kmVPX3": "x1otgul",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:243"
    },
    filters: {
      "recipes__styles.filters": "recipes__styles.filters",
      "borderBottomColor-kL6WhQ": "x1ws6nkb",
      "borderBottomStyle-kfdmCh": "x1q0q8m5",
      "borderBottomWidth-kt9PQ7": "xso031l",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "x167g77z",
      "padding-kmVPX3": "x1gqud3g",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:259"
    },
    threadList: {
      "recipes__styles.threadList": "recipes__styles.threadList",
      "display-k1xSpc": "x78zum5",
      "flex-kUk6DE": "x98rzlu",
      "flexDirection-kXwgrk": "xdt5ytf",
      "minHeight-kAzted": "x2lwn1j",
      "overflowY-kORKVm": "x1odjw0f",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:267"
    },
    threadGroup: {
      "recipes__styles.threadGroup": "recipes__styles.threadGroup",
      "borderBottomColor-kL6WhQ": "xkckr4a",
      "borderBottomStyle-kfdmCh": "x1tbapdt",
      "borderBottomWidth-kt9PQ7": "x1nxpncd",
      "flexShrink-kmuXW": "x2lah0s",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:274"
    },
    threadGroupToggle: {
      "recipes__styles.threadGroupToggle": "recipes__styles.threadGroupToggle",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "x1ttc42c x17veivm",
      "borderStyle-ksu8eU": "xng3xce",
      "color-kMwMTN": "xzam3hi",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x1j9xkj6",
      "minHeight-kAzted": "xu0aao5",
      "minWidth-k7Eaqz": "xeuugli",
      "outline-kI3sdo": "xtyp3i9",
      "outlineOffset-kInvED": "x1bqaal",
      "padding-kmVPX3": "xwln32d",
      "textAlign-k9WMMc": "xdpxx8g",
      "flex-kUk6DE": "x98rzlu",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:281"
    },
    threadGroupToggleIcon: {
      "recipes__styles.threadGroupToggleIcon": "recipes__styles.threadGroupToggleIcon",
      "color-kMwMTN": "xo854b3",
      "flexShrink-kmuXW": "x2lah0s",
      "height-kZKoxP": "x1kpxq89",
      "width-kzqmXN": "xsmyaan",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:299"
    },
    threadGroupLabel: {
      "recipes__styles.threadGroupLabel": "recipes__styles.threadGroupLabel",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "x1cup61c",
      "fontWeight-k63SB2": "x1xlr1w8",
      "letterSpacing-kb6lSQ": "x1yf5rgg",
      "lineHeight-kLWn49": "x132q4wb",
      "minWidth-k7Eaqz": "xeuugli",
      "overflow-kVQacm": "xb3r6kr",
      "textOverflow-kg5iWk": "xlyipyv",
      "whiteSpace-khDVqt": "xuxw1ft",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:305"
    },
    threadGroupItems: {
      "recipes__styles.threadGroupItems": "recipes__styles.threadGroupItems",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:316"
    },
    threadShell: {
      "recipes__styles.threadShell": "recipes__styles.threadShell",
      "borderBottomWidth-kt9PQ7": "x1qhh985",
      "outlineColor-kjBf7l": "x4blgkx",
      "outlineOffset-kInvED": "x6l55q4",
      "position-kVAEAm": "x1n2onr6",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:319"
    },
    threadItem: {
      "recipes__styles.threadItem": "recipes__styles.threadItem",
      "backgroundColor-kWkggS": "xjbqb8w xbzs8nc x1q6k4p7",
      "borderRadius-kaIpWk": "x2u8bby x1m4dq1k",
      "borderStyle-ksu8eU": "xng3xce",
      "boxShadow-kGVxlE": "xqtzvtq",
      "color-kMwMTN": "xzam3hi",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x1lliihq",
      "fontWeight-k63SB2": "x1s688f",
      "paddingBottom-kGO01o": "x1wdjwfa",
      "paddingLeft-kE3dHu": "x163pfp x1quiz7k",
      "paddingRight-kpe85a": "x1o8a8up",
      "paddingTop-kLKAdn": "x1blhfrz",
      "textAlign-k9WMMc": "xdpxx8g",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:332"
    },
    threadTree: {
      "recipes__styles.threadTree": "recipes__styles.threadTree",
      "display-k1xSpc": "x1lliihq",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:370"
    },
    threadBranchChildren: {
      "recipes__styles.threadBranchChildren": "recipes__styles.threadBranchChildren",
      "borderLeftColor-kaZRDh": "xry6n3d",
      "borderLeftStyle-k4WBpm": "x19ypqd9",
      "borderLeftWidth-kZ1KPB": "xe0pwq",
      "marginLeft-koQZXg": "xq1n1xh",
      "minWidth-k7Eaqz": "xeuugli",
      "paddingLeft-kE3dHu": "x6wrskw",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:374"
    },
    disclosureToggle: {
      "recipes__styles.disclosureToggle": "recipes__styles.disclosureToggle",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "xjbqb8w x13g7n6z",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "color-kMwMTN": "xo854b3",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x3nfvp2",
      "flexShrink-kmuXW": "x2lah0s",
      "height-kZKoxP": "xxk0z11",
      "justifyContent-kjj79g": "xl56j7k",
      "marginLeft-koQZXg": "x11yfylt",
      "marginRight-km5ZXQ": "x1x862rh",
      "outline-kI3sdo": "xtyp3i9",
      "transform-k3aq6I": "xos16hz",
      "transitionDuration-kIyJzY": "xgdialr",
      "transitionProperty-k1ekBW": "x11xpdln",
      "width-kzqmXN": "xvy4d1p",
      "@media (prefers-reduced-motion: reduce)_transitionDuration-k6CgDc": "x12w9bfk",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:389"
    },
    disclosureToggleMobile: {
      "recipes__styles.disclosureToggleMobile": "recipes__styles.disclosureToggleMobile",
      "backgroundColor-kWkggS": "xjbqb8w",
      "height-kZKoxP": "xxk0z11",
      "marginLeft-koQZXg": "xiz41ja",
      "marginRight-km5ZXQ": "x1yf7rl7",
      "width-kzqmXN": "xvy4d1p",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:417"
    },
    threadBranchAttention: {
      "recipes__styles.threadBranchAttention": "recipes__styles.threadBranchAttention",
      "opacity-kSiTet": "xf9vgkq",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:426"
    },
    threadTitle: {
      "recipes__styles.threadTitle": "recipes__styles.threadTitle",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "xgpeb6w",
      "gap-kOIVth": "x17d4w8g",
      "lineHeight-kLWn49": "x132q4wb",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:429"
    },
    threadMeta: {
      "recipes__styles.threadMeta": "recipes__styles.threadMeta",
      "color-kMwMTN": "xo854b3",
      "display-k1xSpc": "x78zum5",
      "flexWrap-kwnvtZ": "x1a02dak",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "gap-kOIVth": "x167g77z",
      "marginTop-keoZOQ": "x1k70j0n",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:438"
    },
    threadPreview: {
      "recipes__styles.threadPreview": "recipes__styles.threadPreview",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x1yi43by",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "boxShadow-kGVxlE": "xjdkkca",
      "boxSizing-kB7OPa": "x9f619",
      "color-kMwMTN": "xzam3hi",
      "maxHeight-kskxy": "x1dmywv1",
      "maxWidth-ks0D6T": "x1ryd2o9",
      "overflowY-kORKVm": "x1odjw0f",
      "padding-kmVPX3": "xw35obg",
      "pointerEvents-kfzvcC": "x67bb7w",
      "position-kVAEAm": "xixxii4",
      "width-kzqmXN": "x1fwfoet",
      "zIndex-kY2c9j": "xf5e64p",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:447"
    },
    threadPreviewHeader: {
      "recipes__styles.threadPreviewHeader": "recipes__styles.threadPreviewHeader",
      "alignItems-kGNEyG": "x1cy8zhl",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x1af02g3",
      "justifyContent-kjj79g": "x1qughib",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:467"
    },
    threadPreviewTitle: {
      "recipes__styles.threadPreviewTitle": "recipes__styles.threadPreviewTitle",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "x1g2vprg",
      "fontWeight-k63SB2": "x1xlr1w8",
      "lineHeight-kLWn49": "xwn7fz2",
      "minWidth-k7Eaqz": "xeuugli",
      "overflowWrap-kHjlTd": "xj0a0fe",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:473"
    },
    threadPreviewState: {
      "recipes__styles.threadPreviewState": "recipes__styles.threadPreviewState",
      "backgroundColor-kWkggS": "x1ahhr0g",
      "borderColor-kVAM5u": "xvn16rh",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "x4j61rs",
      "flexShrink-kmuXW": "x2lah0s",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "padding-kmVPX3": "x18juh3m",
      "textTransform-kP9fke": "xtvhhri",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:481"
    },
    threadPreviewTiming: {
      "recipes__styles.threadPreviewTiming": "recipes__styles.threadPreviewTiming",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "lineHeight-kLWn49": "xfrs9s4",
      "margin-kogj98": "xe6w4ck",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:494"
    },
    threadPreviewDivider: {
      "recipes__styles.threadPreviewDivider": "recipes__styles.threadPreviewDivider",
      "borderTopColor-kLZC3w": "xxxrwdy",
      "borderTopStyle-kPef9Z": "x13fuv20",
      "borderTopWidth-kEafiO": "x178xt8z",
      "margin-kogj98": "x14mnh3j",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:501"
    },
    threadPreviewGrid: {
      "recipes__styles.threadPreviewGrid": "recipes__styles.threadPreviewGrid",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "x18clois",
      "gridTemplateColumns-kumcoG": "x1hxcnyl",
      "margin-kogj98": "x1ghz6dp",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:507"
    },
    threadPreviewLabel: {
      "recipes__styles.threadPreviewLabel": "recipes__styles.threadPreviewLabel",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "margin-kogj98": "x1ghz6dp",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:513"
    },
    threadPreviewValue: {
      "recipes__styles.threadPreviewValue": "recipes__styles.threadPreviewValue",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "x1cup61c",
      "margin-kogj98": "x1ghz6dp",
      "minWidth-k7Eaqz": "xeuugli",
      "overflow-kVQacm": "xb3r6kr",
      "textOverflow-kg5iWk": "xlyipyv",
      "whiteSpace-khDVqt": "xuxw1ft",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:519"
    },
    threadAttention: {
      "recipes__styles.threadAttention": "recipes__styles.threadAttention",
      "borderRadius-kaIpWk": "x1rlkpou",
      "boxSizing-kB7OPa": "x9f619",
      "flex-kUk6DE": "x3psx0u",
      "height-kZKoxP": "xdk7pt",
      "width-kzqmXN": "x1xc55vz",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:529"
    },
    threadAttentionRunning: {
      "recipes__styles.threadAttentionRunning": "recipes__styles.threadAttentionRunning",
      "animationDuration-k44tkh": "xegkacw",
      "animationIterationCount-ko0y90": "xa4qsjk",
      "animationName-kKVMdj": "x1ka1v4i",
      "animationTimingFunction-kyAemX": "x1esw782",
      "borderBottomColor-kL6WhQ": "x1ws6nkb",
      "borderLeftColor-kaZRDh": "x656nhc",
      "borderRightColor-k26BEO": "x1sft1f",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderTopColor-kLZC3w": "x1mkelun",
      "borderWidth-kMzoRj": "xvndefy",
      "@media (prefers-reduced-motion: reduce)_animationName-kjO2d4": "x1aquc0h",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:538"
    },
    threadAttentionUnread: {
      "recipes__styles.threadAttentionUnread": "recipes__styles.threadAttentionUnread",
      "backgroundColor-kWkggS": "xisamgg",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:556"
    },
    threadAttentionUnreadFailed: {
      "recipes__styles.threadAttentionUnreadFailed": "recipes__styles.threadAttentionUnreadFailed",
      "backgroundColor-kWkggS": "xfiqc0o",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:561"
    },
    threadActionButton: {
      "recipes__styles.threadActionButton": "recipes__styles.threadActionButton",
      "backgroundColor-kWkggS": "xjbqb8w x1xbp5r9",
      "borderColor-kVAM5u": "x9r1u3d x16znfdb",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xo854b3 x1f0c75h",
      "cursor-kkrTdU": "x1ypdohk",
      "fontFamily-kMv6JI": "xjb2p0i",
      "fontSize-kGuDYH": "x9b3uko",
      "minHeight-kAzted": "x7hwdi7",
      "outline-kI3sdo": "xtyp3i9",
      "padding-kmVPX3": "x1m3ybwc",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:564"
    },
    threadMenuPanel: {
      "recipes__styles.threadMenuPanel": "recipes__styles.threadMenuPanel",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x1yi43by",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "boxShadow-kGVxlE": "xjdkkca",
      "minWidth-k7Eaqz": "x1fvg1xb",
      "padding-kmVPX3": "xfawy5m",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:580"
    },
    threadTagRegionHeader: {
      "recipes__styles.threadTagRegionHeader": "recipes__styles.threadTagRegionHeader",
      "alignItems-kGNEyG": "x1pha0wt",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x167g77z",
      "justifyContent-kjj79g": "x1qughib",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:590"
    },
    threadTagRegionTitle: {
      "recipes__styles.threadTagRegionTitle": "recipes__styles.threadTagRegionTitle",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "x9b3uko",
      "fontWeight-k63SB2": "x1xlr1w8",
      "letterSpacing-kb6lSQ": "x1dgsrnt",
      "textTransform-kP9fke": "xtvhhri",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:596"
    },
    threadTagList: {
      "recipes__styles.threadTagList": "recipes__styles.threadTagList",
      "display-k1xSpc": "x78zum5",
      "flexWrap-kwnvtZ": "x1a02dak",
      "gap-kOIVth": "x1jnr06f",
      "marginTop-keoZOQ": "x7r5mf7",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:603"
    },
    threadTag: {
      "recipes__styles.threadTag": "recipes__styles.threadTag",
      "alignItems-kGNEyG": "x6s0dn4",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "display-k1xSpc": "x3nfvp2",
      "fontFamily-kMv6JI": "xjb2p0i",
      "fontSize-kGuDYH": "x9b3uko",
      "gap-kOIVth": "x1ed6fcf",
      "lineHeight-kLWn49": "x1u7k74",
      "maxWidth-ks0D6T": "x193iq5w",
      "padding-kmVPX3": "x1dumkz1",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:609"
    },
    threadTagLabel: {
      "recipes__styles.threadTagLabel": "recipes__styles.threadTagLabel",
      "overflow-kVQacm": "xb3r6kr",
      "textOverflow-kg5iWk": "xlyipyv",
      "whiteSpace-khDVqt": "xuxw1ft",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:622"
    },
    threadTagRemove: {
      "recipes__styles.threadTagRemove": "recipes__styles.threadTagRemove",
      "backgroundColor-kWkggS": "xjbqb8w",
      "borderStyle-ksu8eU": "xng3xce",
      "color-kMwMTN": "x1heor9g",
      "cursor-kkrTdU": "x1ypdohk",
      "fontSize-kGuDYH": "x9b3uko",
      "lineHeight-kLWn49": "xo5v014",
      "padding-kmVPX3": "x1rdwyez",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:627"
    },
    threadTagOverflow: {
      "recipes__styles.threadTagOverflow": "recipes__styles.threadTagOverflow",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "x9b3uko",
      "padding-kmVPX3": "xbsehbd",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:636"
    },
    threadTagGray: {
      "recipes__styles.threadTagGray": "recipes__styles.threadTagGray",
      "backgroundColor-kWkggS": "x1ttc42c",
      "borderColor-kVAM5u": "x3m1fhv",
      "color-kMwMTN": "xo854b3",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:641"
    },
    threadTagRed: {
      "recipes__styles.threadTagRed": "recipes__styles.threadTagRed",
      "backgroundColor-kWkggS": "xdknhm1",
      "borderColor-kVAM5u": "x3unyxx",
      "color-kMwMTN": "xhlxirx",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:642"
    },
    threadTagOrange: {
      "recipes__styles.threadTagOrange": "recipes__styles.threadTagOrange",
      "backgroundColor-kWkggS": "xzur3x9",
      "borderColor-kVAM5u": "x1rnp7q2",
      "color-kMwMTN": "x15u823f",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:643"
    },
    threadTagGreen: {
      "recipes__styles.threadTagGreen": "recipes__styles.threadTagGreen",
      "backgroundColor-kWkggS": "x1ahhr0g",
      "borderColor-kVAM5u": "x1kqwip6",
      "color-kMwMTN": "x4j61rs",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:644"
    },
    threadTagBlue: {
      "recipes__styles.threadTagBlue": "recipes__styles.threadTagBlue",
      "backgroundColor-kWkggS": "xdhltx3",
      "borderColor-kVAM5u": "xkeelil",
      "color-kMwMTN": "x7xlkyz",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:645"
    },
    threadTagPurple: {
      "recipes__styles.threadTagPurple": "recipes__styles.threadTagPurple",
      "backgroundColor-kWkggS": "x1qru5d7",
      "borderColor-kVAM5u": "x15e1s9o",
      "color-kMwMTN": "x11pqodi",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:646"
    },
    threadTagEmpty: {
      "recipes__styles.threadTagEmpty": "recipes__styles.threadTagEmpty",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "x9b3uko",
      "fontStyle-kKX8nH": "x1k4tb9n",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:647"
    },
    threadTagEdit: {
      "recipes__styles.threadTagEdit": "recipes__styles.threadTagEdit",
      "backgroundColor-kWkggS": "xjbqb8w",
      "borderStyle-ksu8eU": "xng3xce",
      "color-kMwMTN": "x4j61rs",
      "cursor-kkrTdU": "x1ypdohk",
      "flexShrink-kmuXW": "x2lah0s",
      "fontFamily-kMv6JI": "xjb2p0i",
      "fontSize-kGuDYH": "x9b3uko",
      "padding-kmVPX3": "x1717udv",
      "textDecorationLine-kMnn75": "xujl8zx",
      "textUnderlineOffset-kcSHmL": "xrys4gj",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:652"
    },
    threadTagEditor: {
      "recipes__styles.threadTagEditor": "recipes__styles.threadTagEditor",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "x1j9xkj6",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:664"
    },
    threadTagEditorList: {
      "recipes__styles.threadTagEditorList": "recipes__styles.threadTagEditorList",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "x195vfkc",
      "listStyle-kB88ic": "xe8uvvx",
      "margin-kogj98": "x1ghz6dp",
      "maxHeight-kskxy": "xl5ka8d",
      "overflowY-kORKVm": "x1odjw0f",
      "padding-kmVPX3": "x1717udv",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:669"
    },
    threadTagEditorRow: {
      "recipes__styles.threadTagEditorRow": "recipes__styles.threadTagEditorRow",
      "alignItems-kGNEyG": "x6s0dn4",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "color-kMwMTN": "xzam3hi",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x17d4w8g",
      "fontSize-kGuDYH": "x9b3uko",
      "minWidth-k7Eaqz": "xeuugli",
      "padding-kmVPX3": "xbsehbd",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:679"
    },
    threadTagEditorRowSelected: {
      "recipes__styles.threadTagEditorRowSelected": "recipes__styles.threadTagEditorRowSelected",
      "backgroundColor-kWkggS": "x1ttc42c",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:689"
    },
    threadTagEditorToggle: {
      "recipes__styles.threadTagEditorToggle": "recipes__styles.threadTagEditorToggle",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "xjbqb8w",
      "borderStyle-ksu8eU": "xng3xce",
      "color-kMwMTN": "x1heor9g",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x3nfvp2",
      "flexShrink-kmuXW": "xs83m0k",
      "fontFamily-kMv6JI": "xjb2p0i",
      "gap-kOIVth": "x1nejdyq",
      "maxWidth-ks0D6T": "x193iq5w",
      "minWidth-k7Eaqz": "xeuugli",
      "padding-kmVPX3": "x1717udv",
      "textAlign-k9WMMc": "xdpxx8g",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:692"
    },
    threadTagEditorToggleBox: {
      "recipes__styles.threadTagEditorToggleBox": "recipes__styles.threadTagEditorToggleBox",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "flexShrink-kmuXW": "x2lah0s",
      "height-kZKoxP": "x18gnavp",
      "width-kzqmXN": "x1fxhmyf",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:709"
    },
    threadTagEditorToggleOff: {
      "recipes__styles.threadTagEditorToggleOff": "recipes__styles.threadTagEditorToggleOff",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x1yi43by",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:717"
    },
    threadTagEditorToggleOn: {
      "recipes__styles.threadTagEditorToggleOn": "recipes__styles.threadTagEditorToggleOn",
      "backgroundColor-kWkggS": "xisamgg",
      "borderColor-kVAM5u": "x1kqwip6",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:718"
    },
    threadTagEditorActions: {
      "recipes__styles.threadTagEditorActions": "recipes__styles.threadTagEditorActions",
      "display-k1xSpc": "x78zum5",
      "flexShrink-kmuXW": "x2lah0s",
      "gap-kOIVth": "x1nejdyq",
      "marginLeft-koQZXg": "x8x9d4c",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:719"
    },
    threadTagEditorAction: {
      "recipes__styles.threadTagEditorAction": "recipes__styles.threadTagEditorAction",
      "backgroundColor-kWkggS": "xjbqb8w",
      "borderStyle-ksu8eU": "xng3xce",
      "color-kMwMTN": "xo854b3",
      "cursor-kkrTdU": "x1ypdohk",
      "fontFamily-kMv6JI": "xjb2p0i",
      "fontSize-kGuDYH": "x9b3uko",
      "padding-kmVPX3": "x1717udv",
      "textDecorationLine-kMnn75": "xujl8zx",
      "textUnderlineOffset-kcSHmL": "xrys4gj",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:725"
    },
    threadTagEditorRename: {
      "recipes__styles.threadTagEditorRename": "recipes__styles.threadTagEditorRename",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x1nejdyq",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:736"
    },
    threadTagEditorInput: {
      "recipes__styles.threadTagEditorInput": "recipes__styles.threadTagEditorInput",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "xjb2p0i",
      "fontSize-kGuDYH": "x9b3uko",
      "minHeight-kAzted": "x50cjq",
      "minWidth-k7Eaqz": "xeuugli",
      "padding-kmVPX3": "x18juh3m",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:742"
    },
    threadTagEditorSave: {
      "recipes__styles.threadTagEditorSave": "recipes__styles.threadTagEditorSave",
      "backgroundColor-kWkggS": "xisamgg",
      "borderColor-kVAM5u": "x1kqwip6",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "x8qahuj",
      "cursor-kkrTdU": "x1ypdohk",
      "flexShrink-kmuXW": "x2lah0s",
      "fontFamily-kMv6JI": "xjb2p0i",
      "fontSize-kGuDYH": "x9b3uko",
      "padding-kmVPX3": "x10ed91l",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:756"
    },
    threadTagEditorCancel: {
      "recipes__styles.threadTagEditorCancel": "recipes__styles.threadTagEditorCancel",
      "backgroundColor-kWkggS": "xjbqb8w",
      "borderStyle-ksu8eU": "xng3xce",
      "color-kMwMTN": "xo854b3",
      "cursor-kkrTdU": "x1ypdohk",
      "flexShrink-kmuXW": "x2lah0s",
      "fontFamily-kMv6JI": "xjb2p0i",
      "fontSize-kGuDYH": "x9b3uko",
      "padding-kmVPX3": "x1717udv",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:769"
    },
    threadTagEditorConfirm: {
      "recipes__styles.threadTagEditorConfirm": "recipes__styles.threadTagEditorConfirm",
      "alignItems-kGNEyG": "x6s0dn4",
      "color-kMwMTN": "xhlxirx",
      "display-k1xSpc": "x78zum5",
      "flexWrap-kwnvtZ": "x1a02dak",
      "fontSize-kGuDYH": "x9b3uko",
      "gap-kOIVth": "x17d4w8g",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:779"
    },
    threadTagEditorConfirmDelete: {
      "recipes__styles.threadTagEditorConfirmDelete": "recipes__styles.threadTagEditorConfirmDelete",
      "backgroundColor-kWkggS": "xp2euoe",
      "borderColor-kVAM5u": "x3unyxx",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "x8qahuj",
      "cursor-kkrTdU": "x1ypdohk",
      "fontFamily-kMv6JI": "xjb2p0i",
      "fontSize-kGuDYH": "x9b3uko",
      "padding-kmVPX3": "x10ed91l",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:788"
    },
    threadTagEditorConfirmCancel: {
      "recipes__styles.threadTagEditorConfirmCancel": "recipes__styles.threadTagEditorConfirmCancel",
      "backgroundColor-kWkggS": "xjbqb8w",
      "borderStyle-ksu8eU": "xng3xce",
      "color-kMwMTN": "xo854b3",
      "cursor-kkrTdU": "x1ypdohk",
      "fontFamily-kMv6JI": "xjb2p0i",
      "fontSize-kGuDYH": "x9b3uko",
      "padding-kmVPX3": "x1717udv",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:800"
    },
    threadTagEditorEmpty: {
      "recipes__styles.threadTagEditorEmpty": "recipes__styles.threadTagEditorEmpty",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "x9b3uko",
      "margin-kogj98": "x1ghz6dp",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:809"
    },
    threadTagCreate: {
      "recipes__styles.threadTagCreate": "recipes__styles.threadTagCreate",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "x1nejdyq",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:814"
    },
    threadTagCreateRow: {
      "recipes__styles.threadTagCreateRow": "recipes__styles.threadTagCreateRow",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x1nejdyq",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:819"
    },
    threadTagCreateInput: {
      "recipes__styles.threadTagCreateInput": "recipes__styles.threadTagCreateInput",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xzam3hi",
      "flex-kUk6DE": "x1iojvbi",
      "fontFamily-kMv6JI": "xjb2p0i",
      "fontSize-kGuDYH": "x9b3uko",
      "minHeight-kAzted": "x7hwdi7",
      "minWidth-k7Eaqz": "xeuugli",
      "padding-kmVPX3": "x1whlmpv",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:824"
    },
    threadTagCreateSubmit: {
      "recipes__styles.threadTagCreateSubmit": "recipes__styles.threadTagCreateSubmit",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x1yi43by",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xzam3hi",
      "cursor-kkrTdU": "x1ypdohk",
      "fontFamily-kMv6JI": "xjb2p0i",
      "fontSize-kGuDYH": "x9b3uko",
      "padding-kmVPX3": "xdqdrvq",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:838"
    },
    threadTagColorRow: {
      "recipes__styles.threadTagColorRow": "recipes__styles.threadTagColorRow",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x17d4w8g",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:851"
    },
    threadTagColorLabel: {
      "recipes__styles.threadTagColorLabel": "recipes__styles.threadTagColorLabel",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "x9b3uko",
      "letterSpacing-kb6lSQ": "x1vyo3qp",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:856"
    },
    threadTagColors: {
      "recipes__styles.threadTagColors": "recipes__styles.threadTagColors",
      "display-k1xSpc": "x3nfvp2",
      "gap-kOIVth": "x1jnr06f",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:861"
    },
    threadTagColorSwatch: {
      "recipes__styles.threadTagColorSwatch": "recipes__styles.threadTagColorSwatch",
      "borderRadius-kaIpWk": "x16rqkct",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "cursor-kkrTdU": "x1ypdohk",
      "flexShrink-kmuXW": "x2lah0s",
      "height-kZKoxP": "x1kpxq89",
      "padding-kmVPX3": "x1717udv",
      "width-kzqmXN": "xsmyaan",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:866"
    },
    threadTagColorSwatchGray: {
      "recipes__styles.threadTagColorSwatchGray": "recipes__styles.threadTagColorSwatchGray",
      "backgroundColor-kWkggS": "x1ttc42c",
      "borderColor-kVAM5u": "x3m1fhv",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:876"
    },
    threadTagColorSwatchRed: {
      "recipes__styles.threadTagColorSwatchRed": "recipes__styles.threadTagColorSwatchRed",
      "backgroundColor-kWkggS": "xdknhm1",
      "borderColor-kVAM5u": "x3unyxx",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:877"
    },
    threadTagColorSwatchOrange: {
      "recipes__styles.threadTagColorSwatchOrange": "recipes__styles.threadTagColorSwatchOrange",
      "backgroundColor-kWkggS": "xzur3x9",
      "borderColor-kVAM5u": "x1rnp7q2",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:878"
    },
    threadTagColorSwatchGreen: {
      "recipes__styles.threadTagColorSwatchGreen": "recipes__styles.threadTagColorSwatchGreen",
      "backgroundColor-kWkggS": "x1ahhr0g",
      "borderColor-kVAM5u": "x1kqwip6",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:879"
    },
    threadTagColorSwatchBlue: {
      "recipes__styles.threadTagColorSwatchBlue": "recipes__styles.threadTagColorSwatchBlue",
      "backgroundColor-kWkggS": "xdhltx3",
      "borderColor-kVAM5u": "xkeelil",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:880"
    },
    threadTagColorSwatchPurple: {
      "recipes__styles.threadTagColorSwatchPurple": "recipes__styles.threadTagColorSwatchPurple",
      "backgroundColor-kWkggS": "x1qru5d7",
      "borderColor-kVAM5u": "x15e1s9o",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:881"
    },
    threadTagColorSwatchSelected: {
      "recipes__styles.threadTagColorSwatchSelected": "recipes__styles.threadTagColorSwatchSelected",
      "outlineColor-kjBf7l": "xitaufd",
      "outlineOffset-kInvED": "x1y3gkto",
      "outlineStyle-k3XXqK": "xaatb59",
      "outlineWidth-kMeerF": "x1qgsegg",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:883"
    },
    threadTagLimitNote: {
      "recipes__styles.threadTagLimitNote": "recipes__styles.threadTagLimitNote",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "x9b3uko",
      "margin-kogj98": "x1ghz6dp",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:889"
    },
    threadTagError: {
      "recipes__styles.threadTagError": "recipes__styles.threadTagError",
      "color-kMwMTN": "xhlxirx",
      "fontSize-kGuDYH": "x9b3uko",
      "margin-kogj98": "x1ghz6dp",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:894"
    },
    threadTagFilterSurface: {
      "recipes__styles.threadTagFilterSurface": "recipes__styles.threadTagFilterSurface",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "x17d4w8g",
      "gridColumn-kBCFzs": "x1osaytk",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:899"
    },
    threadTagFilterTrigger: {
      "recipes__styles.threadTagFilterTrigger": "recipes__styles.threadTagFilterTrigger",
      "alignItems-kGNEyG": "x6s0dn4",
      "alignSelf-kSGwAc": "xqcrz7y",
      "backgroundColor-kWkggS": "xjbqb8w x1xbp5r9",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xo854b3",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x3nfvp2",
      "fontFamily-kMv6JI": "xjb2p0i",
      "fontSize-kGuDYH": "x9b3uko",
      "gap-kOIVth": "x1nejdyq",
      "padding-kmVPX3": "x8lhhth",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:906"
    },
    threadTagFilterCount: {
      "recipes__styles.threadTagFilterCount": "recipes__styles.threadTagFilterCount",
      "backgroundColor-kWkggS": "xisamgg",
      "borderRadius-kaIpWk": "x1e6avla",
      "color-kMwMTN": "x8qahuj",
      "fontSize-kGuDYH": "x9b3uko",
      "minWidth-k7Eaqz": "x6taa2c",
      "padding-kmVPX3": "xehqz9p",
      "textAlign-k9WMMc": "x2b8uid",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:922"
    },
    threadTagFilter: {
      "recipes__styles.threadTagFilter": "recipes__styles.threadTagFilter",
      "display-k1xSpc": "x78zum5",
      "flexWrap-kwnvtZ": "x1a02dak",
      "gap-kOIVth": "x1jnr06f",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:931"
    },
    threadTagFilterChip: {
      "recipes__styles.threadTagFilterChip": "recipes__styles.threadTagFilterChip",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "cursor-kkrTdU": "x1ypdohk",
      "fontFamily-kMv6JI": "xjb2p0i",
      "fontSize-kGuDYH": "x9b3uko",
      "padding-kmVPX3": "x10ed91l",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:936"
    },
    threadTagFilterChipIdle: {
      "recipes__styles.threadTagFilterChipIdle": "recipes__styles.threadTagFilterChipIdle",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x3m1fhv",
      "color-kMwMTN": "xo854b3",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:945"
    },
    threadTagFilterChipSelected: {
      "recipes__styles.threadTagFilterChipSelected": "recipes__styles.threadTagFilterChipSelected",
      "backgroundColor-kWkggS": "x1ahhr0g",
      "borderColor-kVAM5u": "x1kqwip6",
      "color-kMwMTN": "x4j61rs",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:946"
    },
    threadTagFilterClear: {
      "recipes__styles.threadTagFilterClear": "recipes__styles.threadTagFilterClear",
      "alignSelf-kSGwAc": "xqcrz7y",
      "backgroundColor-kWkggS": "xjbqb8w",
      "borderStyle-ksu8eU": "xng3xce",
      "color-kMwMTN": "xo854b3",
      "cursor-kkrTdU": "x1ypdohk",
      "fontFamily-kMv6JI": "xjb2p0i",
      "fontSize-kGuDYH": "x9b3uko",
      "padding-kmVPX3": "x1717udv",
      "textDecorationLine-kMnn75": "xujl8zx",
      "textUnderlineOffset-kcSHmL": "xrys4gj",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:951"
    },
    threadPreviewTags: {
      "recipes__styles.threadPreviewTags": "recipes__styles.threadPreviewTags",
      "borderTopColor-kLZC3w": "xxxrwdy",
      "borderTopStyle-kPef9Z": "x13fuv20",
      "borderTopWidth-kEafiO": "x178xt8z",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "x17d4w8g",
      "paddingTop-kLKAdn": "x889kno",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:963"
    },
    threadMenuTags: {
      "recipes__styles.threadMenuTags": "recipes__styles.threadMenuTags",
      "backgroundColor-kWkggS": "xjbqb8w x1xbp5r9",
      "borderColor-kVAM5u": "x9r1u3d x16znfdb",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xo854b3 x1f0c75h",
      "cursor-kkrTdU": "x1ypdohk",
      "fontFamily-kMv6JI": "xjb2p0i",
      "fontSize-kGuDYH": "x9b3uko",
      "minHeight-kAzted": "x7hwdi7",
      "outline-kI3sdo": "xtyp3i9",
      "padding-kmVPX3": "x1m3ybwc",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:972"
    },
    mobileListHeader: {
      "recipes__styles.mobileListHeader": "recipes__styles.mobileListHeader",
      "alignItems-kGNEyG": "x6s0dn4",
      "borderBottomColor-kL6WhQ": "xu964pa",
      "borderBottomStyle-kfdmCh": "xxdu08m",
      "borderBottomWidth-kt9PQ7": "x2x41l1",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x1v2ro7d",
      "justifyContent-kjj79g": "x1qughib",
      "marginBottom-k1K539": "xod5an3",
      "padding-kmVPX3": "xkewg9e",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:986"
    },
    mobileHeadingGroup: {
      "recipes__styles.mobileHeadingGroup": "recipes__styles.mobileHeadingGroup",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:997"
    },
    mobileCount: {
      "recipes__styles.mobileCount": "recipes__styles.mobileCount",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "x18xktdw",
      "margin-kogj98": "x1pz56wa",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1000"
    },
    mobileNewButton: {
      "recipes__styles.mobileNewButton": "recipes__styles.mobileNewButton",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "xisamgg",
      "borderColor-kVAM5u": "x1kqwip6",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xzn77dy",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x3nfvp2",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "xz46xeh",
      "fontWeight-k63SB2": "x1xlr1w8",
      "height-kZKoxP": "x5kalc8",
      "justifyContent-kjj79g": "xl56j7k",
      "minWidth-k7Eaqz": "x4m7ku4",
      "padding-kmVPX3": "xhwt3jn",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1005"
    },
    mobileFiltersShell: {
      "recipes__styles.mobileFiltersShell": "recipes__styles.mobileFiltersShell",
      "borderBottomColor-kL6WhQ": "x1ws6nkb",
      "borderBottomStyle-kfdmCh": "x1q0q8m5",
      "borderBottomWidth-kt9PQ7": "xso031l",
      "marginBottom-k1K539": "xod5an3",
      "paddingBottom-kGO01o": "xsag5q8",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1023"
    },
    mobileFilters: {
      "recipes__styles.mobileFilters": "recipes__styles.mobileFilters",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "x167g77z",
      "gridTemplateColumns-kumcoG": "xnby9oq",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1030"
    },
    mobileField: {
      "recipes__styles.mobileField": "recipes__styles.mobileField",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x1yi43by",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "boxSizing-kB7OPa": "x9f619",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "xjb2p0i",
      "fontSize-kGuDYH": "x1cup61c",
      "minHeight-kAzted": "x141feeh",
      "minWidth-k7Eaqz": "xeuugli",
      "outline-kI3sdo": "xtyp3i9",
      "outlineOffset-kInvED": "x13iak60",
      "padding-kmVPX3": "xw7j2vy",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1035"
    },
    mobileThreadList: {
      "recipes__styles.mobileThreadList": "recipes__styles.mobileThreadList",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "x883omv",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1052"
    },
    mobileThreadGroup: {
      "recipes__styles.mobileThreadGroup": "recipes__styles.mobileThreadGroup",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1057"
    },
    mobileThreadGroupToggle: {
      "recipes__styles.mobileThreadGroupToggle": "recipes__styles.mobileThreadGroupToggle",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "xjbqb8w x1xbp5r9",
      "borderColor-kVAM5u": "xqt0086",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xzam3hi",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x167g77z",
      "minHeight-kAzted": "xgujvf1",
      "minWidth-k7Eaqz": "xeuugli",
      "outline-kI3sdo": "xtyp3i9",
      "outlineOffset-kInvED": "x7s97pk",
      "padding-kmVPX3": "x12s40zk",
      "textAlign-k9WMMc": "xdpxx8g",
      "flex-kUk6DE": "x98rzlu",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1060"
    },
    mobileThreadGroupLabel: {
      "recipes__styles.mobileThreadGroupLabel": "recipes__styles.mobileThreadGroupLabel",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "xgpeb6w",
      "fontWeight-k63SB2": "x1xlr1w8",
      "lineHeight-kLWn49": "x132q4wb",
      "minWidth-k7Eaqz": "xeuugli",
      "overflow-kVQacm": "xb3r6kr",
      "textOverflow-kg5iWk": "xlyipyv",
      "whiteSpace-khDVqt": "xuxw1ft",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1079"
    },
    mobileThreadGroupItems: {
      "recipes__styles.mobileThreadGroupItems": "recipes__styles.mobileThreadGroupItems",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "x1j9xkj6",
      "marginTop-keoZOQ": "x1rhet7l",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1089"
    },
    mobileThreadCardShell: {
      "recipes__styles.mobileThreadCardShell": "recipes__styles.mobileThreadCardShell",
      "minWidth-k7Eaqz": "xeuugli",
      "position-kVAEAm": "x1n2onr6",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1095"
    },
    mobileThreadCard: {
      "recipes__styles.mobileThreadCard": "recipes__styles.mobileThreadCard",
      "backgroundColor-kWkggS": "xbfg7vj xse5a22",
      "borderColor-kVAM5u": "xqt0086 x1lpyp08",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "boxSizing-kB7OPa": "x9f619",
      "color-kMwMTN": "xzam3hi",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x1lliihq",
      "fontWeight-k63SB2": "x1s688f",
      "minWidth-k7Eaqz": "xeuugli",
      "outlineColor-kjBf7l": "x4blgkx",
      "paddingBottom-kGO01o": "xxbrewl",
      "paddingLeft-kE3dHu": "xf18ygs x15r5vhk",
      "paddingRight-kpe85a": "x1o8a8up",
      "paddingTop-kLKAdn": "xzi3mdb",
      "textAlign-k9WMMc": "xdpxx8g",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1099"
    },
    mobileThreadTree: {
      "recipes__styles.mobileThreadTree": "recipes__styles.mobileThreadTree",
      "display-k1xSpc": "x1lliihq",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1125"
    },
    mobileThreadBranchChildren: {
      "recipes__styles.mobileThreadBranchChildren": "recipes__styles.mobileThreadBranchChildren",
      "borderLeftColor-kaZRDh": "xry6n3d",
      "borderLeftStyle-k4WBpm": "x19ypqd9",
      "borderLeftWidth-kZ1KPB": "xe0pwq",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "x1j9xkj6",
      "marginLeft-koQZXg": "xcco8mr",
      "marginTop-keoZOQ": "x1rhet7l",
      "paddingLeft-kE3dHu": "xyms1uu",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1129"
    },
    mobileBranchAttention: {
      "recipes__styles.mobileBranchAttention": "recipes__styles.mobileBranchAttention",
      "opacity-kSiTet": "xf9vgkq",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1140"
    },
    mobileThreadTitleRow: {
      "recipes__styles.mobileThreadTitleRow": "recipes__styles.mobileThreadTitleRow",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x1j9xkj6",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1143"
    },
    mobileThreadTitle: {
      "recipes__styles.mobileThreadTitle": "recipes__styles.mobileThreadTitle",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "x1jvydc1",
      "lineHeight-kLWn49": "x132q4wb",
      "margin-kogj98": "x1ghz6dp",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1149"
    },
    mobileThreadMeta: {
      "recipes__styles.mobileThreadMeta": "recipes__styles.mobileThreadMeta",
      "color-kMwMTN": "xo854b3",
      "display-k1xSpc": "x78zum5",
      "flexWrap-kwnvtZ": "x1a02dak",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "gap-kOIVth": "xzgdlkz",
      "lineHeight-kLWn49": "x1xfvgam",
      "marginTop-keoZOQ": "x1k70j0n",
      "overflow-kVQacm": "xb3r6kr",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1156"
    },
    mobileThreadAction: {
      "recipes__styles.mobileThreadAction": "recipes__styles.mobileThreadAction",
      "backgroundColor-kWkggS": "xq0kyp4 xfyv0b1",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xo854b3",
      "cursor-kkrTdU": "x1ypdohk",
      "fontFamily-kMv6JI": "xjb2p0i",
      "fontSize-kGuDYH": "x18xktdw",
      "minHeight-kAzted": "x21xpn4",
      "outline-kI3sdo": "xtyp3i9",
      "padding-kmVPX3": "x1u11clr",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1167"
    },
    mobileEmpty: {
      "recipes__styles.mobileEmpty": "recipes__styles.mobileEmpty",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x1yi43by",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "xbsl7fq",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xo854b3",
      "padding-kmVPX3": "x15wra9c",
      "textAlign-k9WMMc": "x2b8uid",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1181"
    },
    mobileFolioConversation: {
      "recipes__styles.mobileFolioConversation": "recipes__styles.mobileFolioConversation",
      "gap-kOIVth": "x1af02g3",
      "padding-kmVPX3": "x1tdhcf5",
      "scrollbarGutter-kZ7BSC": "x24f09q",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1191"
    },
    mobileFolioUserMessage: {
      "recipes__styles.mobileFolioUserMessage": "recipes__styles.mobileFolioUserMessage",
      "maxWidth-ks0D6T": "x1k5yvld",
      "padding-kmVPX3": "xg95sts",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1196"
    },
    mobileFolioText: {
      "recipes__styles.mobileFolioText": "recipes__styles.mobileFolioText",
      "fontSize-kGuDYH": "xgpeb6w",
      "lineHeight-kLWn49": "x1dbl2gt",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1200"
    },
    mobileFolioComposer: {
      "recipes__styles.mobileFolioComposer": "recipes__styles.mobileFolioComposer",
      "padding-kmVPX3": "xd35vpe",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1204"
    },
    mobileFolioComposerInput: {
      "recipes__styles.mobileFolioComposerInput": "recipes__styles.mobileFolioComposerInput",
      "fontSize-kGuDYH": "x1g2vprg",
      "minHeight-kAzted": "xvkrg5o",
      "padding-kmVPX3": "x1uzaqoa",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1207"
    },
    folioTitleRoot: {
      "recipes__styles.folioTitleRoot": "recipes__styles.folioTitleRoot",
      "backgroundColor-kWkggS": "xjbqb8w",
      "borderStyle-ksu8eU": "xng3xce",
      "flex-kUk6DE": "x98rzlu",
      "minWidth-k7Eaqz": "xeuugli",
      "padding-kmVPX3": "x1717udv",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1212"
    },
    folioTitleRow: {
      "recipes__styles.folioTitleRow": "recipes__styles.folioTitleRow",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1219"
    },
    folioTitleView: {
      "recipes__styles.folioTitleView": "recipes__styles.folioTitleView",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x167g77z",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1224"
    },
    folioTitle: {
      "recipes__styles.folioTitle": "recipes__styles.folioTitle",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "xosj86m",
      "fontWeight-k63SB2": "x1s688f",
      "lineHeight-kLWn49": "x1uo3zyz",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1230"
    },
    folioMeta: {
      "recipes__styles.folioMeta": "recipes__styles.folioMeta",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "letterSpacing-kb6lSQ": "x3gc2hl",
      "marginTop-keoZOQ": "x1k70j0n",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1237"
    },
    folioIconButton: {
      "recipes__styles.folioIconButton": "recipes__styles.folioIconButton",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "xfyv0b1",
      "borderColor-kVAM5u": "x16znfdb",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xo854b3",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x3nfvp2",
      "justifyContent-kjj79g": "xl56j7k",
      "minHeight-kAzted": "x1rz828m",
      "minWidth-k7Eaqz": "x17s4nb9",
      "padding-kmVPX3": "x14odnwx",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1244"
    },
    folioEditForm: {
      "recipes__styles.folioEditForm": "recipes__styles.folioEditForm",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x17d4w8g",
      "maxWidth-ks0D6T": "xapjn7j",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1259"
    },
    folioTitleInput: {
      "recipes__styles.folioTitleInput": "recipes__styles.folioTitleInput",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x1yi43by",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xzam3hi",
      "flex-kUk6DE": "x98rzlu",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "x1g2vprg",
      "minWidth-k7Eaqz": "xeuugli",
      "outline-kI3sdo": "xtyp3i9",
      "padding-kmVPX3": "x8lhhth",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1266"
    },
    folioBehaviorList: {
      "recipes__styles.folioBehaviorList": "recipes__styles.folioBehaviorList",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "flexWrap-kwnvtZ": "x1a02dak",
      "gap-kOIVth": "x1nejdyq",
      "marginTop-keoZOQ": "x1rhet7l",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1280"
    },
    folioBehaviorLabel: {
      "recipes__styles.folioBehaviorLabel": "recipes__styles.folioBehaviorLabel",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "letterSpacing-kb6lSQ": "x9pfba7",
      "textTransform-kP9fke": "xtvhhri",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1287"
    },
    folioBehaviorChip: {
      "recipes__styles.folioBehaviorChip": "recipes__styles.folioBehaviorChip",
      "backgroundColor-kWkggS": "x1ahhr0g",
      "borderColor-kVAM5u": "x1kqwip6",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "x4j61rs",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "padding-kmVPX3": "x1987f1p",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1294"
    },
    folioConversation: {
      "recipes__styles.folioConversation": "recipes__styles.folioConversation",
      "backgroundColor-kWkggS": "xbfg7vj",
      "display-k1xSpc": "x78zum5",
      "flex-kUk6DE": "x98rzlu",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "xaobbuh",
      "height-kZKoxP": "x5yr21d",
      "minHeight-kAzted": "x2lwn1j",
      "overflowY-kORKVm": "x1odjw0f",
      "overscrollBehavior-kZeWKH": "xish69e",
      "padding-kmVPX3": "xipw60m",
      "scrollbarGutter-kZ7BSC": "x185mbhu",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1305"
    },
    folioEmpty: {
      "recipes__styles.folioEmpty": "recipes__styles.folioEmpty",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "xosj86m",
      "margin-kogj98": "x1bpp3o7",
      "padding-kmVPX3": "x1ukjkzj",
      "textAlign-k9WMMc": "x2b8uid",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1318"
    },
    folioConversationLoading: {
      "recipes__styles.folioConversationLoading": "recipes__styles.folioConversationLoading",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "x1v2ro7d",
      "margin-kogj98": "x1bpp3o7",
      "maxWidth-ks0D6T": "x1lwm3bp",
      "padding-kmVPX3": "x1m8ls7q",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1326"
    },
    folioConversationLoadingMark: {
      "recipes__styles.folioConversationLoadingMark": "recipes__styles.folioConversationLoadingMark",
      "animationName-kKVMdj": "x1ka1v4i",
      "animationDuration-k44tkh": "xemfg65",
      "animationIterationCount-ko0y90": "xa4qsjk",
      "animationTimingFunction-kyAemX": "x1esw782",
      "borderBottomColor-kL6WhQ": "x117hk62",
      "borderLeftColor-kaZRDh": "x10yqhqv",
      "borderRadius-kaIpWk": "x16rqkct",
      "borderRightColor-k26BEO": "x1sft1f",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderTopColor-kLZC3w": "xxxrwdy",
      "borderWidth-kMzoRj": "xdh2fpr",
      "height-kZKoxP": "x17rw0jw",
      "width-kzqmXN": "x17z2i9w",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1336"
    },
    folioConversationLoadingCopy: {
      "recipes__styles.folioConversationLoadingCopy": "recipes__styles.folioConversationLoadingCopy",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "xz46xeh",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1354"
    },
    folioConversationLoadingSkeleton: {
      "recipes__styles.folioConversationLoadingSkeleton": "recipes__styles.folioConversationLoadingSkeleton",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "xmmi0ta",
      "marginTop-keoZOQ": "x1ok221b",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1359"
    },
    folioConversationLoadingLine: {
      "recipes__styles.folioConversationLoadingLine": "recipes__styles.folioConversationLoadingLine",
      "backgroundColor-kWkggS": "x2g18bg",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "height-kZKoxP": "xegnrdp",
      "opacity-kSiTet": "x1ks1olk",
      "width-kzqmXN": "xh8yej3 x1dy25vx x1e1mmkr xl9wob8",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1366"
    },
    folioConversationError: {
      "recipes__styles.folioConversationError": "recipes__styles.folioConversationError",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "xdknhm1",
      "borderColor-kVAM5u": "x3unyxx",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xhlxirx",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "x167g77z",
      "margin-kogj98": "x1bpp3o7",
      "maxWidth-ks0D6T": "xq2pcee",
      "padding-kmVPX3": "xmbxx08",
      "textAlign-k9WMMc": "x2b8uid",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1378"
    },
    folioConversationErrorRetry: {
      "recipes__styles.folioConversationErrorRetry": "recipes__styles.folioConversationErrorRetry",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x3unyxx",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xhlxirx",
      "cursor-kkrTdU": "x1ypdohk",
      "fontFamily-kMv6JI": "xmsun05",
      "marginTop-keoZOQ": "x1gslohp",
      "padding-kmVPX3": "xhrpmxf",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1394"
    },
    folioUserMessage: {
      "recipes__styles.folioUserMessage": "recipes__styles.folioUserMessage",
      "--user-actions-opacity": "xf2rqc0 x1kuaay6 x1judctb",
      "--user-actions-pointer-events": "x6p5803 x16vuwb5 x12yxbid",
      "backgroundColor-kWkggS": "x1ahhr0g",
      "borderColor-kVAM5u": "xvn16rh",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "marginLeft-koQZXg": "x8x9d4c",
      "maxWidth-ks0D6T": "x119zljq",
      "outline-kI3sdo": "x3kuvkz",
      "outlineOffset-kInvED": "x1cm8ssg",
      "padding-kmVPX3": "x1gqud3g",
      "position-kVAEAm": "x1n2onr6",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1406"
    },
    folioUserMessageActions: {
      "recipes__styles.folioUserMessageActions": "recipes__styles.folioUserMessageActions",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "marginTop-keoZOQ": "xdj266r",
      "opacity-kSiTet": "xyjje10",
      "pointerEvents-kfzvcC": "x1q1dr86",
      "position-kVAEAm": "x10l6tqk",
      "right-kCIrl2": "x1qb1y8o",
      "top-k87sOh": "x1lg0oad",
      "transitionDuration-kIyJzY": "xcfkz4t",
      "transitionProperty-k1ekBW": "x19991ni",
      "transitionTimingFunction-kAMwcw": "x9lcvmn",
      "zIndex-kY2c9j": "xzkaem6",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1429"
    },
    mobileFolioUserMessageActions: {
      "recipes__styles.mobileFolioUserMessageActions": "recipes__styles.mobileFolioUserMessageActions",
      "opacity-kSiTet": "x1hc1fzr",
      "pointerEvents-kfzvcC": "x67bb7w",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1443"
    },
    folioUserActionMenu: {
      "recipes__styles.folioUserActionMenu": "recipes__styles.folioUserActionMenu",
      "position-kVAEAm": "x1n2onr6",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1447"
    },
    folioUserActionTrigger: {
      "recipes__styles.folioUserActionTrigger": "recipes__styles.folioUserActionTrigger",
      "alignItems-kGNEyG": "x6s0dn4",
      "appearance-kysU6D": "xjyslct",
      "backgroundColor-kWkggS": "xbfg7vj xfyv0b1",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderRadius-kaIpWk": "x16rqkct",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xo854b3",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x3nfvp2",
      "height-kZKoxP": "xd7y6wv",
      "justifyContent-kjj79g": "xl56j7k",
      "listStyle-kB88ic": "xe8uvvx",
      "outline-kI3sdo": "xtyp3i9",
      "outlineOffset-kInvED": "x13iak60",
      "padding-kmVPX3": "x1717udv",
      "width-kzqmXN": "x23j0i4",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1450"
    },
    folioUserActionPanel: {
      "recipes__styles.folioUserActionPanel": "recipes__styles.folioUserActionPanel",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x1yi43by",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "boxShadow-kGVxlE": "xjdkkca",
      "minWidth-k7Eaqz": "xoifl8l",
      "padding-kmVPX3": "xfawy5m",
      "position-kVAEAm": "x10l6tqk",
      "right-kCIrl2": "x3m8u43",
      "top-k87sOh": "x6eb32v",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1469"
    },
    folioUserActionItem: {
      "recipes__styles.folioUserActionItem": "recipes__styles.folioUserActionItem",
      "backgroundColor-kWkggS": "xjbqb8w xfyv0b1",
      "borderWidth-kMzoRj": "xc342km",
      "color-kMwMTN": "xzam3hi",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x1lliihq",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "outline-kI3sdo": "xtyp3i9",
      "padding-kmVPX3": "xup17s2",
      "textAlign-k9WMMc": "xdpxx8g",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1482"
    },
    folioTruncateOverlay: {
      "recipes__styles.folioTruncateOverlay": "recipes__styles.folioTruncateOverlay",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "x1ixf6sa",
      "display-k1xSpc": "x78zum5",
      "inset-kpwlN0": "x10a8y8t",
      "justifyContent-kjj79g": "xl56j7k",
      "padding-kmVPX3": "x1qhigcl",
      "position-kVAEAm": "xixxii4",
      "zIndex-kY2c9j": "x13tdkmf",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1495"
    },
    folioTruncatePanel: {
      "recipes__styles.folioTruncatePanel": "recipes__styles.folioTruncatePanel",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x1yi43by",
      "borderRadius-kaIpWk": "x1a8t66s",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "boxShadow-kGVxlE": "x1op9wgr",
      "maxWidth-ks0D6T": "xq2pcee",
      "padding-kmVPX3": "xp9y95v",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1505"
    },
    folioTruncateTitle: {
      "recipes__styles.folioTruncateTitle": "recipes__styles.folioTruncateTitle",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "x1g2vprg",
      "margin-kogj98": "x1ghz6dp",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1516"
    },
    folioTruncateMessage: {
      "recipes__styles.folioTruncateMessage": "recipes__styles.folioTruncateMessage",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "x1cup61c",
      "lineHeight-kLWn49": "x1dbl2gt",
      "marginBottom-k1K539": "xieb3on",
      "marginTop-keoZOQ": "x1anpbxc",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1522"
    },
    folioTruncateActions: {
      "recipes__styles.folioTruncateActions": "recipes__styles.folioTruncateActions",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "xmmi0ta",
      "justifyContent-kjj79g": "x13a6bvl",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1529"
    },
    folioTruncateCancel: {
      "recipes__styles.folioTruncateCancel": "recipes__styles.folioTruncateCancel",
      "backgroundColor-kWkggS": "xbfg7vj xfyv0b1",
      "borderColor-kVAM5u": "x1yi43by",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xzam3hi",
      "cursor-kkrTdU": "x1ypdohk",
      "fontSize-kGuDYH": "x1cup61c",
      "padding-kmVPX3": "x1hq6iwc",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1534"
    },
    folioTruncateSubmit: {
      "recipes__styles.folioTruncateSubmit": "recipes__styles.folioTruncateSubmit",
      "backgroundColor-kWkggS": "xp2euoe x1bypwgs",
      "borderColor-kVAM5u": "x3unyxx",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xzn77dy",
      "cursor-kkrTdU": "x1ypdohk",
      "fontSize-kGuDYH": "x1cup61c",
      "fontWeight-k63SB2": "x1xlr1w8",
      "padding-kmVPX3": "x1hq6iwc",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1545"
    },
    folioUserImages: {
      "recipes__styles.folioUserImages": "recipes__styles.folioUserImages",
      "display-k1xSpc": "x78zum5",
      "flexWrap-kwnvtZ": "x1a02dak",
      "gap-kOIVth": "xmmi0ta",
      "marginBottom-k1K539": "xyorhqc",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1557"
    },
    folioUserImageThumb: {
      "recipes__styles.folioUserImageThumb": "recipes__styles.folioUserImageThumb",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "x1jnr06f",
      "maxWidth-ks0D6T": "x15gq3tw",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1563"
    },
    folioUserImage: {
      "recipes__styles.folioUserImage": "recipes__styles.folioUserImage",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "height-kZKoxP": "x14nwjz3",
      "objectFit-kVIFPx": "xl1xv1r",
      "width-kzqmXN": "x29ncy0",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1570"
    },
    folioUserImageFallback: {
      "recipes__styles.folioUserImageFallback": "recipes__styles.folioUserImageFallback",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xo854b3",
      "display-k1xSpc": "x78zum5",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "height-kZKoxP": "x14nwjz3",
      "justifyContent-kjj79g": "xl56j7k",
      "objectFit-kVIFPx": "xl1xv1r",
      "width-kzqmXN": "x29ncy0",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1580"
    },
    folioUserImageName: {
      "recipes__styles.folioUserImageName": "recipes__styles.folioUserImageName",
      "color-kMwMTN": "xo854b3",
      "display-k1xSpc": "x1lliihq",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "maxWidth-ks0D6T": "x15gq3tw",
      "overflow-kVQacm": "xb3r6kr",
      "textOverflow-kg5iWk": "xlyipyv",
      "whiteSpace-khDVqt": "xuxw1ft",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1596"
    },
    folioAssistantMessage: {
      "recipes__styles.folioAssistantMessage": "recipes__styles.folioAssistantMessage",
      "--message-actions-opacity": "xrfdtdt xk2ldo8 x1d8aefq",
      "--message-actions-pointer-events": "x11u0mlr xzrahgy x1yi7qqf",
      "backgroundColor-kWkggS": "xjbqb8w",
      "borderBottomColor-kL6WhQ": "x1ws6nkb",
      "borderBottomStyle-kfdmCh": "x1q0q8m5",
      "borderBottomWidth-kt9PQ7": "xso031l",
      "borderLeftStyle-k4WBpm": "x1b16gh4",
      "borderRadius-kaIpWk": "x2u8bby",
      "outline-kI3sdo": "xgqna3q",
      "outlineOffset-kInvED": "x1cm8ssg",
      "padding-kmVPX3": "x1daosiw",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1606"
    },
    folioMessageContent: {
      "recipes__styles.folioMessageContent": "recipes__styles.folioMessageContent",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "x1jvydc1",
      "lineHeight-kLWn49": "xv9g4s7",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1631"
    },
    folioMessageStatus: {
      "recipes__styles.folioMessageStatus": "recipes__styles.folioMessageStatus",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "letterSpacing-kb6lSQ": "x1dgsrnt",
      "marginTop-keoZOQ": "x1xmf6yo",
      "textTransform-kP9fke": "xtvhhri",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1638"
    },
    folioInlineError: {
      "recipes__styles.folioInlineError": "recipes__styles.folioInlineError",
      "color-kMwMTN": "xhlxirx",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "xz46xeh",
      "lineHeight-kLWn49": "x1evy7pa",
      "marginTop-keoZOQ": "x1xmf6yo",
      "whiteSpace-khDVqt": "x126k92a",
      "wordBreak-kTgw9": "x13faqbe",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1646"
    },
    folioInlineErrorDetail: {
      "recipes__styles.folioInlineErrorDetail": "recipes__styles.folioInlineErrorDetail",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "lineHeight-kLWn49": "x1evy7pa",
      "marginTop-keoZOQ": "x1gslohp",
      "whiteSpace-khDVqt": "x126k92a",
      "wordBreak-kTgw9": "x13faqbe",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1655"
    },
    folioMarkdownContent: {
      "recipes__styles.folioMarkdownContent": "recipes__styles.folioMarkdownContent",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "x1jvydc1",
      "lineHeight-kLWn49": "xv9g4s7",
      "whiteSpace-khDVqt": "xeaf4i8",
      "wordBreak-kTgw9": "x13faqbe",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1664"
    },
    folioMarkdownParagraph: {
      "recipes__styles.folioMarkdownParagraph": "recipes__styles.folioMarkdownParagraph",
      "margin-kogj98": "x8o5f6s",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1673"
    },
    folioMarkdownHeading1: {
      "recipes__styles.folioMarkdownHeading1": "recipes__styles.folioMarkdownHeading1",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "x1pvqxga",
      "fontWeight-k63SB2": "x1s688f",
      "lineHeight-kLWn49": "x1u7k74",
      "margin-kogj98": "xaumwlq",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1676"
    },
    folioMarkdownHeading2: {
      "recipes__styles.folioMarkdownHeading2": "recipes__styles.folioMarkdownHeading2",
      "borderBottomColor-kL6WhQ": "x1ws6nkb",
      "borderBottomStyle-kfdmCh": "x1q0q8m5",
      "borderBottomWidth-kt9PQ7": "xso031l",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "xypbdpq",
      "fontWeight-k63SB2": "x1s688f",
      "lineHeight-kLWn49": "x132q4wb",
      "margin-kogj98": "xhn726v",
      "paddingBottom-kGO01o": "xjkvuk6",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1684"
    },
    folioMarkdownHeading3: {
      "recipes__styles.folioMarkdownHeading3": "recipes__styles.folioMarkdownHeading3",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "x19d36u7",
      "fontWeight-k63SB2": "x1xlr1w8",
      "lineHeight-kLWn49": "xwn7fz2",
      "margin-kogj98": "xd79spw",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1696"
    },
    folioMarkdownHeading4: {
      "recipes__styles.folioMarkdownHeading4": "recipes__styles.folioMarkdownHeading4",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "xyeytgb",
      "fontWeight-k63SB2": "xuv8nkb",
      "letterSpacing-kb6lSQ": "x9pfba7",
      "lineHeight-kLWn49": "x37zpob",
      "margin-kogj98": "x1a5p0yu",
      "textTransform-kP9fke": "xtvhhri",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1704"
    },
    folioMarkdownUnorderedList: {
      "recipes__styles.folioMarkdownUnorderedList": "recipes__styles.folioMarkdownUnorderedList",
      "listStyleType-kH6xsr": "xtaz4m5",
      "margin-kogj98": "xb0mln7",
      "paddingLeft-kE3dHu": "xd3ty66",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1714"
    },
    folioMarkdownOrderedList: {
      "recipes__styles.folioMarkdownOrderedList": "recipes__styles.folioMarkdownOrderedList",
      "listStyleType-kH6xsr": "x3yw8vx",
      "margin-kogj98": "xb0mln7",
      "paddingLeft-kE3dHu": "xd3ty66",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1719"
    },
    folioMarkdownListItem: {
      "recipes__styles.folioMarkdownListItem": "recipes__styles.folioMarkdownListItem",
      "marginBottom-k1K539": "xu06os2",
      "paddingLeft-kE3dHu": "xj9uezu",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1724"
    },
    folioMarkdownQuote: {
      "recipes__styles.folioMarkdownQuote": "recipes__styles.folioMarkdownQuote",
      "backgroundColor-kWkggS": "x1u2x198",
      "borderLeftColor-kaZRDh": "x1hc7a2l",
      "borderLeftStyle-k4WBpm": "x19ypqd9",
      "borderLeftWidth-kZ1KPB": "xe0pwq",
      "color-kMwMTN": "xo854b3",
      "fontStyle-kKX8nH": "x1k4tb9n",
      "margin-kogj98": "x1gz1zie",
      "padding-kmVPX3": "xzlze7p",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1728"
    },
    folioMarkdownLink: {
      "recipes__styles.folioMarkdownLink": "recipes__styles.folioMarkdownLink",
      "color-kMwMTN": "x4j61rs",
      "textDecorationLine-kMnn75": "xujl8zx",
      "textDecorationThickness-kNySMw": "xyi4chj",
      "textUnderlineOffset-kcSHmL": "xrys4gj",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1738"
    },
    folioMarkdownPre: {
      "recipes__styles.folioMarkdownPre": "recipes__styles.folioMarkdownPre",
      "backgroundColor-kWkggS": "xtul5aa",
      "borderColor-kVAM5u": "x1yi43by",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "margin-kogj98": "x2jticl",
      "maxWidth-ks0D6T": "x193iq5w",
      "overflowX-kXHlph": "xw2csxc",
      "padding-kmVPX3": "x1u325tb",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1744"
    },
    folioMarkdownCode: {
      "recipes__styles.folioMarkdownCode": "recipes__styles.folioMarkdownCode",
      "backgroundColor-kWkggS": "x1ahhr0g",
      "borderColor-kVAM5u": "xvn16rh",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "x4j61rs",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x1dc4exh",
      "padding-kmVPX3": "x1nyoefi",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1755"
    },
    folioMarkdownCodeBlock: {
      "recipes__styles.folioMarkdownCodeBlock": "recipes__styles.folioMarkdownCodeBlock",
      "backgroundColor-kWkggS": "xjbqb8w",
      "borderStyle-ksu8eU": "xng3xce",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "xew6w6r",
      "lineHeight-kLWn49": "xqbw90o",
      "padding-kmVPX3": "x1717udv",
      "whiteSpace-khDVqt": "x1sdyfia",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1766"
    },
    folioMarkdownTable: {
      "recipes__styles.folioMarkdownTable": "recipes__styles.folioMarkdownTable",
      "borderCollapse-kLvRdT": "x1mwwwfo",
      "display-k1xSpc": "x1lliihq",
      "margin-kogj98": "xlc38mo",
      "maxWidth-ks0D6T": "x193iq5w",
      "overflowX-kXHlph": "xw2csxc",
      "width-kzqmXN": "xezivpi",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1776"
    },
    folioMarkdownTableHead: {
      "recipes__styles.folioMarkdownTableHead": "recipes__styles.folioMarkdownTableHead",
      "backgroundColor-kWkggS": "x1ttc42c",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1784"
    },
    folioMarkdownTableHeader: {
      "recipes__styles.folioMarkdownTableHeader": "recipes__styles.folioMarkdownTableHeader",
      "borderColor-kVAM5u": "x1yi43by",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "fontWeight-k63SB2": "xuv8nkb",
      "padding-kmVPX3": "x1qmqqgu",
      "textAlign-k9WMMc": "xdpxx8g",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1787"
    },
    folioMarkdownTableCell: {
      "recipes__styles.folioMarkdownTableCell": "recipes__styles.folioMarkdownTableCell",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "minWidth-k7Eaqz": "x1i9suas",
      "padding-kmVPX3": "x1qmqqgu",
      "textAlign-k9WMMc": "xdpxx8g",
      "verticalAlign-kXLuUW": "x16dsc37",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1798"
    },
    folioMarkdownRule: {
      "recipes__styles.folioMarkdownRule": "recipes__styles.folioMarkdownRule",
      "borderBottomStyle-kfdmCh": "x1sy0etr",
      "borderLeftStyle-k4WBpm": "x1b16gh4",
      "borderRightStyle-kSWEuD": "x11pwa6s",
      "borderTopColor-kLZC3w": "xi060kq",
      "borderTopStyle-kPef9Z": "x13fuv20",
      "borderTopWidth-kEafiO": "x178xt8z",
      "margin-kogj98": "x18bl9w9",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1807"
    },
    folioMarkdownStrong: {
      "recipes__styles.folioMarkdownStrong": "recipes__styles.folioMarkdownStrong",
      "color-kMwMTN": "xzam3hi",
      "fontWeight-k63SB2": "x1xlr1w8",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1816"
    },
    folioMarkdownEmphasis: {
      "recipes__styles.folioMarkdownEmphasis": "recipes__styles.folioMarkdownEmphasis",
      "color-kMwMTN": "xo854b3",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1820"
    },
    folioAuxRecord: {
      "recipes__styles.folioAuxRecord": "recipes__styles.folioAuxRecord",
      "backgroundColor-kWkggS": "x1u2x198",
      "borderBottomColor-kL6WhQ": "x1ws6nkb",
      "borderBottomStyle-kfdmCh": "x1q0q8m5",
      "borderBottomWidth-kt9PQ7": "xso031l",
      "borderRadius-kaIpWk": "x2u8bby",
      "borderTopColor-kLZC3w": "xxxrwdy",
      "borderTopStyle-kPef9Z": "x13fuv20",
      "borderTopWidth-kEafiO": "x178xt8z",
      "margin-kogj98": "xuam002",
      "outline-kI3sdo": "xt0gb3i",
      "outlineOffset-kInvED": "x1cm8ssg",
      "padding-kmVPX3": "x12s40zk",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1823"
    },
    folioAuxLabel: {
      "recipes__styles.folioAuxLabel": "recipes__styles.folioAuxLabel",
      "color-kMwMTN": "x4j61rs",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "fontWeight-k63SB2": "xuv8nkb",
      "letterSpacing-kb6lSQ": "x1g5djsm",
      "marginBottom-k1K539": "xu06os2",
      "textTransform-kP9fke": "xtvhhri",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1837"
    },
    folioAuxBody: {
      "recipes__styles.folioAuxBody": "recipes__styles.folioAuxBody",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "xz46xeh",
      "lineHeight-kLWn49": "x1evy7pa",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1846"
    },
    folioAuxText: {
      "recipes__styles.folioAuxText": "recipes__styles.folioAuxText",
      "whiteSpace-khDVqt": "x126k92a",
      "wordBreak-kTgw9": "x13faqbe",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1852"
    },
    folioAuxMeta: {
      "recipes__styles.folioAuxMeta": "recipes__styles.folioAuxMeta",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "marginTop-keoZOQ": "x1ok221b",
      "wordBreak-kTgw9": "x13faqbe",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1856"
    },
    folioErrorRecord: {
      "recipes__styles.folioErrorRecord": "recipes__styles.folioErrorRecord",
      "backgroundColor-kWkggS": "xdknhm1",
      "borderColor-kVAM5u": "x3unyxx",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xhlxirx",
      "outline-kI3sdo": "x679aen",
      "outlineOffset-kInvED": "x1cm8ssg",
      "padding-kmVPX3": "x6yrr3s",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1863"
    },
    folioErrorLabel: {
      "recipes__styles.folioErrorLabel": "recipes__styles.folioErrorLabel",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "fontWeight-k63SB2": "xuv8nkb",
      "letterSpacing-kb6lSQ": "x1g5djsm",
      "marginBottom-k1K539": "xzueoph",
      "textTransform-kP9fke": "xtvhhri",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1874"
    },
    folioErrorText: {
      "recipes__styles.folioErrorText": "recipes__styles.folioErrorText",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "xz46xeh",
      "lineHeight-kLWn49": "x1evy7pa",
      "whiteSpace-khDVqt": "x126k92a",
      "wordBreak-kTgw9": "x13faqbe",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1882"
    },
    folioErrorSuggestion: {
      "recipes__styles.folioErrorSuggestion": "recipes__styles.folioErrorSuggestion",
      "borderTopColor-kLZC3w": "xel8dsn",
      "borderTopStyle-kPef9Z": "x13fuv20",
      "borderTopWidth-kEafiO": "x178xt8z",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "x1cup61c",
      "lineHeight-kLWn49": "x1evy7pa",
      "marginTop-keoZOQ": "x1xmf6yo",
      "paddingTop-kLKAdn": "xm7lytj",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1889"
    },
    folioCatalogRecord: {
      "recipes__styles.folioCatalogRecord": "recipes__styles.folioCatalogRecord",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x1yi43by",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "outline-kI3sdo": "xt0gb3i",
      "outlineOffset-kInvED": "x1cm8ssg",
      "padding-kmVPX3": "x1u325tb",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1899"
    },
    folioCatalogHeader: {
      "recipes__styles.folioCatalogHeader": "recipes__styles.folioCatalogHeader",
      "alignItems-kGNEyG": "x1pha0wt",
      "borderBottomColor-kL6WhQ": "x1ws6nkb",
      "borderBottomStyle-kfdmCh": "x1q0q8m5",
      "borderBottomWidth-kt9PQ7": "xso031l",
      "display-k1xSpc": "x78zum5",
      "flexWrap-kwnvtZ": "x1a02dak",
      "gap-kOIVth": "xbc5af1",
      "marginBottom-k1K539": "x1e56ztr",
      "paddingBottom-kGO01o": "x1ykpatu",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1909"
    },
    folioCatalogTitle: {
      "recipes__styles.folioCatalogTitle": "recipes__styles.folioCatalogTitle",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "x1jvydc1",
      "fontWeight-k63SB2": "x1xlr1w8",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1920"
    },
    folioCatalogQuery: {
      "recipes__styles.folioCatalogQuery": "recipes__styles.folioCatalogQuery",
      "color-kMwMTN": "x4j61rs",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1926"
    },
    folioCatalogList: {
      "recipes__styles.folioCatalogList": "recipes__styles.folioCatalogList",
      "display-k1xSpc": "xrvj5dj",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1931"
    },
    folioCatalogItem: {
      "recipes__styles.folioCatalogItem": "recipes__styles.folioCatalogItem",
      "borderBottomColor-kL6WhQ": "x1ws6nkb",
      "borderBottomStyle-kfdmCh": "x1q0q8m5",
      "borderBottomWidth-kt9PQ7": "xso031l",
      "padding-kmVPX3": "x1gwsi4x",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1934"
    },
    folioCatalogItemId: {
      "recipes__styles.folioCatalogItemId": "recipes__styles.folioCatalogItemId",
      "color-kMwMTN": "x4j61rs",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "fontWeight-k63SB2": "xuv8nkb",
      "wordBreak-kTgw9": "x13faqbe",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1940"
    },
    folioCatalogItemMeta: {
      "recipes__styles.folioCatalogItemMeta": "recipes__styles.folioCatalogItemMeta",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "marginTop-keoZOQ": "x7r5mf7",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1947"
    },
    folioCatalogReason: {
      "recipes__styles.folioCatalogReason": "recipes__styles.folioCatalogReason",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "x1cup61c",
      "lineHeight-kLWn49": "x1evy7pa",
      "marginTop-keoZOQ": "x1ok221b",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1953"
    },
    folioCatalogEmpty: {
      "recipes__styles.folioCatalogEmpty": "recipes__styles.folioCatalogEmpty",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "x1cup61c",
      "padding-kmVPX3": "x1gwsi4x",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1960"
    },
    folioCatalogFooter: {
      "recipes__styles.folioCatalogFooter": "recipes__styles.folioCatalogFooter",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "marginTop-keoZOQ": "x1xmf6yo",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1966"
    },
    folioThinking: {
      "recipes__styles.folioThinking": "recipes__styles.folioThinking",
      "backgroundColor-kWkggS": "x1u2x198",
      "borderBottomColor-kL6WhQ": "x1ws6nkb",
      "borderBottomStyle-kfdmCh": "x1q0q8m5",
      "borderBottomWidth-kt9PQ7": "xso031l",
      "borderRadius-kaIpWk": "x2u8bby",
      "borderTopColor-kLZC3w": "xxxrwdy",
      "borderTopStyle-kPef9Z": "x13fuv20",
      "borderTopWidth-kEafiO": "x178xt8z",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "xz46xeh",
      "lineHeight-kLWn49": "x1dbl2gt",
      "marginBottom-k1K539": "x1sfzahb",
      "padding-kmVPX3": "x12s40zk",
      "whiteSpace-khDVqt": "x126k92a",
      "wordBreak-kTgw9": "x13faqbe",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1972"
    },
    folioTokenInfo: {
      "recipes__styles.folioTokenInfo": "recipes__styles.folioTokenInfo",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "letterSpacing-kb6lSQ": "x1yf5rgg",
      "marginTop-keoZOQ": "xzbgwbi",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1990"
    },
    folioMessageActions: {
      "recipes__styles.folioMessageActions": "recipes__styles.folioMessageActions",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x17d4w8g",
      "justifyContent-kjj79g": "x13a6bvl",
      "marginTop-keoZOQ": "x1xmf6yo",
      "opacity-kSiTet": "x1i6iqpf",
      "pointerEvents-kfzvcC": "x13o6vyb",
      "position-kVAEAm": "x1uhb9sk",
      "transitionDuration-kIyJzY": "xcfkz4t",
      "transitionProperty-k1ekBW": "x19991ni",
      "transitionTimingFunction-kAMwcw": "x9lcvmn",
      "zIndex-kY2c9j": "xhtitgo",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:1997"
    },
    mobileFolioMessageActions: {
      "recipes__styles.mobileFolioMessageActions": "recipes__styles.mobileFolioMessageActions",
      "opacity-kSiTet": "x1hc1fzr",
      "pointerEvents-kfzvcC": "x67bb7w",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:2011"
    },
    folioCopyIcon: {
      "recipes__styles.folioCopyIcon": "recipes__styles.folioCopyIcon",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x3nfvp2",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:2015"
    },
    folioCopyConfirmationIcon: {
      "recipes__styles.folioCopyConfirmationIcon": "recipes__styles.folioCopyConfirmationIcon",
      "alignItems-kGNEyG": "x6s0dn4",
      "color-kMwMTN": "x4j61rs",
      "display-k1xSpc": "x3nfvp2",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:2019"
    },
    folioPhaseBadge: {
      "recipes__styles.folioPhaseBadge": "recipes__styles.folioPhaseBadge",
      "backgroundColor-kWkggS": "x1ttc42c",
      "borderColor-kVAM5u": "x1yi43by",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "fontWeight-k63SB2": "x1xlr1w8",
      "letterSpacing-kb6lSQ": "x9pfba7",
      "marginBottom-k1K539": "xfitlp5",
      "padding-kmVPX3": "x1987f1p",
      "textTransform-kP9fke": "xtvhhri",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:2024"
    },
    folioActionButton: {
      "recipes__styles.folioActionButton": "recipes__styles.folioActionButton",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "xfyv0b1",
      "borderColor-kVAM5u": "x16znfdb",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xo854b3",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x3nfvp2",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "justifyContent-kjj79g": "xl56j7k",
      "minHeight-kAzted": "xe0p6wg",
      "minWidth-k7Eaqz": "x1264ykn",
      "opacity-kSiTet": "xwq05k6",
      "padding-kmVPX3": "x1whlmpv",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:2039"
    },
    folioRetryButton: {
      "recipes__styles.folioRetryButton": "recipes__styles.folioRetryButton",
      "backgroundColor-kWkggS": "xisamgg",
      "borderColor-kVAM5u": "x1kqwip6",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "x8qahuj",
      "cursor-kkrTdU": "x1ypdohk",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "marginTop-keoZOQ": "xzbgwbi",
      "padding-kmVPX3": "x1jmcyos",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:2057"
    },
    folioTool: {
      "recipes__styles.folioTool": "recipes__styles.folioTool",
      "backgroundColor-kWkggS": "x1ttc42c",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "outline-kI3sdo": "x1vgedyu",
      "outlineOffset-kInvED": "x1cm8ssg",
      "padding-kmVPX3": "x6yrr3s",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:2070"
    },
    folioToolHeader: {
      "recipes__styles.folioToolHeader": "recipes__styles.folioToolHeader",
      "alignItems-kGNEyG": "x1pha0wt",
      "borderBottomColor-kL6WhQ": "x1ws6nkb",
      "borderBottomStyle-kfdmCh": "x1q0q8m5",
      "borderBottomWidth-kt9PQ7": "xso031l",
      "display-k1xSpc": "x78zum5",
      "marginBottom-k1K539": "x1e56ztr",
      "minWidth-k7Eaqz": "xeuugli",
      "paddingBottom-kGO01o": "x1ykpatu",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:2080"
    },
    folioToolHeaderMain: {
      "recipes__styles.folioToolHeaderMain": "recipes__styles.folioToolHeaderMain",
      "alignItems-kGNEyG": "x1pha0wt",
      "display-k1xSpc": "x78zum5",
      "flexWrap-kwnvtZ": "x1a02dak",
      "gap-kOIVth": "x1j9xkj6",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:2090"
    },
    folioToolTitle: {
      "recipes__styles.folioToolTitle": "recipes__styles.folioToolTitle",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "xyeytgb",
      "fontWeight-k63SB2": "xuv8nkb",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:2097"
    },
    folioToolDuration: {
      "recipes__styles.folioToolDuration": "recipes__styles.folioToolDuration",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "fontWeight-k63SB2": "x1xlr1w8",
      "padding-kmVPX3": "x1987f1p",
      "whiteSpace-khDVqt": "xuxw1ft",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:2103"
    },
    folioToolSection: {
      "recipes__styles.folioToolSection": "recipes__styles.folioToolSection",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "marginTop-keoZOQ": "x1rhet7l",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:2116"
    },
    folioToolSectionToggle: {
      "recipes__styles.folioToolSectionToggle": "recipes__styles.folioToolSectionToggle",
      "backgroundColor-kWkggS": "xfyv0b1",
      "borderStyle-ksu8eU": "xng3xce",
      "color-kMwMTN": "x4j61rs",
      "cursor-kkrTdU": "x1ypdohk",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "fontWeight-k63SB2": "xuv8nkb",
      "letterSpacing-kb6lSQ": "x9pfba7",
      "padding-kmVPX3": "x1qmqqgu",
      "textAlign-k9WMMc": "xdpxx8g",
      "textTransform-kP9fke": "xtvhhri",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:2124"
    },
    folioToolSectionContent: {
      "recipes__styles.folioToolSectionContent": "recipes__styles.folioToolSectionContent",
      "borderTopColor-kLZC3w": "xxxrwdy",
      "borderTopStyle-kPef9Z": "x13fuv20",
      "borderTopWidth-kEafiO": "x178xt8z",
      "padding-kmVPX3": "xe8ttls",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:2138"
    },
    folioToolData: {
      "recipes__styles.folioToolData": "recipes__styles.folioToolData",
      "backgroundColor-kWkggS": "xm5wyw8",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "overflow-kVQacm": "xysyzu8",
      "padding-kmVPX3": "xw7j2vy",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:2144"
    },
    folioToolDataLabel: {
      "recipes__styles.folioToolDataLabel": "recipes__styles.folioToolDataLabel",
      "color-kMwMTN": "x4j61rs",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "fontWeight-k63SB2": "xuv8nkb",
      "letterSpacing-kb6lSQ": "x9pfba7",
      "marginBottom-k1K539": "xzueoph",
      "textTransform-kP9fke": "xtvhhri",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:2153"
    },
    folioToolCode: {
      "recipes__styles.folioToolCode": "recipes__styles.folioToolCode",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "xew6w6r",
      "lineHeight-kLWn49": "xqbw90o",
      "margin-kogj98": "x1ghz6dp",
      "whiteSpace-khDVqt": "x126k92a",
      "wordBreak-kTgw9": "x13faqbe",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:2162"
    },
    folioToolDiff: {
      "recipes__styles.folioToolDiff": "recipes__styles.folioToolDiff",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "x167g77z",
      "gridTemplateColumns-kumcoG": "xcrp9iq",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:2171"
    },
    folioDiffEnhancementStatus: {
      "recipes__styles.folioDiffEnhancementStatus": "recipes__styles.folioDiffEnhancementStatus",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "letterSpacing-kb6lSQ": "x1vyo3qp",
      "marginBottom-k1K539": "xzueoph",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:2176"
    },
    folioSyntaxDiff: {
      "recipes__styles.folioSyntaxDiff": "recipes__styles.folioSyntaxDiff",
      "backgroundColor-kWkggS": "xm5wyw8",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "xng3xce",
      "borderWidth-kMzoRj": "xmkeg23",
      "overflowX-kXHlph": "xw2csxc",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:2183"
    },
    folioSyntaxDiffHead: {
      "recipes__styles.folioSyntaxDiffHead": "recipes__styles.folioSyntaxDiffHead",
      "backgroundColor-kWkggS": "x1ttc42c",
      "color-kMwMTN": "xo854b3",
      "display-k1xSpc": "xrvj5dj",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "fontWeight-k63SB2": "xuv8nkb",
      "gridTemplateColumns-kumcoG": "xnby9oq",
      "letterSpacing-kb6lSQ": "x9pfba7",
      "padding-kmVPX3": "x1jmcyos",
      "textTransform-kP9fke": "xtvhhri",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:2191"
    },
    folioSyntaxDiffRow: {
      "recipes__styles.folioSyntaxDiffRow": "recipes__styles.folioSyntaxDiffRow",
      "borderTopColor-kLZC3w": "xxxrwdy",
      "borderTopStyle-kPef9Z": "x1ejq31n",
      "borderTopWidth-kEafiO": "x178xt8z",
      "display-k1xSpc": "xrvj5dj",
      "gridTemplateColumns-kumcoG": "xnby9oq",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:2203"
    },
    folioSyntaxDiffCell: {
      "recipes__styles.folioSyntaxDiffCell": "recipes__styles.folioSyntaxDiffCell",
      "borderRightColor-k26BEO": "x1sft1f",
      "borderRightStyle-kSWEuD": "x11pwa6s",
      "borderRightWidth-kWqL5O": "xs1s249",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "xew6w6r",
      "lineHeight-kLWn49": "xqbw90o",
      "margin-kogj98": "x1ghz6dp",
      "minWidth-k7Eaqz": "xeuugli",
      "overflowWrap-kHjlTd": "xj0a0fe",
      "padding-kmVPX3": "xbjd7y",
      "whiteSpace-khDVqt": "x126k92a",
      "wordBreak-kTgw9": "x13faqbe",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:2210"
    },
    folioSyntaxDiffHeader: {
      "recipes__styles.folioSyntaxDiffHeader": "recipes__styles.folioSyntaxDiffHeader",
      "backgroundColor-kWkggS": "x1ttc42c",
      "borderTopColor-kLZC3w": "xxxrwdy",
      "borderTopStyle-kPef9Z": "x1ejq31n",
      "borderTopWidth-kEafiO": "x178xt8z",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "fontWeight-k63SB2": "x1xlr1w8",
      "padding-kmVPX3": "x8h5oo0",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:2225"
    },
    folioSyntaxDiffEllipsis: {
      "recipes__styles.folioSyntaxDiffEllipsis": "recipes__styles.folioSyntaxDiffEllipsis",
      "borderTopColor-kLZC3w": "xxxrwdy",
      "borderTopStyle-kPef9Z": "x1ejq31n",
      "borderTopWidth-kEafiO": "x178xt8z",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "xyeytgb",
      "padding-kmVPX3": "xbjd7y",
      "textAlign-k9WMMc": "x2b8uid",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:2236"
    },
    folioSyntaxDiffAdd: {
      "recipes__styles.folioSyntaxDiffAdd": "recipes__styles.folioSyntaxDiffAdd",
      "backgroundColor-kWkggS": "x1ahhr0g",
      "color-kMwMTN": "x4j61rs",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:2246"
    },
    folioSyntaxDiffRemove: {
      "recipes__styles.folioSyntaxDiffRemove": "recipes__styles.folioSyntaxDiffRemove",
      "backgroundColor-kWkggS": "xdknhm1",
      "color-kMwMTN": "xhlxirx",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:2250"
    },
    folioSyntaxDiffChange: {
      "recipes__styles.folioSyntaxDiffChange": "recipes__styles.folioSyntaxDiffChange",
      "backgroundColor-kWkggS": "xzur3x9",
      "color-kMwMTN": "x15u823f",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:2254"
    },
    folioSyntaxDiffMeta: {
      "recipes__styles.folioSyntaxDiffMeta": "recipes__styles.folioSyntaxDiffMeta",
      "color-kMwMTN": "x7xlkyz",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:2258"
    },
    folioSyntaxDiffCyan: {
      "recipes__styles.folioSyntaxDiffCyan": "recipes__styles.folioSyntaxDiffCyan",
      "color-kMwMTN": "x7xlkyz",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:2261"
    },
    folioSyntaxDiffMuted: {
      "recipes__styles.folioSyntaxDiffMuted": "recipes__styles.folioSyntaxDiffMuted",
      "color-kMwMTN": "xo854b3",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:2264"
    },
    folioSyntaxDiffLineNumber: {
      "recipes__styles.folioSyntaxDiffLineNumber": "recipes__styles.folioSyntaxDiffLineNumber",
      "color-kMwMTN": "xo854b3",
      "userSelect-kfSwDN": "x87ps6o",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:2267"
    },
    folioReviewDiffToolbar: {
      "recipes__styles.folioReviewDiffToolbar": "recipes__styles.folioReviewDiffToolbar",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "x1ttc42c",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x883omv",
      "justifyContent-kjj79g": "x1qughib",
      "minHeight-kAzted": "xe0p6wg",
      "padding-kmVPX3": "x8h5oo0",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:2271"
    },
    folioReviewDiffFile: {
      "recipes__styles.folioReviewDiffFile": "recipes__styles.folioReviewDiffFile",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "xhv6frz",
      "fontWeight-k63SB2": "x1xlr1w8",
      "lineHeight-kLWn49": "x1ymj0o",
      "minWidth-k7Eaqz": "xeuugli",
      "overflow-kVQacm": "xb3r6kr",
      "textOverflow-kg5iWk": "xlyipyv",
      "whiteSpace-khDVqt": "xuxw1ft",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:2280"
    },
    folioReviewDiffToggleAll: {
      "recipes__styles.folioReviewDiffToggleAll": "recipes__styles.folioReviewDiffToggleAll",
      "backgroundColor-kWkggS": "xjbqb8w x6p8pi0",
      "borderRadius-kaIpWk": "x2u8bby",
      "borderStyle-ksu8eU": "xng3xce",
      "borderWidth-kMzoRj": "xc342km",
      "color-kMwMTN": "x4j61rs",
      "cursor-kkrTdU": "x1ypdohk",
      "flexShrink-kmuXW": "x2lah0s",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "fontWeight-k63SB2": "x1xlr1w8",
      "outline-kI3sdo": "xtyp3i9",
      "outlineOffset-kInvED": "x13iak60",
      "padding-kmVPX3": "x1jzfyzl",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:2291"
    },
    folioReviewDiffGap: {
      "recipes__styles.folioReviewDiffGap": "recipes__styles.folioReviewDiffGap",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "x1u2x198",
      "display-k1xSpc": "x78zum5",
      "justifyContent-kjj79g": "xl56j7k",
      "minHeight-kAzted": "xe0p6wg",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:2309"
    },
    folioReviewDiffGapButton: {
      "recipes__styles.folioReviewDiffGapButton": "recipes__styles.folioReviewDiffGapButton",
      "alignItems-kGNEyG": "x6s0dn4",
      "alignSelf-kSGwAc": "xkh2ocl",
      "backgroundColor-kWkggS": "xjbqb8w x6p8pi0",
      "borderRadius-kaIpWk": "x2u8bby",
      "borderStyle-ksu8eU": "xng3xce",
      "borderWidth-kMzoRj": "xc342km",
      "color-kMwMTN": "x4j61rs",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x78zum5",
      "justifyContent-kjj79g": "xl56j7k",
      "minWidth-k7Eaqz": "x17s4nb9",
      "outline-kI3sdo": "xtyp3i9",
      "outlineOffset-kInvED": "xhfxdjs",
      "padding-kmVPX3": "xdqdrvq",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:2316"
    },
    folioReviewDiffGapLabel: {
      "recipes__styles.folioReviewDiffGapLabel": "recipes__styles.folioReviewDiffGapLabel",
      "backgroundColor-kWkggS": "xjbqb8w",
      "borderRadius-kaIpWk": "x2u8bby",
      "borderStyle-ksu8eU": "xng3xce",
      "borderWidth-kMzoRj": "xc342km",
      "color-kMwMTN": "xo854b3",
      "cursor-kkrTdU": "x1ypdohk",
      "flex-kUk6DE": "x12lumcd",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "outline-kI3sdo": "xtyp3i9",
      "outlineOffset-kInvED": "xhfxdjs",
      "padding-kmVPX3": "xdqdrvq",
      "textAlign-k9WMMc": "x2b8uid",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:2335"
    },
    folioToolGroup: {
      "recipes__styles.folioToolGroup": "recipes__styles.folioToolGroup",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:2350"
    },
    folioToolGroupSummary: {
      "recipes__styles.folioToolGroupSummary": "recipes__styles.folioToolGroupSummary",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "x1u2x198",
      "color-kMwMTN": "x4j61rs",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x78zum5",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "fontWeight-k63SB2": "xuv8nkb",
      "gap-kOIVth": "x167g77z",
      "letterSpacing-kb6lSQ": "xwhmn0f",
      "outline-kI3sdo": "xtyp3i9",
      "outlineOffset-kInvED": "x7s97pk",
      "padding-kmVPX3": "x1q773pt",
      "textAlign-k9WMMc": "xdpxx8g",
      "textTransform-kP9fke": "xtvhhri",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:2355"
    },
    folioToolGroupLabel: {
      "recipes__styles.folioToolGroupLabel": "recipes__styles.folioToolGroupLabel",
      "flexShrink-kmuXW": "xs83m0k",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:2373"
    },
    folioToolGroupMeta: {
      "recipes__styles.folioToolGroupMeta": "recipes__styles.folioToolGroupMeta",
      "color-kMwMTN": "xo854b3",
      "fontWeight-k63SB2": "xk50ysn",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:2376"
    },
    folioToolGroupItems: {
      "recipes__styles.folioToolGroupItems": "recipes__styles.folioToolGroupItems",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "x167g77z",
      "padding-kmVPX3": "x1ica2du",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:2380"
    },
    folioCompactTool: {
      "recipes__styles.folioCompactTool": "recipes__styles.folioCompactTool",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "x1xqlerd",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderLeftColor-kaZRDh": "x656nhc x1oahhx4",
      "borderLeftWidth-kZ1KPB": "xe0pwq x7x6jat",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "display-k1xSpc": "x78zum5",
      "flexWrap-kwnvtZ": "x1a02dak",
      "gap-kOIVth": "x1j9xkj6",
      "padding-kmVPX3": "x2lkgqm",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:2388"
    },
    folioToolTop: {
      "recipes__styles.folioToolTop": "recipes__styles.folioToolTop",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "flex-kUk6DE": "x12lumcd",
      "gap-kOIVth": "x167g77z",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:2408"
    },
    folioStandaloneTool: {
      "recipes__styles.folioStandaloneTool": "recipes__styles.folioStandaloneTool",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "xjbqb8w xng4f5b",
      "borderLeftColor-kaZRDh": "xxm3rhz x1oahhx4",
      "borderLeftStyle-k4WBpm": "x19ypqd9",
      "borderLeftWidth-kZ1KPB": "x19sr0n1 x7x6jat",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "display-k1xSpc": "x78zum5",
      "flexWrap-kwnvtZ": "x1a02dak",
      "gap-kOIVth": "x1j9xkj6",
      "padding-kmVPX3": "x1ys2ahg",
      "transitionProperty-k1ekBW": "x15406qy",
      "transitionDuration-kIyJzY": "xcfkz4t",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:2420"
    },
    folioStandaloneToolGlyph: {
      "recipes__styles.folioStandaloneToolGlyph": "recipes__styles.folioStandaloneToolGlyph",
      "alignItems-kGNEyG": "x6s0dn4",
      "color-kMwMTN": "x4j61rs",
      "display-k1xSpc": "x3nfvp2",
      "flexShrink-kmuXW": "x2lah0s",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:2434"
    },
    folioStandaloneToolVerb: {
      "recipes__styles.folioStandaloneToolVerb": "recipes__styles.folioStandaloneToolVerb",
      "color-kMwMTN": "xzam3hi",
      "flexShrink-kmuXW": "x2lah0s",
      "fontSize-kGuDYH": "xyeytgb",
      "fontWeight-k63SB2": "xujcg47",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:2440"
    },
    folioStandaloneToolObject: {
      "recipes__styles.folioStandaloneToolObject": "recipes__styles.folioStandaloneToolObject",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "xyeytgb",
      "maxWidth-ks0D6T": "x193iq5w",
      "minWidth-k7Eaqz": "xeuugli",
      "overflow-kVQacm": "xb3r6kr",
      "textOverflow-kg5iWk": "xlyipyv",
      "whiteSpace-khDVqt": "xuxw1ft",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:2449"
    },
    folioToolActions: {
      "recipes__styles.folioToolActions": "recipes__styles.folioToolActions",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "flexShrink-kmuXW": "x2lah0s",
      "gap-kOIVth": "x195vfkc",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:2460"
    },
    folioToolImages: {
      "recipes__styles.folioToolImages": "recipes__styles.folioToolImages",
      "flexBasis-kCS8Yb": "x1l7klhg",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:2466"
    },
    folioToolSummary: {
      "recipes__styles.folioToolSummary": "recipes__styles.folioToolSummary",
      "color-kMwMTN": "xzam3hi",
      "flex-kUk6DE": "x98rzlu",
      "fontSize-kGuDYH": "xyeytgb",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:2469"
    },
    folioToolLabel: {
      "recipes__styles.folioToolLabel": "recipes__styles.folioToolLabel",
      "fontFamily-kMv6JI": "xmsun05",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:2475"
    },
    folioToolMeta: {
      "recipes__styles.folioToolMeta": "recipes__styles.folioToolMeta",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:2478"
    },
    folioToolToggle: {
      "recipes__styles.folioToolToggle": "recipes__styles.folioToolToggle",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "xjbqb8w xfyv0b1",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "color-kMwMTN": "xo854b3",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x3nfvp2",
      "flexShrink-kmuXW": "x2lah0s",
      "height-kZKoxP": "xmix8c7",
      "justifyContent-kjj79g": "xl56j7k",
      "marginLeft-koQZXg": "x11yfylt",
      "outline-kI3sdo": "xtyp3i9",
      "padding-kmVPX3": "x1717udv",
      "width-kzqmXN": "x1xp8n7a",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:2485"
    },
    folioToolArgText: {
      "recipes__styles.folioToolArgText": "recipes__styles.folioToolArgText",
      "fontFamily-kMv6JI": "x43irar",
      "fontSize-kGuDYH": "x1cup61c",
      "lineHeight-kLWn49": "x1dbl2gt",
      "whiteSpace-khDVqt": "x126k92a",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:2503"
    },
    folioToolContent: {
      "recipes__styles.folioToolContent": "recipes__styles.folioToolContent",
      "borderTopColor-kLZC3w": "xxxrwdy",
      "borderTopStyle-kPef9Z": "x13fuv20",
      "borderTopWidth-kEafiO": "x178xt8z",
      "flexBasis-kCS8Yb": "x1l7klhg",
      "marginTop-keoZOQ": "x7r5mf7",
      "padding-kmVPX3": "xdzhmzf",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:2509"
    },
    folioAnnotationTrigger: {
      "recipes__styles.folioAnnotationTrigger": "recipes__styles.folioAnnotationTrigger",
      "display-k1xSpc": "x78zum5",
      "alignItems-kGNEyG": "x6s0dn4",
      "gap-kOIVth": "x17d4w8g",
      "width-kzqmXN": "xezivpi",
      "padding-kmVPX3": "x9f0cxo",
      "backgroundColor-kWkggS": "xbfg7vj xfyv0b1",
      "borderColor-kVAM5u": "x1yi43by",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "x4j61rs",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "cursor-kkrTdU": "x1ypdohk",
      "outline-kI3sdo": "xtyp3i9",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:2517"
    },
    folioAnnotationItem: {
      "recipes__styles.folioAnnotationItem": "recipes__styles.folioAnnotationItem",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "x1ed6fcf",
      "width-kzqmXN": "xh8yej3",
      "padding-kmVPX3": "x1qmqqgu",
      "textAlign-k9WMMc": "x1yc453h",
      "backgroundColor-kWkggS": "xjbqb8w xfyv0b1",
      "borderWidth-kMzoRj": "xc342km",
      "borderRadius-kaIpWk": "x2u8bby",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "xif65rj",
      "lineHeight-kLWn49": "x37zpob",
      "overflowWrap-kHjlTd": "xj0a0fe",
      "cursor-kkrTdU": "x1ypdohk",
      "outline-kI3sdo": "xtyp3i9",
      "outlineOffset-kInvED": "x2ssjo2",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:2533"
    },
    folioAnnotationQuote: {
      "recipes__styles.folioAnnotationQuote": "recipes__styles.folioAnnotationQuote",
      "color-kMwMTN": "x4j61rs",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "whiteSpace-khDVqt": "xuxw1ft",
      "overflow-kVQacm": "xb3r6kr",
      "textOverflow-kg5iWk": "xlyipyv",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:2551"
    },
    folioConversationAnnotationDock: {
      "recipes__styles.folioConversationAnnotationDock": "recipes__styles.folioConversationAnnotationDock",
      "marginTop-keoZOQ": "x1k70j0n",
      "maxWidth-ks0D6T": "x193iq5w",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:2561"
    },
    folioConversationAnnotationList: {
      "recipes__styles.folioConversationAnnotationList": "recipes__styles.folioConversationAnnotationList",
      "marginTop-keoZOQ": "x1gslohp",
      "maxHeight-kskxy": "xbe37ce",
      "overflowY-kORKVm": "x1odjw0f",
      "overscrollBehavior-kZeWKH": "xish69e",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:2565"
    },
    folioAnnotationMarker: {
      "recipes__styles.folioAnnotationMarker": "recipes__styles.folioAnnotationMarker",
      "display-k1xSpc": "xrvj5dj",
      "placeItems-kgQiWS": "x1ku5rj1",
      "boxSizing-kB7OPa": "x9f619",
      "width-kzqmXN": "xvy4d1p",
      "height-kZKoxP": "x17rw0jw",
      "padding-kmVPX3": "x1717udv",
      "backgroundColor-kWkggS": "xjbqb8w x1xbp5r9",
      "color-kMwMTN": "x4j61rs",
      "borderColor-kVAM5u": "x9r1u3d x8yds74",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "borderRadius-kaIpWk": "x2u8bby",
      "cursor-kkrTdU": "x1ypdohk",
      "transitionProperty-k1ekBW": "xts7igz",
      "transitionDuration-kIyJzY": "xcfkz4t",
      "outline-kI3sdo": "xtyp3i9",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:2576"
    },
    folioAnnotationPopover: {
      "recipes__styles.folioAnnotationPopover": "recipes__styles.folioAnnotationPopover",
      "zIndex-kY2c9j": "x1w0boku",
      "boxSizing-kB7OPa": "x9f619",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "x883omv",
      "width-kzqmXN": "x1782fbm",
      "overflowWrap-kHjlTd": "xj0a0fe",
      "padding-kmVPX3": "xc7ga6q",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x1yi43by",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "boxShadow-kGVxlE": "xjdkkca",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "x1cup61c",
      "lineHeight-kLWn49": "x1evy7pa",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:2594"
    },
    folioAnnotationContent: {
      "recipes__styles.folioAnnotationContent": "recipes__styles.folioAnnotationContent",
      "minHeight-kAzted": "x2lwn1j",
      "overflowY-kORKVm": "x1odjw0f",
      "overscrollBehavior-kZeWKH": "xish69e",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:2613"
    },
    folioAnnotationInput: {
      "recipes__styles.folioAnnotationInput": "recipes__styles.folioAnnotationInput",
      "boxSizing-kB7OPa": "x9f619",
      "width-kzqmXN": "xh8yej3",
      "padding-kmVPX3": "x18tqr4w",
      "resize-kHenm0": "x288g5",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x1yi43by",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xzam3hi",
      "font-kVVagm": "xln7xf2",
      "outline-kI3sdo": "xtyp3i9",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:2618"
    },
    folioAnnotationActions: {
      "recipes__styles.folioAnnotationActions": "recipes__styles.folioAnnotationActions",
      "display-k1xSpc": "x78zum5",
      "flexShrink-kmuXW": "x2lah0s",
      "gap-kOIVth": "x17d4w8g",
      "flexWrap-kwnvtZ": "x1a02dak",
      "justifyContent-kjj79g": "x13a6bvl",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:2631"
    },
    folioAnnotationSave: {
      "recipes__styles.folioAnnotationSave": "recipes__styles.folioAnnotationSave",
      "borderStyle-ksu8eU": "xng3xce",
      "padding-kmVPX3": "x1hq6iwc",
      "backgroundColor-kWkggS": "xisamgg",
      "color-kMwMTN": "xzn77dy",
      "fontSize-kGuDYH": "x1cup61c",
      "cursor-kkrTdU": "x1ypdohk",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:2638"
    },
    folioEmbeddedToolTrigger: {
      "recipes__styles.folioEmbeddedToolTrigger": "recipes__styles.folioEmbeddedToolTrigger",
      "alignItems-kGNEyG": "x1pha0wt",
      "backgroundColor-kWkggS": "xjbqb8w",
      "borderStyle-ksu8eU": "xng3xce",
      "color-kMwMTN": "xzam3hi",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x167g77z",
      "minWidth-k7Eaqz": "xeuugli",
      "padding-kmVPX3": "x1717udv",
      "textAlign-k9WMMc": "xdpxx8g",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:2646"
    },
    folioEmbeddedToolPreview: {
      "recipes__styles.folioEmbeddedToolPreview": "recipes__styles.folioEmbeddedToolPreview",
      "color-kMwMTN": "xo854b3",
      "flex-kUk6DE": "x98rzlu",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "minWidth-k7Eaqz": "xeuugli",
      "overflow-kVQacm": "xb3r6kr",
      "textOverflow-kg5iWk": "xlyipyv",
      "whiteSpace-khDVqt": "xuxw1ft",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:2659"
    },
    folioEmbeddedToolOpen: {
      "recipes__styles.folioEmbeddedToolOpen": "recipes__styles.folioEmbeddedToolOpen",
      "color-kMwMTN": "x4j61rs",
      "flexShrink-kmuXW": "x2lah0s",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "xyeytgb",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:2669"
    },
    threadGroupHeader: {
      "recipes__styles.threadGroupHeader": "recipes__styles.threadGroupHeader",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "x1ttc42c",
      "display-k1xSpc": "x78zum5",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:2675"
    },
    threadGroupCreate: {
      "recipes__styles.threadGroupCreate": "recipes__styles.threadGroupCreate",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "xjbqb8w x17veivm",
      "borderStyle-ksu8eU": "xng3xce",
      "color-kMwMTN": "xo854b3",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x78zum5",
      "flexShrink-kmuXW": "x2lah0s",
      "height-kZKoxP": "x1gnnpzl",
      "justifyContent-kjj79g": "xl56j7k",
      "marginRight-km5ZXQ": "x15ku74s",
      "outline-kI3sdo": "xtyp3i9",
      "outlineOffset-kInvED": "x1bqaal",
      "padding-kmVPX3": "x1717udv",
      "width-kzqmXN": "x1849jeq",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:2683"
    },
    mobileThreadGroupHeader: {
      "recipes__styles.mobileThreadGroupHeader": "recipes__styles.mobileThreadGroupHeader",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:2699"
    },
    mobileThreadGroupCreate: {
      "recipes__styles.mobileThreadGroupCreate": "recipes__styles.mobileThreadGroupCreate",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "xjbqb8w x1xbp5r9",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xo854b3",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x78zum5",
      "flexShrink-kmuXW": "x2lah0s",
      "height-kZKoxP": "x5kalc8",
      "justifyContent-kjj79g": "xl56j7k",
      "marginLeft-koQZXg": "x16vho4v",
      "outline-kI3sdo": "xtyp3i9",
      "outlineOffset-kInvED": "x7s97pk",
      "padding-kmVPX3": "x1717udv",
      "width-kzqmXN": "x10h3iyq",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/recipes.js:2704"
    }
  };

  // components/my-agent-classic-ui/stylex/controls.js
  var token2 = (name) => `var(--web-ui-${name})`;
  var ink2 = token2("color-text");
  var mutedInk2 = token2("color-text-muted");
  var paper2 = token2("color-surface-muted");
  var paperRaised2 = token2("color-surface");
  var rule2 = token2("color-border");
  var ruleStrong2 = token2("color-border-strong");
  var green2 = token2("color-accent");
  var greenContrast2 = token2("color-accent-contrast");
  var greenWash2 = token2("color-accent-muted");
  var overlay2 = token2("color-overlay");
  var sans2 = token2("font-family-sans");
  var display2 = token2("font-family-display");
  var typeLabel2 = token2("type-label-size");
  var typeBodySmall2 = token2("type-body-small-size");
  var radiusControl2 = token2("radius-control");
  var radiusPill = token2("radius-pill");
  var elevationMenu2 = token2("elevation-menu");
  var motionFast2 = token2("motion-fast");
  var controlsStyles = {
    settingsSearch: {
      "controls__controlsStyles.settingsSearch": "controls__controlsStyles.settingsSearch",
      "display-k1xSpc": "x1lliihq",
      "position-kVAEAm": "x1n2onr6",
      "maxWidth-ks0D6T": "x6ymgno",
      "marginTop-keoZOQ": "xhrpt6u",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/controls.js:25"
    },
    settingsPickerInput: {
      "controls__controlsStyles.settingsPickerInput": "controls__controlsStyles.settingsPickerInput",
      "boxSizing-kB7OPa": "x9f619",
      "width-kzqmXN": "xh8yej3",
      "minHeight-kAzted": "xgujvf1",
      "padding-kmVPX3": "x153ncpu",
      "borderColor-kVAM5u": "x1yi43by",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "backgroundColor-kWkggS": "xbfg7vj",
      "color-kMwMTN": "xzam3hi xmmk2wl",
      "font-kVVagm": "xln7xf2",
      "opacity-kSiTet": "xfqoyci",
      "outline-kI3sdo": "xtyp3i9",
      "outlineOffset-kInvED": "x1ewu8gn",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/controls.js:31"
    },
    settingsModelInput: {
      "controls__controlsStyles.settingsModelInput": "controls__controlsStyles.settingsModelInput",
      "width-kzqmXN": "xz7d24",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/controls.js:47"
    },
    filterComboboxWidth: {
      "controls__controlsStyles.filterComboboxWidth": "controls__controlsStyles.filterComboboxWidth",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/controls.js:50"
    },
    filterComboboxControl: {
      "controls__controlsStyles.filterComboboxControl": "controls__controlsStyles.filterComboboxControl",
      "minWidth-k7Eaqz": "xeuugli",
      "position-kVAEAm": "x1n2onr6",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/controls.js:53"
    },
    filterComboboxInput: {
      "controls__controlsStyles.filterComboboxInput": "controls__controlsStyles.filterComboboxInput",
      "display-k1xSpc": "x1lliihq",
      "minWidth-k7Eaqz": "xeuugli",
      "paddingInlineEnd-kwRFfy": "x5zjp28",
      "textOverflow-kg5iWk": "xlyipyv",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/controls.js:57"
    },
    filterComboboxTrigger: {
      "controls__controlsStyles.filterComboboxTrigger": "controls__controlsStyles.filterComboboxTrigger",
      "position-kVAEAm": "x10l6tqk",
      "insetBlock-kYYq5F": "xbj9g94",
      "insetInlineEnd-kt4wiu": "x1h1655f",
      "width-kzqmXN": "x1849jeq",
      "display-k1xSpc": "xrvj5dj",
      "placeItems-kgQiWS": "x1ku5rj1",
      "padding-kmVPX3": "x1717udv",
      "backgroundColor-kWkggS": "xjbqb8w",
      "color-kMwMTN": "xzam3hi",
      "cursor-kkrTdU": "x1ypdohk",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/controls.js:63"
    },
    filterComboboxItem: {
      "controls__controlsStyles.filterComboboxItem": "controls__controlsStyles.filterComboboxItem",
      "whiteSpace-khDVqt": "xuxw1ft",
      "overflow-kVQacm": "xb3r6kr",
      "textOverflow-kg5iWk": "xlyipyv",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/controls.js:76"
    },
    filterComboboxDescription: {
      "controls__controlsStyles.filterComboboxDescription": "controls__controlsStyles.filterComboboxDescription",
      "whiteSpace-khDVqt": "xuxw1ft",
      "overflow-kVQacm": "xb3r6kr",
      "textOverflow-kg5iWk": "xlyipyv",
      "direction-ksoyAI": "xzyj77d",
      "textAlign-k9WMMc": "xdpxx8g",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/controls.js:81"
    },
    settingsPickerPopup: {
      "controls__controlsStyles.settingsPickerPopup": "controls__controlsStyles.settingsPickerPopup",
      "zIndex-kY2c9j": "x1n327nk",
      "boxSizing-kB7OPa": "x9f619",
      "padding-kmVPX3": "xfawy5m",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "backgroundColor-kWkggS": "xbfg7vj",
      "color-kMwMTN": "xzam3hi",
      "boxShadow-kGVxlE": "xjdkkca",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/controls.js:88"
    },
    settingsSearchResults: {
      "controls__controlsStyles.settingsSearchResults": "controls__controlsStyles.settingsSearchResults",
      "position-kVAEAm": "x10l6tqk",
      "inset-kpwlN0": "xzsq9en",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/controls.js:98"
    },
    settingsPickerList: {
      "controls__controlsStyles.settingsPickerList": "controls__controlsStyles.settingsPickerList",
      "maxHeight-kskxy": "xkdsgaw",
      "overflow-kVQacm": "xysyzu8",
      "overscrollBehavior-kZeWKH": "xish69e",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/controls.js:102"
    },
    settingsPickerItem: {
      "controls__controlsStyles.settingsPickerItem": "controls__controlsStyles.settingsPickerItem",
      "padding-kmVPX3": "x1160tuk",
      "borderRadius-kaIpWk": "x12oqio5",
      "overflowWrap-kHjlTd": "xj0a0fe",
      "cursor-kkrTdU": "x1ypdohk",
      "backgroundColor-kWkggS": "xf12j37",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/controls.js:107"
    },
    settingsPickerDescription: {
      "controls__controlsStyles.settingsPickerDescription": "controls__controlsStyles.settingsPickerDescription",
      "display-k1xSpc": "x1lliihq",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "xyeytgb",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/controls.js:114"
    },
    settingsSelectTrigger: {
      "controls__controlsStyles.settingsSelectTrigger": "controls__controlsStyles.settingsSelectTrigger",
      "display-k1xSpc": "x78zum5",
      "alignItems-kGNEyG": "x6s0dn4",
      "justifyContent-kjj79g": "x1qughib",
      "gap-kOIVth": "x167g77z",
      "textAlign-k9WMMc": "x1yc453h",
      "cursor-kkrTdU": "x1ypdohk xtgyt42",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/controls.js:119"
    },
    settingsLabeledSelect: {
      "controls__controlsStyles.settingsLabeledSelect": "controls__controlsStyles.settingsLabeledSelect",
      "maxWidth-ks0D6T": "xenqwtf",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/controls.js:127"
    },
    settingsSelectPopup: {
      "controls__controlsStyles.settingsSelectPopup": "controls__controlsStyles.settingsSelectPopup",
      "width-kzqmXN": "x1hhjr3y",
      "maxWidth-ks0D6T": "x7k7lee",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/controls.js:130"
    },
    settingsSelectItem: {
      "controls__controlsStyles.settingsSelectItem": "controls__controlsStyles.settingsSelectItem",
      "fontWeight-k63SB2": "xkj54ki",
      "opacity-kSiTet": "xtlgd9q",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/controls.js:134"
    },
    settingsPickerEmpty: {
      "controls__controlsStyles.settingsPickerEmpty": "controls__controlsStyles.settingsPickerEmpty",
      "display-k1xSpc": "x1lliihq",
      "padding-kmVPX3": "x1160tuk",
      "color-kMwMTN": "xo854b3",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/controls.js:138"
    },
    settingsPreferenceRow: {
      "controls__controlsStyles.settingsPreferenceRow": "controls__controlsStyles.settingsPreferenceRow",
      "alignItems-kGNEyG": "x1cy8zhl",
      "borderBottomColor-kL6WhQ": "x1ws6nkb",
      "borderBottomStyle-kfdmCh": "x1q0q8m5",
      "borderBottomWidth-kt9PQ7": "xso031l",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x1665zp3",
      "justifyContent-kjj79g": "x1qughib",
      "padding-kmVPX3": "x1easoi4",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/controls.js:143"
    },
    settingsPreferenceCopy: {
      "controls__controlsStyles.settingsPreferenceCopy": "controls__controlsStyles.settingsPreferenceCopy",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "x1nejdyq",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/controls.js:154"
    },
    settingsPreferenceTitle: {
      "controls__controlsStyles.settingsPreferenceTitle": "controls__controlsStyles.settingsPreferenceTitle",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "x1jvydc1",
      "fontWeight-k63SB2": "x1s688f",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/controls.js:159"
    },
    settingsPreferenceDescription: {
      "controls__controlsStyles.settingsPreferenceDescription": "controls__controlsStyles.settingsPreferenceDescription",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "x1cup61c",
      "lineHeight-kLWn49": "x1evy7pa",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/controls.js:164"
    },
    appearanceSelectRow: {
      "controls__controlsStyles.appearanceSelectRow": "controls__controlsStyles.appearanceSelectRow",
      "@media (max-width: 560px)_flexDirection-k7RFa4": "x1oouwu2",
      "@media (max-width: 560px)_gap-kzuudu": "x1ovtwlx",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/controls.js:169"
    },
    settingsSwitchTrack: {
      "controls__controlsStyles.settingsSwitchTrack": "controls__controlsStyles.settingsSwitchTrack",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "xq0kyp4 xavwgc3",
      "borderColor-kVAM5u": "x3m1fhv x42b5cn",
      "borderRadius-kaIpWk": "xnazypp",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "boxSizing-kB7OPa": "x9f619",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x3nfvp2",
      "flexShrink-kmuXW": "x2lah0s",
      "height-kZKoxP": "x1qx5ct2",
      "marginTop-keoZOQ": "xr9ek0c",
      "outline-kI3sdo": "xtyp3i9",
      "outlineOffset-kInvED": "x1hl8ikr",
      "padding-kmVPX3": "x1i3ajwb",
      "transitionDuration-kIyJzY": "xcfkz4t",
      "transitionProperty-k1ekBW": "xts7igz",
      "width-kzqmXN": "x14qfxbe",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/controls.js:175"
    },
    settingsSwitchThumb: {
      "controls__controlsStyles.settingsSwitchThumb": "controls__controlsStyles.settingsSwitchThumb",
      "backgroundColor-kWkggS": "xnahnr7 xgcc42q",
      "borderRadius-kaIpWk": "xnazypp",
      "display-k1xSpc": "x1lliihq",
      "height-kZKoxP": "x1v9usgg",
      "marginInlineStart-keTefX": "x1lziwak x15craib",
      "transitionDuration-kIyJzY": "xcfkz4t",
      "transitionProperty-k1ekBW": "x1v5o1qf",
      "width-kzqmXN": "x6jxa94",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/controls.js:195"
    },
    settingsHeaderActions: {
      "controls__controlsStyles.settingsHeaderActions": "controls__controlsStyles.settingsHeaderActions",
      "alignItems-kGNEyG": "xuk3077",
      "display-k1xSpc": "x78zum5",
      "flexShrink-kmuXW": "x2lah0s",
      "flexWrap-kwnvtZ": "x1a02dak",
      "gap-kOIVth": "x1af02g3",
      "justifyContent-kjj79g": "x13a6bvl",
      "@media (max-width: 680px)_alignItems-kXLlor": "xiavmr3",
      "@media (max-width: 680px)_flexDirection-kQmE7C": "x1nhm2qt",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/controls.js:205"
    },
    fieldGroup: {
      "controls__controlsStyles.fieldGroup": "controls__controlsStyles.fieldGroup",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "x1baocgg",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/controls.js:217"
    },
    fieldLabel: {
      "controls__controlsStyles.fieldLabel": "controls__controlsStyles.fieldLabel",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "x43irar",
      "fontSize-kGuDYH": "xyeytgb",
      "fontWeight-k63SB2": "xujcg47",
      "lineHeight-kLWn49": "x1e6ixt1",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/controls.js:222"
    },
    fieldControl: {
      "controls__controlsStyles.fieldControl": "controls__controlsStyles.fieldControl",
      "appearance-kysU6D": "xjyslct",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x1yi43by",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "boxSizing-kB7OPa": "x9f619",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "x43irar",
      "fontSize-kGuDYH": "x1cup61c",
      "lineHeight-kLWn49": "x1u9v6ox",
      "minHeight-kAzted": "xu97haq",
      "minWidth-k7Eaqz": "xeuugli",
      "outline-kI3sdo": "xfqlk9i",
      "outlineOffset-kInvED": "x1y3gkto",
      "padding-kmVPX3": "xo9ii7c",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/controls.js:229"
    },
    nativeSelect: {
      "controls__controlsStyles.nativeSelect": "controls__controlsStyles.nativeSelect",
      "appearance-kysU6D": "x1xb5t5o",
      "paddingRight-kpe85a": "x18qnlg7",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/controls.js:248"
    },
    dialogOverlay: {
      "controls__controlsStyles.dialogOverlay": "controls__controlsStyles.dialogOverlay",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "x1ixf6sa",
      "display-k1xSpc": "x78zum5",
      "inset-kpwlN0": "x10a8y8t",
      "justifyContent-kjj79g": "xl56j7k",
      "padding-kmVPX3": "x11etush",
      "position-kVAEAm": "xixxii4",
      "zIndex-kY2c9j": "x1478y4x",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/controls.js:252"
    },
    dialogPanel: {
      "controls__controlsStyles.dialogPanel": "controls__controlsStyles.dialogPanel",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x1yi43by",
      "borderRadius-kaIpWk": "x1a8t66s",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "boxShadow-kGVxlE": "x1op9wgr",
      "color-kMwMTN": "xzam3hi",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "maxHeight-kskxy": "xy2oaap",
      "overflow-kVQacm": "xb3r6kr",
      "width-kzqmXN": "x1cy49o3",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/controls.js:262"
    },
    dialogBody: {
      "controls__controlsStyles.dialogBody": "controls__controlsStyles.dialogBody",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "xcu8gk1",
      "minHeight-kAzted": "x2lwn1j",
      "overflowY-kORKVm": "x1odjw0f",
      "padding-kmVPX3": "x1vx3so4",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/controls.js:276"
    }
  };

  // components/my-agent-classic-ui/stylex/settings.js
  var token3 = (name) => `var(--web-ui-${name})`;
  var ink3 = token3("color-text");
  var mutedInk3 = token3("color-text-muted");
  var paper3 = token3("color-surface-muted");
  var paperRaised3 = token3("color-surface");
  var paperMuted2 = token3("color-canvas");
  var rule3 = token3("color-border");
  var ruleStrong3 = token3("color-border-strong");
  var green3 = token3("color-accent");
  var red2 = token3("color-danger");
  var display3 = token3("font-family-display");
  var mono2 = token3("font-family-mono");
  var typeCaption2 = token3("type-caption-size");
  var typeLabel3 = token3("type-label-size");
  var typeBodySmall3 = token3("type-body-small-size");
  var typeHeading2 = token3("type-heading-size");
  var radiusPanel = token3("radius-panel");
  var radiusPill2 = token3("radius-pill");
  var workbenchDividerWidth2 = token3("space-workbench-divider-width");
  var workbenchDividerLine2 = token3("style-workbench-divider-line");
  var workbenchSelectionEdge2 = token3("space-workbench-selection-edge");
  var settingsStyles = {
    settingsBody: {
      "settings__settingsStyles.settingsBody": "settings__settingsStyles.settingsBody",
      "--my-agent-settings-heading-family": "xwd7p4d",
      "--my-agent-settings-title-weight": "x7akohu",
      "backgroundColor-kWkggS": "x1ttc42c",
      "boxSizing-kB7OPa": "x9f619",
      "height-kZKoxP": "x5yr21d",
      "minHeight-kAzted": "x2lwn1j",
      "overflowY-kORKVm": "x1odjw0f",
      "padding-kmVPX3": "xvk6vvq",
      "width-kzqmXN": "xh8yej3",
      "@media (max-width: 680px)_padding-kHPQXn": "xisu1pu",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/settings.js:31"
    },
    settingsHeader: {
      "settings__settingsStyles.settingsHeader": "settings__settingsStyles.settingsHeader",
      "borderBottomColor-kL6WhQ": "xkckr4a",
      "borderBottomStyle-kfdmCh": "x1tbapdt",
      "borderBottomWidth-kt9PQ7": "x1nxpncd",
      "margin-kogj98": "x19bbpc0",
      "maxWidth-ks0D6T": "x10xiq2s",
      "paddingBottom-kGO01o": "x1t4gjm",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/settings.js:45"
    },
    settingsWorkspace: {
      "settings__settingsStyles.settingsWorkspace": "settings__settingsStyles.settingsWorkspace",
      "alignItems-kGNEyG": "x7a106z",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "x1y9zxd1",
      "gridTemplateColumns-kumcoG": "x1nceu0g",
      "margin-kogj98": "x19bbpc0",
      "maxWidth-ks0D6T": "x10xiq2s",
      "paddingTop-kLKAdn": "xm77wn2",
      "@media (max-width: 780px)_gap-kD9SO0": "xy8qhry",
      "@media (max-width: 780px)_gridTemplateColumns-kyhfbP": "x1l0jvs",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/settings.js:53"
    },
    settingsNav: {
      "settings__settingsStyles.settingsNav": "settings__settingsStyles.settingsNav",
      "borderTopColor-kLZC3w": "x1pqjyv0",
      "borderTopStyle-kPef9Z": "x13fuv20",
      "borderTopWidth-kEafiO": "x178xt8z",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "position-kVAEAm": "x7wzq59",
      "top-k87sOh": "x8l1umf",
      "@media (max-width: 780px)_position-k281wk": "x1qkatac",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/settings.js:66"
    },
    settingsNavLink: {
      "settings__settingsStyles.settingsNavLink": "settings__settingsStyles.settingsNavLink",
      "alignItems-kGNEyG": "x6s0dn4",
      "borderBottomColor-kL6WhQ": "x179k1d0",
      "borderBottomStyle-kfdmCh": "x1q0q8m5",
      "borderBottomWidth-kt9PQ7": "xso031l",
      "color-kMwMTN": "xzam3hi",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "x883omv",
      "gridTemplateColumns-kumcoG": "xbq0b9i",
      "padding-kmVPX3": "x3ywebk",
      "textDecoration-kybGjl": "x1hl2dhg",
      "outline-kI3sdo": "xsinpg2",
      "outlineOffset-kInvED": "x1hl8ikr",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/settings.js:78"
    },
    settingsNavHeading: {
      "settings__settingsStyles.settingsNavHeading": "settings__settingsStyles.settingsNavHeading",
      "margin-kogj98": "x7jlztq",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "xyeytgb",
      "fontWeight-k63SB2": "x1s688f",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/settings.js:92"
    },
    settingsJumpTarget: {
      "settings__settingsStyles.settingsJumpTarget": "settings__settingsStyles.settingsJumpTarget",
      "outline-kI3sdo": "xt0gb3i",
      "outlineOffset-kInvED": "x1ewu8gn",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/settings.js:98"
    },
    settingsNavLinkSelected: {
      "settings__settingsStyles.settingsNavLinkSelected": "settings__settingsStyles.settingsNavLinkSelected",
      "backgroundColor-kWkggS": "x1i7qj6q",
      "boxShadow-kGVxlE": "xy08867",
      "color-kMwMTN": "xe29kvz",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/settings.js:102"
    },
    settingsNavCopy: {
      "settings__settingsStyles.settingsNavCopy": "settings__settingsStyles.settingsNavCopy",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "x1ed6fcf",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/settings.js:107"
    },
    settingsNavDescription: {
      "settings__settingsStyles.settingsNavDescription": "settings__settingsStyles.settingsNavDescription",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "xyeytgb",
      "lineHeight-kLWn49": "x1xfvgam",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/settings.js:113"
    },
    settingsContent: {
      "settings__settingsStyles.settingsContent": "settings__settingsStyles.settingsContent",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/settings.js:118"
    },
    settingsSectionHeader: {
      "settings__settingsStyles.settingsSectionHeader": "settings__settingsStyles.settingsSectionHeader",
      "borderBottomColor-kL6WhQ": "xkckr4a",
      "borderBottomStyle-kfdmCh": "x1tbapdt",
      "borderBottomWidth-kt9PQ7": "x1nxpncd",
      "paddingBottom-kGO01o": "x1t4gjm",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/settings.js:121"
    },
    settingsTitle: {
      "settings__settingsStyles.settingsTitle": "settings__settingsStyles.settingsTitle",
      "fontFamily-kMv6JI": "x1s0bipz",
      "fontSize-kGuDYH": "x1m6oxru",
      "fontWeight-k63SB2": "xmqi5p1",
      "lineHeight-kLWn49": "x1f41ap9",
      "margin-kogj98": "x177ocmq",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/settings.js:127"
    },
    settingsIntro: {
      "settings__settingsStyles.settingsIntro": "settings__settingsStyles.settingsIntro",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "x1jvydc1",
      "lineHeight-kLWn49": "x1jjo3f5",
      "margin-kogj98": "x1ghz6dp",
      "maxWidth-ks0D6T": "xrlsmeg",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/settings.js:134"
    },
    settingsSection: {
      "settings__settingsStyles.settingsSection": "settings__settingsStyles.settingsSection",
      "marginTop-keoZOQ": "xib59rt",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/settings.js:142"
    },
    settingsTitleRow: {
      "settings__settingsStyles.settingsTitleRow": "settings__settingsStyles.settingsTitleRow",
      "alignItems-kGNEyG": "x7a106z",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x1665zp3",
      "justifyContent-kjj79g": "x1qughib",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/settings.js:145"
    },
    settingsConnectionMark: {
      "settings__settingsStyles.settingsConnectionMark": "settings__settingsStyles.settingsConnectionMark",
      "borderColor-kVAM5u": "x1yi43by",
      "borderRadius-kaIpWk": "xnazypp",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xo854b3",
      "flexShrink-kmuXW": "x2lah0s",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "padding-kmVPX3": "x1jmcyos",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/settings.js:151"
    },
    settingsSectionHeading: {
      "settings__settingsStyles.settingsSectionHeading": "settings__settingsStyles.settingsSectionHeading",
      "borderBottomColor-kL6WhQ": "x179k1d0",
      "borderBottomStyle-kfdmCh": "x1q0q8m5",
      "borderBottomWidth-kt9PQ7": "xso031l",
      "paddingBottom-kGO01o": "x1ug4tga",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/settings.js:162"
    },
    settingsSectionTitle: {
      "settings__settingsStyles.settingsSectionTitle": "settings__settingsStyles.settingsSectionTitle",
      "fontFamily-kMv6JI": "x1s0bipz",
      "fontSize-kGuDYH": "xypbdpq",
      "fontWeight-k63SB2": "x1s688f",
      "margin-kogj98": "x1ghz6dp",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/settings.js:168"
    },
    settingsSectionDescription: {
      "settings__settingsStyles.settingsSectionDescription": "settings__settingsStyles.settingsSectionDescription",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "x1cup61c",
      "lineHeight-kLWn49": "x1evy7pa",
      "margin-kogj98": "x1pz56wa",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/settings.js:174"
    },
    appearanceControl: {
      "settings__settingsStyles.appearanceControl": "settings__settingsStyles.appearanceControl",
      "flexShrink-kmuXW": "x2lah0s",
      "minWidth-k7Eaqz": "xeuugli",
      "width-kzqmXN": "xjcl05r",
      "@media (max-width: 560px)_width-kniXjL": "xc1fze",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/settings.js:180"
    },
    accountSessionRow: {
      "settings__settingsStyles.accountSessionRow": "settings__settingsStyles.accountSessionRow",
      "alignItems-kGNEyG": "x6s0dn4",
      "borderBottomColor-kL6WhQ": "x1ws6nkb",
      "borderBottomStyle-kfdmCh": "x1q0q8m5",
      "borderBottomWidth-kt9PQ7": "xso031l",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x1665zp3",
      "justifyContent-kjj79g": "x1qughib",
      "padding-kmVPX3": "x14pivak",
      "@media (max-width: 560px)_alignItems-kBGVVP": "xpgjd4n",
      "@media (max-width: 560px)_flexDirection-k7RFa4": "x1oouwu2",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/settings.js:186"
    },
    machineAccountRow: {
      "settings__settingsStyles.machineAccountRow": "settings__settingsStyles.machineAccountRow",
      "alignItems-kGNEyG": "x6s0dn4",
      "borderBottomColor-kL6WhQ": "x1ws6nkb",
      "borderBottomStyle-kfdmCh": "x1q0q8m5",
      "borderBottomWidth-kt9PQ7": "xso031l",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x1665zp3",
      "justifyContent-kjj79g": "x1qughib",
      "padding-kmVPX3": "x14pivak",
      "@media (max-width: 680px)_alignItems-kXLlor": "xiavmr3",
      "@media (max-width: 680px)_flexDirection-kQmE7C": "x1nhm2qt",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/settings.js:200"
    },
    machineAccountActions: {
      "settings__settingsStyles.machineAccountActions": "settings__settingsStyles.machineAccountActions",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "flexWrap-kwnvtZ": "x1a02dak",
      "gap-kOIVth": "xmmi0ta",
      "justifyContent-kjj79g": "x13a6bvl",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/settings.js:214"
    },
    machineAccountConfirmation: {
      "settings__settingsStyles.machineAccountConfirmation": "settings__settingsStyles.machineAccountConfirmation",
      "color-kMwMTN": "xo854b3",
      "flexBasis-kCS8Yb": "x1l7klhg",
      "fontSize-kGuDYH": "xyeytgb",
      "lineHeight-kLWn49": "x1evy7pa",
      "maxWidth-ks0D6T": "x1dq269h",
      "textAlign-k9WMMc": "x1hr2gdg",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/settings.js:221"
    },
    machineAccountButton: {
      "settings__settingsStyles.machineAccountButton": "settings__settingsStyles.machineAccountButton",
      "marginTop-keoZOQ": "xdj266r",
      "minHeight-kAzted": "x141feeh",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/settings.js:229"
    },
    machineAccountDangerButton: {
      "settings__settingsStyles.machineAccountDangerButton": "settings__settingsStyles.machineAccountDangerButton",
      "borderColor-kVAM5u": "x3unyxx",
      "color-kMwMTN": "xhlxirx",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/settings.js:233"
    },
    settingsStatus: {
      "settings__settingsStyles.settingsStatus": "settings__settingsStyles.settingsStatus",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "minHeight-kAzted": "x1o1nzlu",
      "paddingTop-kLKAdn": "x889kno",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/settings.js:237"
    },
    settingsStatusError: {
      "settings__settingsStyles.settingsStatusError": "settings__settingsStyles.settingsStatusError",
      "color-kMwMTN": "xhlxirx",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/settings.js:244"
    },
    settingsDirectoryList: {
      "settings__settingsStyles.settingsDirectoryList": "settings__settingsStyles.settingsDirectoryList",
      "listStyle-kB88ic": "xe8uvvx",
      "margin-kogj98": "x1ghz6dp",
      "padding-kmVPX3": "x1717udv",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/settings.js:247"
    },
    settingsDirectoryRow: {
      "settings__settingsStyles.settingsDirectoryRow": "settings__settingsStyles.settingsDirectoryRow",
      "alignItems-kGNEyG": "x6s0dn4",
      "borderBottomColor-kL6WhQ": "x1ws6nkb",
      "borderBottomStyle-kfdmCh": "x1q0q8m5",
      "borderBottomWidth-kt9PQ7": "xso031l",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x1c1vhfx",
      "justifyContent-kjj79g": "x1qughib",
      "padding-kmVPX3": "xwnq9z5",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/settings.js:252"
    },
    settingsDirectoryCopy: {
      "settings__settingsStyles.settingsDirectoryCopy": "settings__settingsStyles.settingsDirectoryCopy",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "fontSize-kGuDYH": "x1cup61c",
      "gap-kOIVth": "x1jnr06f",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/settings.js:262"
    },
    settingsEmptyState: {
      "settings__settingsStyles.settingsEmptyState": "settings__settingsStyles.settingsEmptyState",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "x1cup61c",
      "margin-kogj98": "xhv1u6h",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/settings.js:269"
    },
    settingsAction: {
      "settings__settingsStyles.settingsAction": "settings__settingsStyles.settingsAction",
      "backgroundColor-kWkggS": "x1l9ydpy",
      "borderColor-kVAM5u": "xbqeov2",
      "borderRadius-kaIpWk": "x1lpxpf2",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "x8qahuj",
      "cursor-kkrTdU": "x1ypdohk",
      "fontSize-kGuDYH": "x1cup61c",
      "marginTop-keoZOQ": "xw7yly9",
      "padding-kmVPX3": "x153ncpu",
      "outline-kI3sdo": "xtyp3i9",
      "outlineOffset-kInvED": "x1hl8ikr",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/settings.js:274"
    },
    settingsQuietAction: {
      "settings__settingsStyles.settingsQuietAction": "settings__settingsStyles.settingsQuietAction",
      "backgroundColor-kWkggS": "xjbqb8w",
      "borderColor-kVAM5u": "x1yi43by",
      "borderRadius-kaIpWk": "x1lpxpf2",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xzam3hi",
      "cursor-kkrTdU": "x1ypdohk",
      "fontSize-kGuDYH": "xyeytgb",
      "marginTop-keoZOQ": "xw7yly9",
      "padding-kmVPX3": "x2lkgqm",
      "outline-kI3sdo": "xtyp3i9",
      "outlineOffset-kInvED": "x1hl8ikr",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/settings.js:288"
    },
    settingsServerForm: {
      "settings__settingsStyles.settingsServerForm": "settings__settingsStyles.settingsServerForm",
      "alignItems-kGNEyG": "x1qjc9v5",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "x883omv",
      "gridTemplateColumns-kumcoG": "xxfwaov",
      "marginTop-keoZOQ": "xw7yly9",
      "@media (max-width: 680px)_gridTemplateColumns-kmCKJZ": "x2s4wb2",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/settings.js:302"
    },
    settingsServerInput: {
      "settings__settingsStyles.settingsServerInput": "settings__settingsStyles.settingsServerInput",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x1yi43by",
      "borderRadius-kaIpWk": "x1lpxpf2",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "xyeytgb",
      "minWidth-k7Eaqz": "xeuugli",
      "padding-kmVPX3": "x1uzaqoa",
      "outline-kI3sdo": "xtyp3i9",
      "outlineOffset-kInvED": "x1y3gkto",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/settings.js:312"
    },
    settingsTitleRowResponsive: {
      "settings__settingsStyles.settingsTitleRowResponsive": "settings__settingsStyles.settingsTitleRowResponsive",
      "@media (max-width: 680px)_alignItems-kXLlor": "xiavmr3",
      "@media (max-width: 680px)_flexDirection-kQmE7C": "x1nhm2qt",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/settings.js:326"
    },
    settingsClose: {
      "settings__settingsStyles.settingsClose": "settings__settingsStyles.settingsClose",
      "backgroundColor-kWkggS": "x1xbp5r9",
      "borderColor-kVAM5u": "x1yi43by x1xn58cz",
      "color-kMwMTN": "xzam3hi x1uf8kzk",
      "outline-kI3sdo": "xfqlk9i",
      "outlineOffset-kInvED": "x1hl8ikr",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/settings.js:332"
    }
  };

  // components/my-agent-classic-ui/stylex/admin.js
  var token4 = (name) => `var(--web-ui-${name})`;
  var ink4 = token4("color-text");
  var mutedInk4 = token4("color-text-muted");
  var paper4 = token4("color-surface-muted");
  var paperRaised4 = token4("color-surface");
  var paperMuted3 = token4("color-canvas");
  var rule4 = token4("color-border");
  var ruleStrong4 = token4("color-border-strong");
  var green4 = token4("color-accent");
  var greenWash3 = token4("color-accent-muted");
  var successWash = token4("color-success-muted");
  var red3 = token4("color-danger");
  var redWash2 = token4("color-danger-muted");
  var cloth = token4("color-surface-inverse");
  var clothDark = token4("color-surface-inverse-strong");
  var inverseInk = token4("color-text-inverse");
  var inverseMutedInk = token4("color-text-inverse-muted");
  var inverseRule = token4("color-border-inverse");
  var sans3 = token4("font-family-sans");
  var display4 = token4("font-family-display");
  var mono3 = token4("font-family-mono");
  var typeMicro2 = token4("type-micro-size");
  var typeCaption3 = token4("type-caption-size");
  var typeLabel4 = token4("type-label-size");
  var typeBodySmall4 = token4("type-body-small-size");
  var typeBody2 = token4("type-body-size");
  var radiusControl3 = token4("radius-control");
  var radiusDialog2 = token4("radius-dialog");
  var radiusPill3 = token4("radius-pill");
  var radiusCircle2 = token4("radius-circle");
  var adminStyles = {
    accountPage: {
      "admin__adminStyles.accountPage": "admin__adminStyles.accountPage",
      "backgroundColor-kWkggS": "x1ttc42c",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "x43irar",
      "minHeight-kAzted": "x1ov3xa9",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/admin.js:37"
    },
    accountMasthead: {
      "admin__adminStyles.accountMasthead": "admin__adminStyles.accountMasthead",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "x1e6nu8z",
      "borderBottomColor-kL6WhQ": "x262o2k",
      "borderBottomStyle-kfdmCh": "x1q0q8m5",
      "borderBottomWidth-kt9PQ7": "xso031l",
      "color-kMwMTN": "x1hwsu2i",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "x1c1vhfx",
      "gridTemplateColumns-kumcoG": "xfu4s1e",
      "minHeight-kAzted": "xt55aet",
      "padding-kmVPX3": "xxsrz4m",
      "@media (max-width: 680px)_gap-kabub6": "xz2f5js",
      "@media (max-width: 680px)_gridTemplateColumns-kmCKJZ": "x12d4l24",
      "@media (max-width: 680px)_padding-kHPQXn": "x1wxyd7s",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/admin.js:43"
    },
    accountBrand: {
      "admin__adminStyles.accountBrand": "admin__adminStyles.accountBrand",
      "alignItems-kGNEyG": "x1pha0wt",
      "color-kMwMTN": "x1heor9g",
      "display-k1xSpc": "x78zum5",
      "fontFamily-kMv6JI": "xt26sga",
      "gap-kOIVth": "x1j9xkj6",
      "textDecoration-kybGjl": "x1hl2dhg",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/admin.js:61"
    },
    accountStatusMark: {
      "admin__adminStyles.accountStatusMark": "admin__adminStyles.accountStatusMark",
      "borderColor-kVAM5u": "x85o8vo",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "x1heor9g",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "fontWeight-k63SB2": "x1xlr1w8",
      "letterSpacing-kb6lSQ": "x9pfba7",
      "padding-kmVPX3": "x8lhhth",
      "textTransform-kP9fke": "xtvhhri",
      "@media (max-width: 680px)_display-kt7eWV": "x1mspsdk",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/admin.js:69"
    },
    accountBackLink: {
      "admin__adminStyles.accountBackLink": "admin__adminStyles.accountBackLink",
      "alignItems-kGNEyG": "x6s0dn4",
      "color-kMwMTN": "x1heor9g",
      "display-k1xSpc": "x78zum5",
      "fontSize-kGuDYH": "xyeytgb",
      "gap-kOIVth": "x17d4w8g",
      "justifySelf-kFhvOy": "x1qab1bc",
      "textDecoration-kybGjl": "x1hl2dhg",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/admin.js:83"
    },
    accountCanvas: {
      "admin__adminStyles.accountCanvas": "admin__adminStyles.accountCanvas",
      "boxSizing-kB7OPa": "x9f619",
      "display-k1xSpc": "x78zum5",
      "justifyContent-kjj79g": "xl56j7k",
      "minHeight-kAzted": "x1fzvg6p",
      "padding-kmVPX3": "x1rqijio",
      "@media (max-width: 680px)_padding-kHPQXn": "x1a9o904",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/admin.js:92"
    },
    accountLedger: {
      "admin__adminStyles.accountLedger": "admin__adminStyles.accountLedger",
      "alignSelf-kSGwAc": "xqcrz7y",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x1yi43by",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "boxSizing-kB7OPa": "x9f619",
      "maxWidth-ks0D6T": "xapjn7j",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/admin.js:100"
    },
    accountHeading: {
      "admin__adminStyles.accountHeading": "admin__adminStyles.accountHeading",
      "borderBottomColor-kL6WhQ": "xu964pa",
      "borderBottomStyle-kfdmCh": "xxdu08m",
      "borderBottomWidth-kt9PQ7": "x2x41l1",
      "padding-kmVPX3": "x162fzfw",
      "@media (max-width: 680px)_padding-kHPQXn": "x1sjyxqk",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/admin.js:110"
    },
    accountTitle: {
      "admin__adminStyles.accountTitle": "admin__adminStyles.accountTitle",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "x1lgkstg",
      "fontWeight-k63SB2": "x1s688f",
      "letterSpacing-kb6lSQ": "x1w69ole",
      "lineHeight-kLWn49": "x1f41ap9",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/admin.js:117"
    },
    accountIntro: {
      "admin__adminStyles.accountIntro": "admin__adminStyles.accountIntro",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "xz46xeh",
      "lineHeight-kLWn49": "x1jjo3f5",
      "marginTop-keoZOQ": "x1anpbxc",
      "maxWidth-ks0D6T": "xiky8lt",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/admin.js:124"
    },
    adminLedger: {
      "admin__adminStyles.adminLedger": "admin__adminStyles.adminLedger",
      "maxWidth-ks0D6T": "x4gyc16",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/admin.js:131"
    },
    adminCanvas: {
      "admin__adminStyles.adminCanvas": "admin__adminStyles.adminCanvas",
      "paddingBottom-kGO01o": "x1m7pmia",
      "paddingTop-kLKAdn": "x9orja2",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/admin.js:134"
    },
    adminHeading: {
      "admin__adminStyles.adminHeading": "admin__adminStyles.adminHeading",
      "paddingBottom-kGO01o": "x1hhzuzn",
      "paddingTop-kLKAdn": "x1cnzs8",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/admin.js:138"
    },
    adminHeadingRow: {
      "admin__adminStyles.adminHeadingRow": "admin__adminStyles.adminHeadingRow",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "xaobbuh",
      "justifyContent-kjj79g": "x1qughib",
      "@media (max-width: 680px)_alignItems-kXLlor": "x1n1v5ay",
      "@media (max-width: 680px)_flexDirection-kQmE7C": "x1nhm2qt",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/admin.js:142"
    },
    adminTitle: {
      "admin__adminStyles.adminTitle": "admin__adminStyles.adminTitle",
      "fontSize-kGuDYH": "xkx51l1",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/admin.js:149"
    },
    adminSection: {
      "admin__adminStyles.adminSection": "admin__adminStyles.adminSection",
      "borderBottomColor-kL6WhQ": "x1ws6nkb",
      "borderBottomStyle-kfdmCh": "x1q0q8m5",
      "borderBottomWidth-kt9PQ7": "xso031l",
      "padding-kmVPX3": "xixf7gu",
      "@media (max-width: 680px)_padding-kHPQXn": "x13ryfj5",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/admin.js:152"
    },
    adminCreateLayout: {
      "admin__adminStyles.adminCreateLayout": "admin__adminStyles.adminCreateLayout",
      "alignItems-kGNEyG": "xpqajaz",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "x1rzw5jd",
      "gridTemplateColumns-kumcoG": "xr9o1b1",
      "@media (max-width: 760px)_alignItems-kbBer0": "x1yiwvkq",
      "@media (max-width: 760px)_gap-k1n0Kt": "x7x7q8u",
      "@media (max-width: 760px)_gridTemplateColumns-kL9Mnl": "x1guth9d",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/admin.js:159"
    },
    adminSectionLead: {
      "admin__adminStyles.adminSectionLead": "admin__adminStyles.adminSectionLead",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/admin.js:170"
    },
    adminCreateForm: {
      "admin__adminStyles.adminCreateForm": "admin__adminStyles.adminCreateForm",
      "alignItems-kGNEyG": "x1qjc9v5",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "x883omv",
      "gridTemplateColumns-kumcoG": "x1aa9btg",
      "minWidth-k7Eaqz": "xeuugli",
      "@media (max-width: 760px)_gridTemplateColumns-kL9Mnl": "x1guth9d",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/admin.js:173"
    },
    adminAccountsHeading: {
      "admin__adminStyles.adminAccountsHeading": "admin__adminStyles.adminAccountsHeading",
      "alignItems-kGNEyG": "xpqajaz",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x33pbmt",
      "justifyContent-kjj79g": "x1qughib",
      "@media (max-width: 680px)_alignItems-kXLlor": "xiavmr3",
      "@media (max-width: 680px)_flexDirection-kQmE7C": "x1nhm2qt",
      "@media (max-width: 680px)_gap-kabub6": "x1ofba9l",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/admin.js:183"
    },
    adminSearch: {
      "admin__adminStyles.adminSearch": "admin__adminStyles.adminSearch",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "flexShrink-kmuXW": "x2lah0s",
      "gap-kOIVth": "x1j9xkj6",
      "maxWidth-ks0D6T": "xxc7z9f",
      "width-kzqmXN": "xz84dc7",
      "@media (max-width: 680px)_maxWidth-kjKFuQ": "x6yqyv9",
      "@media (max-width: 680px)_width-kdU6so": "xosipr3",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/admin.js:194"
    },
    adminSearchLabel: {
      "admin__adminStyles.adminSearchLabel": "admin__adminStyles.adminSearchLabel",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "x18xktdw",
      "fontWeight-k63SB2": "x1xlr1w8",
      "letterSpacing-kb6lSQ": "x1dgsrnt",
      "textTransform-kP9fke": "xtvhhri",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/admin.js:206"
    },
    adminSearchField: {
      "admin__adminStyles.adminSearchField": "admin__adminStyles.adminSearchField",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "position-kVAEAm": "x1n2onr6",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/admin.js:213"
    },
    adminSearchInput: {
      "admin__adminStyles.adminSearchInput": "admin__adminStyles.adminSearchInput",
      "paddingLeft-kE3dHu": "x17v3rxn",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/admin.js:218"
    },
    adminSearchIcon: {
      "admin__adminStyles.adminSearchIcon": "admin__adminStyles.adminSearchIcon",
      "color-kMwMTN": "xo854b3",
      "left-kbCHJM": "x1c5ba64",
      "pointerEvents-kfzvcC": "x47corl",
      "position-kVAEAm": "x10l6tqk",
      "zIndex-kY2c9j": "x1vjfegm",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/admin.js:222"
    },
    adminResultsMeta: {
      "admin__adminStyles.adminResultsMeta": "admin__adminStyles.adminResultsMeta",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "marginTop-keoZOQ": "xhrpt6u",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/admin.js:229"
    },
    adminAccountList: {
      "admin__adminStyles.adminAccountList": "admin__adminStyles.adminAccountList",
      "borderTopColor-kLZC3w": "xi060kq",
      "borderTopStyle-kPef9Z": "x13fuv20",
      "borderTopWidth-kEafiO": "x178xt8z",
      "listStyle-kB88ic": "xe8uvvx",
      "margin-kogj98": "xliz465",
      "padding-kmVPX3": "x1717udv",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/admin.js:235"
    },
    adminAccountItem: {
      "admin__adminStyles.adminAccountItem": "admin__adminStyles.adminAccountItem",
      "borderBottomColor-kL6WhQ": "x1ws6nkb",
      "borderBottomStyle-kfdmCh": "x1q0q8m5",
      "borderBottomWidth-kt9PQ7": "xso031l",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/admin.js:243"
    },
    adminAccountDisclosure: {
      "admin__adminStyles.adminAccountDisclosure": "admin__adminStyles.adminAccountDisclosure",
      "backgroundColor-kWkggS": "xbfg7vj",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/admin.js:248"
    },
    adminAccountSummary: {
      "admin__adminStyles.adminAccountSummary": "admin__adminStyles.adminAccountSummary",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "xjbqb8w",
      "borderStyle-ksu8eU": "xng3xce",
      "color-kMwMTN": "xzam3hi",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "xrvj5dj",
      "fontFamily-kMv6JI": "xjb2p0i",
      "gap-kOIVth": "x1v2ro7d",
      "gridTemplateColumns-kumcoG": "x15mkkaz",
      "outline-kI3sdo": "xtyp3i9",
      "outlineOffset-kInvED": "x2ssjo2",
      "padding-kmVPX3": "x14zi5kn",
      "textAlign-k9WMMc": "xdpxx8g",
      "width-kzqmXN": "xh8yej3",
      "@media (max-width: 760px)_gridTemplateColumns-kL9Mnl": "xe1fdw4",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/admin.js:253"
    },
    adminAccountIcon: {
      "admin__adminStyles.adminAccountIcon": "admin__adminStyles.adminAccountIcon",
      "alignItems-kGNEyG": "x6s0dn4",
      "borderColor-kVAM5u": "x1yi43by",
      "borderRadius-kaIpWk": "x1rlkpou",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "x4j61rs",
      "display-k1xSpc": "x78zum5",
      "height-kZKoxP": "x1gnnpzl",
      "justifyContent-kjj79g": "xl56j7k",
      "width-kzqmXN": "x1849jeq",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/admin.js:272"
    },
    adminAccountIdentity: {
      "admin__adminStyles.adminAccountIdentity": "admin__adminStyles.adminAccountIdentity",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "fontSize-kGuDYH": "x1cup61c",
      "gap-kOIVth": "x1jnr06f",
      "minWidth-k7Eaqz": "xeuugli",
      "overflowWrap-kHjlTd": "xj0a0fe",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/admin.js:284"
    },
    adminAccountIdentityValue: {
      "admin__adminStyles.adminAccountIdentityValue": "admin__adminStyles.adminAccountIdentityValue",
      "overflow-kVQacm": "xb3r6kr",
      "textOverflow-kg5iWk": "xlyipyv",
      "whiteSpace-khDVqt": "xuxw1ft",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/admin.js:292"
    },
    adminStatusPill: {
      "admin__adminStyles.adminStatusPill": "admin__adminStyles.adminStatusPill",
      "borderRadius-kaIpWk": "xnazypp",
      "fontSize-kGuDYH": "x18xktdw",
      "fontWeight-k63SB2": "x1xlr1w8",
      "padding-kmVPX3": "x8lhhth",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/admin.js:297"
    },
    adminStatusPillActive: {
      "admin__adminStyles.adminStatusPillActive": "admin__adminStyles.adminStatusPillActive",
      "backgroundColor-kWkggS": "xu1mr6b",
      "color-kMwMTN": "xzam3hi",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/admin.js:303"
    },
    adminStatusPillDisabled: {
      "admin__adminStyles.adminStatusPillDisabled": "admin__adminStyles.adminStatusPillDisabled",
      "backgroundColor-kWkggS": "xdknhm1",
      "color-kMwMTN": "xhlxirx",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/admin.js:307"
    },
    adminRolePill: {
      "admin__adminStyles.adminRolePill": "admin__adminStyles.adminRolePill",
      "borderColor-kVAM5u": "x1yi43by",
      "borderRadius-kaIpWk": "xnazypp",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "x18xktdw",
      "fontWeight-k63SB2": "x19s9jnd",
      "padding-kmVPX3": "xdqdrvq",
      "@media (max-width: 760px)_display-kuvUPJ": "xy0uqqd",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/admin.js:311"
    },
    adminDisclosureAction: {
      "admin__adminStyles.adminDisclosureAction": "admin__adminStyles.adminDisclosureAction",
      "alignItems-kGNEyG": "x6s0dn4",
      "color-kMwMTN": "xzam3hi",
      "display-k1xSpc": "x78zum5",
      "fontSize-kGuDYH": "xyeytgb",
      "fontWeight-k63SB2": "x19s9jnd",
      "gap-kOIVth": "x1j9xkj6",
      "justifyContent-kjj79g": "x13a6bvl",
      "@media (max-width: 760px)_display-kuvUPJ": "xy0uqqd",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/admin.js:322"
    },
    adminAccountBody: {
      "admin__adminStyles.adminAccountBody": "admin__adminStyles.adminAccountBody",
      "backgroundColor-kWkggS": "xq0kyp4",
      "borderTopColor-kLZC3w": "xxxrwdy",
      "borderTopStyle-kPef9Z": "x13fuv20",
      "borderTopWidth-kEafiO": "x178xt8z",
      "padding-kmVPX3": "xcj0zvs",
      "@media (max-width: 680px)_padding-kHPQXn": "x1d083hj",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/admin.js:332"
    },
    adminAccountControls: {
      "admin__adminStyles.adminAccountControls": "admin__adminStyles.adminAccountControls",
      "alignItems-kGNEyG": "x7a106z",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x1665zp3",
      "justifyContent-kjj79g": "x1qughib",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/admin.js:340"
    },
    adminSubheading: {
      "admin__adminStyles.adminSubheading": "admin__adminStyles.adminSubheading",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "x19d36u7",
      "fontWeight-k63SB2": "x1s688f",
      "margin-kogj98": "x1ghz6dp",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/admin.js:346"
    },
    adminProviderList: {
      "admin__adminStyles.adminProviderList": "admin__adminStyles.adminProviderList",
      "borderTopColor-kLZC3w": "xxxrwdy",
      "borderTopStyle-kPef9Z": "x13fuv20",
      "borderTopWidth-kEafiO": "x178xt8z",
      "display-k1xSpc": "xrvj5dj",
      "gridTemplateColumns-kumcoG": "x185a7wo",
      "marginTop-keoZOQ": "xw7yly9",
      "@media (max-width: 900px)_gridTemplateColumns-kjdo94": "xyw5f",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/admin.js:352"
    },
    adminProviderRow: {
      "admin__adminStyles.adminProviderRow": "admin__adminStyles.adminProviderRow",
      "borderRightColor-k26BEO": "x1sft1f",
      "borderRightStyle-kSWEuD": "x32b0ac",
      "borderRightWidth-kWqL5O": "xs1s249",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "x15gj94b",
      "minWidth-k7Eaqz": "xeuugli",
      "padding-kmVPX3": "x1gnqi22",
      "@media (max-width: 900px)_borderBottomColor-kqhG3w": "xkrfti0",
      "@media (max-width: 900px)_borderBottomStyle-kba5nD": "x5ak7fg",
      "@media (max-width: 900px)_borderBottomWidth-kCq49K": "xwd3hym",
      "@media (max-width: 900px)_borderRightWidth-kcQRZL": "x1w3mbok",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/admin.js:363"
    },
    adminProviderIdentity: {
      "admin__adminStyles.adminProviderIdentity": "admin__adminStyles.adminProviderIdentity",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "fontSize-kGuDYH": "xyeytgb",
      "gap-kOIVth": "x1jnr06f",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/admin.js:379"
    },
    adminProviderActions: {
      "admin__adminStyles.adminProviderActions": "admin__adminStyles.adminProviderActions",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "x167g77z",
      "gridTemplateColumns-kumcoG": "x1o61qjw",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/admin.js:385"
    },
    adminProviderInput: {
      "admin__adminStyles.adminProviderInput": "admin__adminStyles.adminProviderInput",
      "gridColumn-kBCFzs": "x1osaytk",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/admin.js:392"
    },
    adminSearchEmpty: {
      "admin__adminStyles.adminSearchEmpty": "admin__adminStyles.adminSearchEmpty",
      "backgroundColor-kWkggS": "xq0kyp4",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "x1cup61c",
      "margin-kogj98": "xliz465",
      "padding-kmVPX3": "x1u6inbx",
      "textAlign-k9WMMc": "x2b8uid",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/admin.js:395"
    },
    adminAccountPrimaryActions: {
      "admin__adminStyles.adminAccountPrimaryActions": "admin__adminStyles.adminAccountPrimaryActions",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x883omv",
      "@media (max-width: 680px)_alignItems-kXLlor": "xiavmr3",
      "@media (max-width: 680px)_flexDirection-kQmE7C": "x1nhm2qt",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/admin.js:403"
    },
    adminViewThreadsLink: {
      "admin__adminStyles.adminViewThreadsLink": "admin__adminStyles.adminViewThreadsLink",
      "alignItems-kGNEyG": "x6s0dn4",
      "borderColor-kVAM5u": "x1kqwip6",
      "borderRadius-kaIpWk": "x1a8t66s",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xzam3hi",
      "display-k1xSpc": "x3nfvp2",
      "fontSize-kGuDYH": "xyeytgb",
      "fontWeight-k63SB2": "x1xlr1w8",
      "gap-kOIVth": "x1j9xkj6",
      "justifyContent-kjj79g": "xl56j7k",
      "minHeight-kAzted": "x1ba4aug",
      "padding-kmVPX3": "x1csxjeb",
      "textDecoration-kybGjl": "x1hl2dhg",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/admin.js:409"
    },
    adminThreadPage: {
      "admin__adminStyles.adminThreadPage": "admin__adminStyles.adminThreadPage",
      "backgroundColor-kWkggS": "x1ttc42c",
      "color-kMwMTN": "xzam3hi",
      "display-k1xSpc": "xrvj5dj",
      "gridTemplateRows-k9llMU": "x5kzhfm",
      "height-kZKoxP": "xtdtrs8",
      "minHeight-kAzted": "x2lwn1j",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/admin.js:425"
    },
    adminThreadMasthead: {
      "admin__adminStyles.adminThreadMasthead": "admin__adminStyles.adminThreadMasthead",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "x18hvapt",
      "color-kMwMTN": "x1hwsu2i",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "x1c1vhfx",
      "gridTemplateColumns-kumcoG": "xsu31va",
      "padding-kmVPX3": "xz3mz2r",
      "@media (max-width: 680px)_gap-kabub6": "xz2f5js",
      "@media (max-width: 680px)_gridTemplateColumns-kmCKJZ": "x10x9jp5",
      "@media (max-width: 680px)_padding-kHPQXn": "x1yqgm0i",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/admin.js:433"
    },
    adminThreadBack: {
      "admin__adminStyles.adminThreadBack": "admin__adminStyles.adminThreadBack",
      "alignItems-kGNEyG": "x6s0dn4",
      "color-kMwMTN": "x1heor9g",
      "display-k1xSpc": "x78zum5",
      "fontSize-kGuDYH": "x1cup61c",
      "gap-kOIVth": "x1j9xkj6",
      "textDecoration-kybGjl": "x1hl2dhg",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/admin.js:443"
    },
    adminThreadIdentity: {
      "admin__adminStyles.adminThreadIdentity": "admin__adminStyles.adminThreadIdentity",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "fontSize-kGuDYH": "xz46xeh",
      "gap-kOIVth": "x195vfkc",
      "minWidth-k7Eaqz": "xeuugli",
      "overflow-kVQacm": "xb3r6kr",
      "textAlign-k9WMMc": "x2b8uid",
      "textOverflow-kg5iWk": "xlyipyv",
      "whiteSpace-khDVqt": "xuxw1ft",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/admin.js:451"
    },
    adminThreadEyebrow: {
      "admin__adminStyles.adminThreadEyebrow": "admin__adminStyles.adminThreadEyebrow",
      "color-kMwMTN": "x1u679cr",
      "fontSize-kGuDYH": "x9b3uko",
      "letterSpacing-kb6lSQ": "x7447wj",
      "textTransform-kP9fke": "xtvhhri",
      "@media (max-width: 680px)_display-kt7eWV": "x1mspsdk",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/admin.js:463"
    },
    adminThreadReadOnly: {
      "admin__adminStyles.adminThreadReadOnly": "admin__adminStyles.adminThreadReadOnly",
      "borderColor-kVAM5u": "x1mtpn7i",
      "borderRadius-kaIpWk": "xnazypp",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "fontSize-kGuDYH": "x9b3uko",
      "fontWeight-k63SB2": "xuv8nkb",
      "justifySelf-kFhvOy": "x1qab1bc",
      "letterSpacing-kb6lSQ": "x1dor1uw",
      "padding-kmVPX3": "x8lhhth",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/admin.js:470"
    },
    adminThreadLayout: {
      "admin__adminStyles.adminThreadLayout": "admin__adminStyles.adminThreadLayout",
      "display-k1xSpc": "xrvj5dj",
      "gridTemplateColumns-kumcoG": "x27w4e9",
      "minHeight-kAzted": "x2lwn1j",
      "overflow-kVQacm": "xb3r6kr",
      "@media (max-width: 760px)_gridTemplateColumns-kL9Mnl": "x185wt85",
      "@media (max-width: 760px)_gridTemplateRows-kc3Ucw": "x12vx4ck",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/admin.js:481"
    },
    adminThreadRail: {
      "admin__adminStyles.adminThreadRail": "admin__adminStyles.adminThreadRail",
      "backgroundColor-kWkggS": "xq0kyp4",
      "borderRightColor-k26BEO": "x1v4kr91",
      "borderRightStyle-kSWEuD": "x32b0ac",
      "borderRightWidth-kWqL5O": "xs1s249",
      "minHeight-kAzted": "x2lwn1j",
      "overflow-kVQacm": "xb3r6kr",
      "@media (max-width: 760px)_borderBottomColor-kJiufJ": "x1e9fxzj",
      "@media (max-width: 760px)_borderBottomStyle-kgP8o1": "x45zcaj",
      "@media (max-width: 760px)_borderBottomWidth-kPhhfK": "xas92a0",
      "@media (max-width: 760px)_borderRightWidth-kYdkop": "xxazgbe",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/admin.js:491"
    },
    adminThreadWorkspace: {
      "admin__adminStyles.adminThreadWorkspace": "admin__adminStyles.adminThreadWorkspace",
      "backgroundColor-kWkggS": "xbfg7vj",
      "display-k1xSpc": "xrvj5dj",
      "gridTemplateRows-k9llMU": "xxq7klm",
      "minHeight-kAzted": "x2lwn1j",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/admin.js:505"
    },
    adminThreadSheetHeader: {
      "admin__adminStyles.adminThreadSheetHeader": "admin__adminStyles.adminThreadSheetHeader",
      "alignItems-kGNEyG": "x1pha0wt",
      "borderBottomColor-kL6WhQ": "x1ws6nkb",
      "borderBottomStyle-kfdmCh": "x1q0q8m5",
      "borderBottomWidth-kt9PQ7": "xso031l",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x1af02g3",
      "justifyContent-kjj79g": "x1qughib",
      "padding-kmVPX3": "xqb5aye",
      "@media (max-width: 680px)_alignItems-kXLlor": "x1n1v5ay",
      "@media (max-width: 680px)_flexDirection-kQmE7C": "x1nhm2qt",
      "@media (max-width: 680px)_padding-kHPQXn": "x10d81ip",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/admin.js:512"
    },
    adminThreadSheetTitle: {
      "admin__adminStyles.adminThreadSheetTitle": "admin__adminStyles.adminThreadSheetTitle",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "xosj86m",
      "margin-kogj98": "x1ghz6dp",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/admin.js:523"
    },
    adminThreadSheetSubtitle: {
      "admin__adminStyles.adminThreadSheetSubtitle": "admin__adminStyles.adminThreadSheetSubtitle",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "x18xktdw",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/admin.js:528"
    },
    adminThreadConversation: {
      "admin__adminStyles.adminThreadConversation": "admin__adminStyles.adminThreadConversation",
      "display-k1xSpc": "xjp7ctv",
      "minHeight-kAzted": "x2lwn1j",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/admin.js:532"
    },
    adminThreadCentered: {
      "admin__adminStyles.adminThreadCentered": "admin__adminStyles.adminThreadCentered",
      "alignItems-kGNEyG": "x6s0dn4",
      "color-kMwMTN": "xo854b3",
      "display-k1xSpc": "x78zum5",
      "justifyContent-kjj79g": "xl56j7k",
      "minHeight-kAzted": "x2lwn1j",
      "padding-kmVPX3": "x15fnm84",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/admin.js:536"
    },
    adminThreadFooter: {
      "admin__adminStyles.adminThreadFooter": "admin__adminStyles.adminThreadFooter",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "x1ttc42c",
      "borderTopColor-kLZC3w": "xxxrwdy",
      "borderTopStyle-kPef9Z": "x13fuv20",
      "borderTopWidth-kEafiO": "x178xt8z",
      "color-kMwMTN": "xo854b3",
      "display-k1xSpc": "x78zum5",
      "fontSize-kGuDYH": "x18xktdw",
      "gap-kOIVth": "x1j9xkj6",
      "justifyContent-kjj79g": "xl56j7k",
      "padding-kmVPX3": "x1jgyy6p",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/admin.js:544"
    },
    adminThreadIndexFilters: {
      "admin__adminStyles.adminThreadIndexFilters": "admin__adminStyles.adminThreadIndexFilters",
      "backgroundColor-kWkggS": "xq0kyp4",
      "borderBottomColor-kL6WhQ": "x1ws6nkb",
      "borderBottomStyle-kfdmCh": "x1q0q8m5",
      "borderBottomWidth-kt9PQ7": "xso031l",
      "borderTopColor-kLZC3w": "xxxrwdy",
      "borderTopStyle-kPef9Z": "x13fuv20",
      "borderTopWidth-kEafiO": "x178xt8z",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "x1af02g3",
      "gridTemplateColumns-kumcoG": "xb5vrvb",
      "padding-kmVPX3": "x1yhy31z",
      "@media (max-width: 1100px)_gridTemplateColumns-kKrfhn": "x1kdochn",
      "@media (max-width: 680px)_gridTemplateColumns-kmCKJZ": "x2s4wb2",
      "@media (max-width: 680px)_padding-kHPQXn": "xl3jt3e",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/admin.js:557"
    },
    adminThreadIndexField: {
      "admin__adminStyles.adminThreadIndexField": "admin__adminStyles.adminThreadIndexField",
      "color-kMwMTN": "xo854b3",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "fontSize-kGuDYH": "x18xktdw",
      "fontWeight-k63SB2": "x1xlr1w8",
      "gap-kOIVth": "x17d4w8g",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/admin.js:572"
    },
    adminThreadIndexFilterActions: {
      "admin__adminStyles.adminThreadIndexFilterActions": "admin__adminStyles.adminThreadIndexFilterActions",
      "alignItems-kGNEyG": "xpqajaz",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x167g77z",
      "gridColumn-kBCFzs": "x1osaytk",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/admin.js:581"
    },
    adminThreadIndexState: {
      "admin__adminStyles.adminThreadIndexState": "admin__adminStyles.adminThreadIndexState",
      "alignItems-kGNEyG": "x6s0dn4",
      "color-kMwMTN": "xo854b3",
      "display-k1xSpc": "x78zum5",
      "flex-kUk6DE": "x98rzlu",
      "justifyContent-kjj79g": "xl56j7k",
      "minHeight-kAzted": "x1xaied3",
      "padding-kmVPX3": "xhdshsa",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/admin.js:587"
    },
    adminThreadIndexTableWrap: {
      "admin__adminStyles.adminThreadIndexTableWrap": "admin__adminStyles.adminThreadIndexTableWrap",
      "overflowX-kXHlph": "xw2csxc",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/admin.js:596"
    },
    adminThreadIndexTable: {
      "admin__adminStyles.adminThreadIndexTable": "admin__adminStyles.adminThreadIndexTable",
      "borderCollapse-kLvRdT": "x1mwwwfo",
      "fontSize-kGuDYH": "x1cup61c",
      "minWidth-k7Eaqz": "x1h6rjhl",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/admin.js:599"
    },
    adminThreadIndexTableHeader: {
      "admin__adminStyles.adminThreadIndexTableHeader": "admin__adminStyles.adminThreadIndexTableHeader",
      "backgroundColor-kWkggS": "x1ttc42c",
      "borderBottomColor-kL6WhQ": "xu964pa",
      "borderBottomStyle-kfdmCh": "x1q0q8m5",
      "borderBottomWidth-kt9PQ7": "xso031l",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "x18xktdw",
      "letterSpacing-kb6lSQ": "x2ujxvm",
      "padding-kmVPX3": "xi0fwqg",
      "textAlign-k9WMMc": "xdpxx8g",
      "textTransform-kP9fke": "xtvhhri",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/admin.js:605"
    },
    adminThreadIndexTableCell: {
      "admin__adminStyles.adminThreadIndexTableCell": "admin__adminStyles.adminThreadIndexTableCell",
      "borderBottomColor-kL6WhQ": "x1ws6nkb",
      "borderBottomStyle-kfdmCh": "x1q0q8m5",
      "borderBottomWidth-kt9PQ7": "xso031l",
      "padding-kmVPX3": "x1o2bzib",
      "verticalAlign-kXLuUW": "xxymvpz",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/admin.js:617"
    },
    adminThreadIndexThreadLink: {
      "admin__adminStyles.adminThreadIndexThreadLink": "admin__adminStyles.adminThreadIndexThreadLink",
      "color-kMwMTN": "xzam3hi",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "x1jnr06f",
      "maxWidth-ks0D6T": "x1lr1uin",
      "textDecoration-kybGjl": "x1hl2dhg",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/admin.js:624"
    },
    adminThreadIndexAccount: {
      "admin__adminStyles.adminThreadIndexAccount": "admin__adminStyles.adminThreadIndexAccount",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "x1jnr06f",
      "maxWidth-ks0D6T": "x16em4ew",
      "overflowWrap-kHjlTd": "xj0a0fe",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/admin.js:632"
    },
    adminThreadIndexPagination: {
      "admin__adminStyles.adminThreadIndexPagination": "admin__adminStyles.adminThreadIndexPagination",
      "alignItems-kGNEyG": "x6s0dn4",
      "color-kMwMTN": "xo854b3",
      "display-k1xSpc": "x78zum5",
      "fontSize-kGuDYH": "x18xktdw",
      "gap-kOIVth": "x1af02g3",
      "justifyContent-kjj79g": "x13a6bvl",
      "padding-kmVPX3": "x1kw0jey",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/admin.js:639"
    },
    adminThreadIndexTags: {
      "admin__adminStyles.adminThreadIndexTags": "admin__adminStyles.adminThreadIndexTags",
      "display-k1xSpc": "x78zum5",
      "flexWrap-kwnvtZ": "x1a02dak",
      "gap-kOIVth": "x1jnr06f",
      "marginTop-keoZOQ": "x1ok221b",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/admin.js:648"
    },
    adminThreadIndexTag: {
      "admin__adminStyles.adminThreadIndexTag": "admin__adminStyles.adminThreadIndexTag",
      "backgroundColor-kWkggS": "x1ttc42c",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "x9b3uko",
      "padding-kmVPX3": "x12ox6j3",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/admin.js:654"
    },
    adminThreadIndexTagFilters: {
      "admin__adminStyles.adminThreadIndexTagFilters": "admin__adminStyles.adminThreadIndexTagFilters",
      "display-k1xSpc": "x78zum5",
      "flexWrap-kwnvtZ": "x1a02dak",
      "gap-kOIVth": "x1nejdyq",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/admin.js:664"
    },
    adminThreadIndexTagFilter: {
      "admin__adminStyles.adminThreadIndexTagFilter": "admin__adminStyles.adminThreadIndexTagFilter",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xo854b3",
      "cursor-kkrTdU": "x1ypdohk",
      "fontFamily-kMv6JI": "xjb2p0i",
      "fontSize-kGuDYH": "x9b3uko",
      "padding-kmVPX3": "x10ed91l",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/admin.js:669"
    },
    adminThreadIndexTagFilterSelected: {
      "admin__adminStyles.adminThreadIndexTagFilterSelected": "admin__adminStyles.adminThreadIndexTagFilterSelected",
      "backgroundColor-kWkggS": "x1ahhr0g",
      "borderColor-kVAM5u": "x1kqwip6",
      "color-kMwMTN": "x4j61rs",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/admin.js:681"
    },
    adminThreadIndexTagOwner: {
      "admin__adminStyles.adminThreadIndexTagOwner": "admin__adminStyles.adminThreadIndexTagOwner",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "x9b3uko",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/admin.js:686"
    },
    adminLabelSection: {
      "admin__adminStyles.adminLabelSection": "admin__adminStyles.adminLabelSection",
      "alignItems-kGNEyG": "xpqajaz",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "x1665zp3",
      "gridTemplateColumns-kumcoG": "xnu81ud",
      "marginBottom-k1K539": "xieb3on",
      "@media (max-width: 680px)_alignItems-kXLlor": "xiavmr3",
      "@media (max-width: 680px)_gap-kabub6": "xtgzqqb",
      "@media (max-width: 680px)_gridTemplateColumns-kmCKJZ": "x2s4wb2",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/admin.js:690"
    },
    adminLabelActions: {
      "admin__adminStyles.adminLabelActions": "admin__adminStyles.adminLabelActions",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "x883omv",
      "gridTemplateColumns-kumcoG": "xxfwaov",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/admin.js:702"
    },
    adminAccountControlsSeparated: {
      "admin__adminStyles.adminAccountControlsSeparated": "admin__adminStyles.adminAccountControlsSeparated",
      "borderTopColor-kLZC3w": "xxxrwdy",
      "borderTopStyle-kPef9Z": "x13fuv20",
      "borderTopWidth-kEafiO": "x178xt8z",
      "paddingTop-kLKAdn": "x1cnzs8",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/admin.js:708"
    }
  };

  // components/my-agent-classic-ui/stylex/shell.js
  var token5 = (name) => `var(--web-ui-${name})`;
  var ink5 = token5("color-text");
  var mutedInk5 = token5("color-text-muted");
  var paper5 = token5("color-surface-muted");
  var paperRaised5 = token5("color-surface");
  var paperMuted4 = token5("color-canvas");
  var surfaceSubtle2 = token5("color-surface-subtle");
  var rule5 = token5("color-border");
  var ruleStrong5 = token5("color-border-strong");
  var green5 = token5("color-accent");
  var greenHover = token5("color-accent-hover");
  var greenContrast3 = token5("color-accent-contrast");
  var greenWash4 = token5("color-accent-muted");
  var amber2 = token5("color-warning");
  var amberWash2 = token5("color-warning-muted");
  var red4 = token5("color-danger");
  var redWash3 = token5("color-danger-muted");
  var cloth2 = token5("color-surface-inverse");
  var inverseInk2 = token5("color-text-inverse");
  var overlay3 = token5("color-overlay");
  var blueInk2 = token5("color-info");
  var blueWash2 = token5("color-info-muted");
  var violetInk2 = token5("color-review");
  var violetWash2 = token5("color-review-muted");
  var sans4 = token5("font-family-sans");
  var display5 = token5("font-family-display");
  var mono4 = token5("font-family-mono");
  var typeMicro3 = token5("type-micro-size");
  var typeCaption4 = token5("type-caption-size");
  var typeLabel5 = token5("type-label-size");
  var typeBodySmall5 = token5("type-body-small-size");
  var typeHeadingSmall2 = token5("type-heading-small-size");
  var typeHeading3 = token5("type-heading-size");
  var radiusControl4 = token5("radius-control");
  var radiusPill4 = token5("radius-pill");
  var radiusCircle3 = token5("radius-circle");
  var elevationMenu3 = token5("elevation-menu");
  var elevationPanel = token5("elevation-panel");
  var elevationDialog2 = token5("elevation-dialog");
  var shellStyles = {
    appRoot: {
      "shell__shellStyles.appRoot": "shell__shellStyles.appRoot",
      "--agent-chat-surface": "x8upa4g",
      "--agent-chat-surface-muted": "xp4a3c0",
      "--agent-chat-surface-subtle": "x19rcizg",
      "--agent-chat-surface-inverse": "x1mqc4h8",
      "--agent-chat-text": "x11lju9d",
      "--agent-chat-text-muted": "x14b8o19",
      "--agent-chat-text-inverse": "x1fe90qi",
      "--agent-chat-bg": "x1e3db2m",
      "--agent-chat-fg": "x1cloh3g",
      "--agent-chat-muted": "xu6sdbt",
      "--agent-chat-border": "x1vezb3s",
      "--agent-chat-border-strong": "x139vtra",
      "--agent-chat-soft": "xas6jzm",
      "--agent-chat-accent": "xroimg6",
      "--agent-chat-accent-hover": "xo8tr68",
      "--agent-chat-accent-contrast": "x1ovf2xq",
      "--agent-chat-accent-muted": "xynilqd",
      "--agent-chat-danger": "xy73utq",
      "--agent-chat-danger-muted": "x15t71b1",
      "--agent-chat-success": "x1q1xnqg",
      "--agent-chat-success-muted": "x1sgit7m",
      "--agent-chat-warning": "xis01yg",
      "--agent-chat-warning-muted": "x2x7soz",
      "--agent-chat-info": "xkkzkin",
      "--agent-chat-info-muted": "x1by3rwn",
      "--agent-chat-review": "xt189mk",
      "--agent-chat-review-muted": "xxulot4",
      "--agent-chat-overlay": "xz8lner",
      "--agent-chat-elevation-menu": "xm6a9a4",
      "--agent-chat-elevation-panel": "xd14qpa",
      "--agent-chat-elevation-dialog": "xssgl9y",
      "backgroundColor-kWkggS": "x1ttc42c",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "x43irar",
      "height-kZKoxP": "xtdtrs8",
      "overflow-kVQacm": "xb3r6kr",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:46"
    },
    appRootEmbedded: {
      "shell__shellStyles.appRootEmbedded": "shell__shellStyles.appRootEmbedded",
      "height-kZKoxP": "x5yr21d",
      "minHeight-kAzted": "x2lwn1j",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:84"
    },
    frame: {
      "shell__shellStyles.frame": "shell__shellStyles.frame",
      "boxSizing-kB7OPa": "x9f619",
      "height-kZKoxP": "x5yr21d",
      "padding-kmVPX3": "x1dypa6k",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:88"
    },
    frameEmbedded: {
      "shell__shellStyles.frameEmbedded": "shell__shellStyles.frameEmbedded",
      "padding-kmVPX3": "x1717udv",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:93"
    },
    ledger: {
      "shell__shellStyles.ledger": "shell__shellStyles.ledger",
      "backgroundColor-kWkggS": "xq0kyp4",
      "borderColor-kVAM5u": "x1yi43by",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "display-k1xSpc": "xrvj5dj",
      "gridTemplateColumns-kumcoG": "x27w4e9",
      "height-kZKoxP": "x5yr21d",
      "minHeight-kAzted": "x2lwn1j",
      "overflow-kVQacm": "xb3r6kr",
      "position-kVAEAm": "x1n2onr6",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:96"
    },
    railResizeHandle: {
      "shell__shellStyles.railResizeHandle": "shell__shellStyles.railResizeHandle",
      "backgroundColor-kWkggS": "xjbqb8w xfwnd69 x6p8pi0",
      "borderStyle-ksu8eU": "xng3xce",
      "bottom-krVfgx": "x1ey2m1c",
      "cursor-kkrTdU": "xicojor",
      "left-kbCHJM": "x12045pp",
      "marginLeft-koQZXg": "x11yfylt",
      "outline-kI3sdo": "xtyp3i9",
      "outlineOffset-kInvED": "x1g40iwv",
      "padding-kmVPX3": "x1717udv",
      "position-kVAEAm": "x10l6tqk",
      "top-k87sOh": "x13vifvy",
      "touchAction-kFalU9": "x5ve5x3",
      "width-kzqmXN": "x1wc42o8",
      "zIndex-kY2c9j": "xzkaem6",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:108"
    },
    threadIndex: {
      "shell__shellStyles.threadIndex": "shell__shellStyles.threadIndex",
      "backgroundColor-kWkggS": "x1ttc42c",
      "borderRightColor-k26BEO": "x1v4kr91",
      "borderRightStyle-kSWEuD": "x32b0ac",
      "borderRightWidth-kWqL5O": "xs1s249",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "minHeight-kAzted": "x2lwn1j",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:128"
    },
    accountNav: {
      "shell__shellStyles.accountNav": "shell__shellStyles.accountNav",
      "borderTopColor-kLZC3w": "xi060kq",
      "borderTopStyle-kPef9Z": "x10xmss8",
      "borderTopWidth-kEafiO": "xmn4e3e",
      "flex-kUk6DE": "x3psx0u",
      "padding-kmVPX3": "xe8ttls",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:137"
    },
    accountNavLink: {
      "shell__shellStyles.accountNavLink": "shell__shellStyles.accountNavLink",
      "alignItems-kGNEyG": "x6s0dn4",
      "color-kMwMTN": "xzam3hi",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "xmmi0ta",
      "gridTemplateColumns-kumcoG": "xhmi0zq",
      "padding-kmVPX3": "xvooe5z",
      "textDecoration-kybGjl": "x1hl2dhg",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:144"
    },
    accountNavLinkMobile: {
      "shell__shellStyles.accountNavLinkMobile": "shell__shellStyles.accountNavLinkMobile",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "padding-kmVPX3": "x7z7khe",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:153"
    },
    accountNavMark: {
      "shell__shellStyles.accountNavMark": "shell__shellStyles.accountNavMark",
      "alignItems-kGNEyG": "x6s0dn4",
      "borderColor-kVAM5u": "x1yi43by",
      "borderRadius-kaIpWk": "x1rlkpou",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xo854b3",
      "display-k1xSpc": "x78zum5",
      "height-kZKoxP": "xd7y6wv",
      "justifyContent-kjj79g": "xl56j7k",
      "width-kzqmXN": "x23j0i4",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:161"
    },
    accountNavCopy: {
      "shell__shellStyles.accountNavCopy": "shell__shellStyles.accountNavCopy",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "fontSize-kGuDYH": "xyeytgb",
      "gap-kOIVth": "x195vfkc",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:173"
    },
    fieldLegend: {
      "shell__shellStyles.fieldLegend": "shell__shellStyles.fieldLegend",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "fontWeight-k63SB2": "x1xlr1w8",
      "letterSpacing-kb6lSQ": "x9pfba7",
      "marginBottom-k1K539": "xwoyzhm",
      "padding-kmVPX3": "x1717udv",
      "textTransform-kP9fke": "xtvhhri",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:179"
    },
    fieldHint: {
      "shell__shellStyles.fieldHint": "shell__shellStyles.fieldHint",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "x43irar",
      "fontSize-kGuDYH": "x18xktdw",
      "lineHeight-kLWn49": "xy07zmh",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:190"
    },
    effortField: {
      "shell__shellStyles.effortField": "shell__shellStyles.effortField",
      "borderStyle-ksu8eU": "xng3xce",
      "margin-kogj98": "x1ghz6dp",
      "minWidth-k7Eaqz": "xeuugli",
      "padding-kmVPX3": "x1717udv",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:196"
    },
    effortOptions: {
      "shell__shellStyles.effortOptions": "shell__shellStyles.effortOptions",
      "backgroundColor-kWkggS": "xq0kyp4",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "display-k1xSpc": "x78zum5",
      "flexWrap-kwnvtZ": "x1a02dak",
      "gap-kOIVth": "x1ed6fcf",
      "padding-kmVPX3": "x9ms5i6",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:202"
    },
    effortOption: {
      "shell__shellStyles.effortOption": "shell__shellStyles.effortOption",
      "flex-kUk6DE": "x5mp9sv",
      "whiteSpace-khDVqt": "xuxw1ft",
      "backgroundColor-kWkggS": "xjbqb8w x1xbp5r9",
      "borderColor-kVAM5u": "x9r1u3d",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xo854b3",
      "cursor-kkrTdU": "x1ypdohk",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "xyeytgb",
      "minHeight-kAzted": "x1rz828m",
      "outline-kI3sdo": "xtyp3i9",
      "outlineOffset-kInvED": "x1g40iwv",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:213"
    },
    effortOptionSelected: {
      "shell__shellStyles.effortOptionSelected": "shell__shellStyles.effortOptionSelected",
      "backgroundColor-kWkggS": "x1ahhr0g",
      "borderColor-kVAM5u": "x1kqwip6",
      "color-kMwMTN": "x4j61rs",
      "fontWeight-k63SB2": "x1xlr1w8",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:229"
    },
    iconButton: {
      "shell__shellStyles.iconButton": "shell__shellStyles.iconButton",
      "alignItems-kGNEyG": "x6s0dn4",
      "appearance-kysU6D": "xjyslct",
      "backgroundColor-kWkggS": "xjbqb8w x1ylul73",
      "borderColor-kVAM5u": "x9r1u3d x16znfdb",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xo854b3 x1f0c75h",
      "cursor-kkrTdU": "x1ypdohk x1s07b3s",
      "display-k1xSpc": "x3nfvp2",
      "height-kZKoxP": "x90ne7k",
      "justifyContent-kjj79g": "xl56j7k",
      "opacity-kSiTet": "x185tz0s",
      "outline-kI3sdo": "xfqlk9i",
      "outlineOffset-kInvED": "x1y3gkto",
      "padding-kmVPX3": "x1717udv",
      "width-kzqmXN": "x1691je0",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:235"
    },
    iconButtonHover: {
      "shell__shellStyles.iconButtonHover": "shell__shellStyles.iconButtonHover",
      "backgroundColor-kWkggS": "x1xbp5r9",
      "borderColor-kVAM5u": "x16znfdb",
      "color-kMwMTN": "x1f0c75h",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:254"
    },
    workspace: {
      "shell__shellStyles.workspace": "shell__shellStyles.workspace",
      "display-k1xSpc": "xrvj5dj",
      "gridTemplateColumns-kumcoG": "x1mkdm3x",
      "minHeight-kAzted": "x2lwn1j",
      "minWidth-k7Eaqz": "xeuugli",
      "position-kVAEAm": "x1n2onr6",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:259"
    },
    workspaceDrawerOpen: {
      "shell__shellStyles.workspaceDrawerOpen": "shell__shellStyles.workspaceDrawerOpen",
      "gridTemplateColumns-kumcoG": "x871eh",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:266"
    },
    chatSheet: {
      "shell__shellStyles.chatSheet": "shell__shellStyles.chatSheet",
      "backgroundColor-kWkggS": "xbfg7vj",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "minHeight-kAzted": "x2lwn1j",
      "minWidth-k7Eaqz": "xeuugli",
      "overflow-kVQacm": "xb3r6kr",
      "position-kVAEAm": "x1n2onr6",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:269"
    },
    sheetMasthead: {
      "shell__shellStyles.sheetMasthead": "shell__shellStyles.sheetMasthead",
      "alignItems-kGNEyG": "x1cy8zhl",
      "borderBottomColor-kL6WhQ": "xu964pa",
      "borderBottomStyle-kfdmCh": "xxdu08m",
      "borderBottomWidth-kt9PQ7": "x2x41l1",
      "display-k1xSpc": "x78zum5",
      "justifyContent-kjj79g": "x1qughib",
      "minHeight-kAzted": "xmku9ua",
      "padding-kmVPX3": "x1itair6",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:278"
    },
    learningMastheadActions: {
      "shell__shellStyles.learningMastheadActions": "shell__shellStyles.learningMastheadActions",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "flex-kUk6DE": "x3psx0u",
      "gap-kOIVth": "x883omv",
      "marginLeft-koQZXg": "xcco8mr",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:288"
    },
    chatBody: {
      "shell__shellStyles.chatBody": "shell__shellStyles.chatBody",
      "display-k1xSpc": "x78zum5",
      "flex-kUk6DE": "x98rzlu",
      "flexDirection-kXwgrk": "xdt5ytf",
      "minHeight-kAzted": "x2lwn1j",
      "overflow-kVQacm": "xb3r6kr",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:295"
    },
    chatBodyLearningWaiting: {
      "shell__shellStyles.chatBodyLearningWaiting": "shell__shellStyles.chatBodyLearningWaiting",
      "overflow-kVQacm": "xb3r6kr",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:302"
    },
    chatBodyLearningCollapsed: {
      "shell__shellStyles.chatBodyLearningCollapsed": "shell__shellStyles.chatBodyLearningCollapsed",
      "overflow-kVQacm": "xb3r6kr",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:305"
    },
    runningStatus: {
      "shell__shellStyles.runningStatus": "shell__shellStyles.runningStatus",
      "backgroundColor-kWkggS": "x1ahhr0g",
      "borderBottomColor-kL6WhQ": "x1ws6nkb",
      "borderBottomStyle-kfdmCh": "x1q0q8m5",
      "borderBottomWidth-kt9PQ7": "xso031l",
      "color-kMwMTN": "x4j61rs",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "xyeytgb",
      "fontWeight-k63SB2": "x1xlr1w8",
      "letterSpacing-kb6lSQ": "x9pfba7",
      "padding-kmVPX3": "x16lpjog",
      "textTransform-kP9fke": "xtvhhri",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:308"
    },
    runningStatusWaiting: {
      "shell__shellStyles.runningStatusWaiting": "shell__shellStyles.runningStatusWaiting",
      "backgroundColor-kWkggS": "xzur3x9",
      "color-kMwMTN": "x15u823f",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:321"
    },
    conversation: {
      "shell__shellStyles.conversation": "shell__shellStyles.conversation",
      "display-k1xSpc": "x78zum5",
      "flex-kUk6DE": "x98rzlu",
      "flexDirection-kXwgrk": "xdt5ytf",
      "minHeight-kAzted": "x2lwn1j",
      "overflow-kVQacm": "xb3r6kr",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:325"
    },
    conversationLearningWaiting: {
      "shell__shellStyles.conversationLearningWaiting": "shell__shellStyles.conversationLearningWaiting",
      "flex-kUk6DE": "x1cqoux5",
      "maxHeight-kskxy": "x7ab17h",
      "minHeight-kAzted": "x1edz59j",
      "@media (max-width: 620px)_minHeight-kYIKP1": "xx9fb44",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:332"
    },
    conversationLearningCollapsed: {
      "shell__shellStyles.conversationLearningCollapsed": "shell__shellStyles.conversationLearningCollapsed",
      "flex-kUk6DE": "x1cqoux5",
      "maxHeight-kskxy": "x7ab17h",
      "minHeight-kAzted": "x2lwn1j",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:340"
    },
    learningQuestionDock: {
      "shell__shellStyles.learningQuestionDock": "shell__shellStyles.learningQuestionDock",
      "borderTopColor-kLZC3w": "xi060kq",
      "borderTopStyle-kPef9Z": "x13fuv20",
      "borderTopWidth-kEafiO": "x178xt8z",
      "flex-kUk6DE": "xkz0k9k",
      "maxHeight-kskxy": "xlgbqdg",
      "minHeight-kAzted": "x2lwn1j",
      "overscrollBehavior-kZeWKH": "xish69e",
      "overflowX-kXHlph": "x6ikm8r",
      "overflowY-kORKVm": "x1odjw0f",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:345"
    },
    learningQuestionDockCollapsed: {
      "shell__shellStyles.learningQuestionDockCollapsed": "shell__shellStyles.learningQuestionDockCollapsed",
      "flex-kUk6DE": "x1l1gtpp",
      "maxHeight-kskxy": "xkgu5aw",
      "minHeight-kAzted": "x7ywyr2",
      "overflow-kVQacm": "xb3r6kr",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:356"
    },
    detailsTab: {
      "shell__shellStyles.detailsTab": "shell__shellStyles.detailsTab",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "x1ttc42c",
      "borderLeftColor-kaZRDh": "x1hc7a2l",
      "borderLeftStyle-k4WBpm": "x19ypqd9",
      "borderLeftWidth-kZ1KPB": "xe0pwq",
      "color-kMwMTN": "xo854b3",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "x883omv",
      "justifyContent-kjj79g": "x1nhvcw1",
      "paddingTop-kLKAdn": "xyamay9",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:362"
    },
    verticalLabel: {
      "shell__shellStyles.verticalLabel": "shell__shellStyles.verticalLabel",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "fontWeight-k63SB2": "x1xlr1w8",
      "letterSpacing-kb6lSQ": "x7447wj",
      "textOrientation-kcEaeG": "xkl006f",
      "textTransform-kP9fke": "xtvhhri",
      "writingMode-kW8zPn": "x98t3bc",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:376"
    },
    detailsDrawer: {
      "shell__shellStyles.detailsDrawer": "shell__shellStyles.detailsDrawer",
      "backgroundColor-kWkggS": "xq0kyp4",
      "borderLeftColor-kaZRDh": "x1hc7a2l",
      "borderLeftStyle-k4WBpm": "x19ypqd9",
      "borderLeftWidth-kZ1KPB": "xe0pwq",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "minHeight-kAzted": "x2lwn1j",
      "overflow-kVQacm": "xb3r6kr",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:385"
    },
    mobileAppRoot: {
      "shell__shellStyles.mobileAppRoot": "shell__shellStyles.mobileAppRoot",
      "backgroundColor-kWkggS": "x1ttc42c",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "x43irar",
      "height-kZKoxP": "xtdtrs8",
      "minHeight-kAzted": "x1ov3xa9",
      "overflow-kVQacm": "xb3r6kr",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:395"
    },
    mobileAppRootEmbedded: {
      "shell__shellStyles.mobileAppRootEmbedded": "shell__shellStyles.mobileAppRootEmbedded",
      "height-kZKoxP": "x5yr21d",
      "minHeight-kAzted": "x2lwn1j",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:403"
    },
    mobileMain: {
      "shell__shellStyles.mobileMain": "shell__shellStyles.mobileMain",
      "height-kZKoxP": "x5yr21d",
      "minHeight-kAzted": "x2lwn1j",
      "overflowY-kORKVm": "x1odjw0f",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:407"
    },
    mobileListPage: {
      "shell__shellStyles.mobileListPage": "shell__shellStyles.mobileListPage",
      "boxSizing-kB7OPa": "x9f619",
      "minHeight-kAzted": "x1us19tq",
      "padding-kmVPX3": "x1w5jbol",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:412"
    },
    mobileKicker: {
      "shell__shellStyles.mobileKicker": "shell__shellStyles.mobileKicker",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "fontWeight-k63SB2": "xuv8nkb",
      "letterSpacing-kb6lSQ": "x1labic3",
      "textTransform-kP9fke": "xtvhhri",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:417"
    },
    mobileChat: {
      "shell__shellStyles.mobileChat": "shell__shellStyles.mobileChat",
      "backgroundColor-kWkggS": "xbfg7vj",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "height-kZKoxP": "x5yr21d",
      "minHeight-kAzted": "x2lwn1j",
      "overflow-kVQacm": "xb3r6kr",
      "position-kVAEAm": "x1n2onr6",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:425"
    },
    mobileTopbar: {
      "shell__shellStyles.mobileTopbar": "shell__shellStyles.mobileTopbar",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "xq0kyp4",
      "borderBottomColor-kL6WhQ": "xu964pa",
      "borderBottomStyle-kfdmCh": "xxdu08m",
      "borderBottomWidth-kt9PQ7": "x2x41l1",
      "display-k1xSpc": "x78zum5",
      "flex-kUk6DE": "x3psx0u",
      "gap-kOIVth": "xmmi0ta",
      "padding-kmVPX3": "xff4jc2",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:434"
    },
    mobileIconButton: {
      "shell__shellStyles.mobileIconButton": "shell__shellStyles.mobileIconButton",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "xfyv0b1",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xzam3hi",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x3nfvp2",
      "flex-kUk6DE": "x3psx0u",
      "height-kZKoxP": "x90ne7k",
      "justifyContent-kjj79g": "xl56j7k",
      "opacity-kSiTet": "x1t5pwa4",
      "padding-kmVPX3": "x1717udv",
      "width-kzqmXN": "x1691je0",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:445"
    },
    mobileTopbarTitle: {
      "shell__shellStyles.mobileTopbarTitle": "shell__shellStyles.mobileTopbarTitle",
      "flex-kUk6DE": "x98rzlu",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:462"
    },
    mobileTopbarHeading: {
      "shell__shellStyles.mobileTopbarHeading": "shell__shellStyles.mobileTopbarHeading",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "x1g2vprg",
      "fontWeight-k63SB2": "x1s688f",
      "margin-kogj98": "x1cpde12",
      "overflow-kVQacm": "xb3r6kr",
      "textOverflow-kg5iWk": "xlyipyv",
      "whiteSpace-khDVqt": "xuxw1ft",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:466"
    },
    mobileChatBody: {
      "shell__shellStyles.mobileChatBody": "shell__shellStyles.mobileChatBody",
      "display-k1xSpc": "x78zum5",
      "flex-kUk6DE": "x98rzlu",
      "flexDirection-kXwgrk": "xdt5ytf",
      "minHeight-kAzted": "x2lwn1j",
      "overflow-kVQacm": "xb3r6kr",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:476"
    },
    mobileConversation: {
      "shell__shellStyles.mobileConversation": "shell__shellStyles.mobileConversation",
      "display-k1xSpc": "x78zum5",
      "flex-kUk6DE": "x98rzlu",
      "flexDirection-kXwgrk": "xdt5ytf",
      "minHeight-kAzted": "x2lwn1j",
      "overflow-kVQacm": "xb3r6kr",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:483"
    },
    mobileComposer: {
      "shell__shellStyles.mobileComposer": "shell__shellStyles.mobileComposer",
      "borderTopColor-kLZC3w": "xi060kq",
      "borderTopStyle-kPef9Z": "x13fuv20",
      "borderTopWidth-kEafiO": "x178xt8z",
      "flex-kUk6DE": "x3psx0u",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:490"
    },
    mobileDetailsLayer: {
      "shell__shellStyles.mobileDetailsLayer": "shell__shellStyles.mobileDetailsLayer",
      "inset-kpwlN0": "x10a8y8t",
      "position-kVAEAm": "xixxii4",
      "zIndex-kY2c9j": "x1i7x82i",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:496"
    },
    mobileDetailsBackdrop: {
      "shell__shellStyles.mobileDetailsBackdrop": "shell__shellStyles.mobileDetailsBackdrop",
      "backgroundColor-kWkggS": "x1ixf6sa",
      "borderStyle-ksu8eU": "xng3xce",
      "cursor-kkrTdU": "x1ypdohk",
      "inset-kpwlN0": "x10a8y8t",
      "position-kVAEAm": "x10l6tqk",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:501"
    },
    mobileDetailsDrawer: {
      "shell__shellStyles.mobileDetailsDrawer": "shell__shellStyles.mobileDetailsDrawer",
      "backgroundColor-kWkggS": "xq0kyp4",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "inset-kpwlN0": "x6212ri",
      "maxWidth-ks0D6T": "x193iq5w",
      "overflow-kVQacm": "xb3r6kr",
      "position-kVAEAm": "x10l6tqk",
      "width-kzqmXN": "x1x1bxnm",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:508"
    },
    mobileDetailsHeader: {
      "shell__shellStyles.mobileDetailsHeader": "shell__shellStyles.mobileDetailsHeader",
      "alignItems-kGNEyG": "x6s0dn4",
      "borderBottomColor-kL6WhQ": "xu964pa",
      "borderBottomStyle-kfdmCh": "xxdu08m",
      "borderBottomWidth-kt9PQ7": "x2x41l1",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x1v2ro7d",
      "justifyContent-kjj79g": "x13a6bvl",
      "padding-kmVPX3": "x1dqiyqe",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:518"
    },
    mobileDetailsBody: {
      "shell__shellStyles.mobileDetailsBody": "shell__shellStyles.mobileDetailsBody",
      "flex-kUk6DE": "x98rzlu",
      "minHeight-kAzted": "x2lwn1j",
      "overflowY-kORKVm": "x1odjw0f",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:528"
    },
    drawerHeader: {
      "shell__shellStyles.drawerHeader": "shell__shellStyles.drawerHeader",
      "alignItems-kGNEyG": "x6s0dn4",
      "borderBottomColor-kL6WhQ": "xu964pa",
      "borderBottomStyle-kfdmCh": "xxdu08m",
      "borderBottomWidth-kt9PQ7": "x2x41l1",
      "display-k1xSpc": "x78zum5",
      "justifyContent-kjj79g": "x13a6bvl",
      "padding-kmVPX3": "x100uz4",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:533"
    },
    drawerBody: {
      "shell__shellStyles.drawerBody": "shell__shellStyles.drawerBody",
      "flex-kUk6DE": "x98rzlu",
      "minHeight-kAzted": "x2lwn1j",
      "overflow-kVQacm": "xb3r6kr",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:542"
    },
    detailsPanel: {
      "shell__shellStyles.detailsPanel": "shell__shellStyles.detailsPanel",
      "backgroundColor-kWkggS": "xq0kyp4",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "height-kZKoxP": "x5yr21d",
      "minHeight-kAzted": "x2lwn1j",
      "overflow-kVQacm": "xb3r6kr",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:547"
    },
    detailsContent: {
      "shell__shellStyles.detailsContent": "shell__shellStyles.detailsContent",
      "display-k1xSpc": "x78zum5",
      "flex-kUk6DE": "x98rzlu",
      "flexDirection-kXwgrk": "xdt5ytf",
      "minHeight-kAzted": "x2lwn1j",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:555"
    },
    detailBody: {
      "shell__shellStyles.detailBody": "shell__shellStyles.detailBody",
      "flex-kUk6DE": "x98rzlu",
      "minHeight-kAzted": "x2lwn1j",
      "overflowY-kORKVm": "x1odjw0f",
      "padding-kmVPX3": "xc7ga6q",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:561"
    },
    detailSection: {
      "shell__shellStyles.detailSection": "shell__shellStyles.detailSection",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "marginBottom-k1K539": "xyorhqc",
      "overflow-kVQacm": "xb3r6kr",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:567"
    },
    detailSectionHeader: {
      "shell__shellStyles.detailSectionHeader": "shell__shellStyles.detailSectionHeader",
      "borderBottomColor-kL6WhQ": "x1ws6nkb",
      "borderBottomStyle-kfdmCh": "x1q0q8m5",
      "borderBottomWidth-kt9PQ7": "xso031l",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "fontWeight-k63SB2": "xuv8nkb",
      "letterSpacing-kb6lSQ": "x7447wj",
      "padding-kmVPX3": "xmodlgq",
      "textTransform-kP9fke": "xtvhhri",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:576"
    },
    detailSectionBody: {
      "shell__shellStyles.detailSectionBody": "shell__shellStyles.detailSectionBody",
      "padding-kmVPX3": "x7z7khe",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:588"
    },
    detailInlineList: {
      "shell__shellStyles.detailInlineList": "shell__shellStyles.detailInlineList",
      "color-kMwMTN": "xo854b3",
      "display-k1xSpc": "x78zum5",
      "flexWrap-kwnvtZ": "x1a02dak",
      "fontSize-kGuDYH": "xyeytgb",
      "gap-kOIVth": "xjo5v5k",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:591"
    },
    detailStack: {
      "shell__shellStyles.detailStack": "shell__shellStyles.detailStack",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "x167g77z",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:598"
    },
    detailForm: {
      "shell__shellStyles.detailForm": "shell__shellStyles.detailForm",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "x167g77z",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:603"
    },
    detailPath: {
      "shell__shellStyles.detailPath": "shell__shellStyles.detailPath",
      "backgroundColor-kWkggS": "x1ttc42c",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "lineHeight-kLWn49": "xfrs9s4",
      "overflowWrap-kHjlTd": "xj0a0fe",
      "padding-kmVPX3": "xup17s2",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:608"
    },
    detailCollapsible: {
      "shell__shellStyles.detailCollapsible": "shell__shellStyles.detailCollapsible",
      "backgroundColor-kWkggS": "xq0kyp4",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "overflow-kVQacm": "xb3r6kr",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:623"
    },
    detailCollapsibleTrigger: {
      "shell__shellStyles.detailCollapsibleTrigger": "shell__shellStyles.detailCollapsibleTrigger",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "xjbqb8w xfyv0b1",
      "borderStyle-ksu8eU": "xng3xce",
      "color-kMwMTN": "xzam3hi",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x78zum5",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "fontWeight-k63SB2": "x1xlr1w8",
      "gap-kOIVth": "x167g77z",
      "letterSpacing-kb6lSQ": "x1vyo3qp",
      "minHeight-kAzted": "xu97haq",
      "outline-kI3sdo": "xtyp3i9",
      "outlineOffset-kInvED": "x1bqaal",
      "padding-kmVPX3": "x1qmqqgu",
      "textAlign-k9WMMc": "xdpxx8g",
      "textTransform-kP9fke": "xtvhhri",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:631"
    },
    detailCollapsiblePanel: {
      "shell__shellStyles.detailCollapsiblePanel": "shell__shellStyles.detailCollapsiblePanel",
      "borderTopColor-kLZC3w": "xxxrwdy",
      "borderTopStyle-kPef9Z": "x13fuv20",
      "borderTopWidth-kEafiO": "x178xt8z",
      "padding-kmVPX3": "xskserf",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:651"
    },
    detailRowDisclosure: {
      "shell__shellStyles.detailRowDisclosure": "shell__shellStyles.detailRowDisclosure",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "overflow-kVQacm": "xb3r6kr",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:659"
    },
    detailRowTrigger: {
      "shell__shellStyles.detailRowTrigger": "shell__shellStyles.detailRowTrigger",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "xjbqb8w xfyv0b1",
      "borderStyle-ksu8eU": "xng3xce",
      "color-kMwMTN": "xzam3hi",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x78zum5",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "fontWeight-k63SB2": "x1xlr1w8",
      "gap-kOIVth": "x1j9xkj6",
      "outline-kI3sdo": "xtyp3i9",
      "outlineOffset-kInvED": "x1bqaal",
      "padding-kmVPX3": "x1qmqqgu",
      "textAlign-k9WMMc": "xdpxx8g",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:667"
    },
    detailRowPanel: {
      "shell__shellStyles.detailRowPanel": "shell__shellStyles.detailRowPanel",
      "borderTopColor-kLZC3w": "xxxrwdy",
      "borderTopStyle-kPef9Z": "x13fuv20",
      "borderTopWidth-kEafiO": "x178xt8z",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "xyeytgb",
      "lineHeight-kLWn49": "x1evy7pa",
      "overflowWrap-kHjlTd": "xj0a0fe",
      "padding-kmVPX3": "xw7j2vy",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:684"
    },
    detailMeta: {
      "shell__shellStyles.detailMeta": "shell__shellStyles.detailMeta",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "lineHeight-kLWn49": "x1evy7pa",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:694"
    },
    detailEmpty: {
      "shell__shellStyles.detailEmpty": "shell__shellStyles.detailEmpty",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "x1cup61c",
      "lineHeight-kLWn49": "x1evy7pa",
      "padding-kmVPX3": "xztvwtv",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:700"
    },
    detailMeter: {
      "shell__shellStyles.detailMeter": "shell__shellStyles.detailMeter",
      "padding-kmVPX3": "xlzad01",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:707"
    },
    detailMeterContent: {
      "shell__shellStyles.detailMeterContent": "shell__shellStyles.detailMeterContent",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "x1j9xkj6",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:710"
    },
    detailMeterLabel: {
      "shell__shellStyles.detailMeterLabel": "shell__shellStyles.detailMeterLabel",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "lineHeight-kLWn49": "x37zpob",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:715"
    },
    detailMeterTrack: {
      "shell__shellStyles.detailMeterTrack": "shell__shellStyles.detailMeterTrack",
      "backgroundColor-kWkggS": "x1ttc42c",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderRadius-kaIpWk": "x1nj7uno",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "height-kZKoxP": "xols6we",
      "overflow-kVQacm": "xb3r6kr",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:721"
    },
    detailMeterFill: {
      "shell__shellStyles.detailMeterFill": "shell__shellStyles.detailMeterFill",
      "height-kZKoxP": "x5yr21d",
      "minWidth-k7Eaqz": "xgc0pbm",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:730"
    },
    detailCode: {
      "shell__shellStyles.detailCode": "shell__shellStyles.detailCode",
      "backgroundColor-kWkggS": "x1ttc42c",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "xyeytgb",
      "lineHeight-kLWn49": "x1evy7pa",
      "margin-kogj98": "x1ghz6dp",
      "maxHeight-kskxy": "x9v6m0g",
      "overflowY-kORKVm": "x1odjw0f",
      "padding-kmVPX3": "xskserf",
      "whiteSpace-khDVqt": "x126k92a",
      "wordBreak-kTgw9": "x13faqbe",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:734"
    },
    modalOverlay: {
      "shell__shellStyles.modalOverlay": "shell__shellStyles.modalOverlay",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "x1ixf6sa",
      "display-k1xSpc": "x78zum5",
      "inset-kpwlN0": "x10a8y8t",
      "justifyContent-kjj79g": "xl56j7k",
      "padding-kmVPX3": "xggk2y7",
      "position-kVAEAm": "xixxii4",
      "zIndex-kY2c9j": "x1478y4x",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:750"
    },
    modal: {
      "shell__shellStyles.modal": "shell__shellStyles.modal",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x1yi43by",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "maxHeight-kskxy": "xy2oaap",
      "overflow-kVQacm": "xb3r6kr",
      "width-kzqmXN": "x1cy49o3",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:760"
    },
    modalHeader: {
      "shell__shellStyles.modalHeader": "shell__shellStyles.modalHeader",
      "alignItems-kGNEyG": "x6s0dn4",
      "borderBottomColor-kL6WhQ": "xu964pa",
      "borderBottomStyle-kfdmCh": "xxdu08m",
      "borderBottomWidth-kt9PQ7": "x2x41l1",
      "display-k1xSpc": "x78zum5",
      "justifyContent-kjj79g": "x1qughib",
      "padding-kmVPX3": "xwown0",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:772"
    },
    modalTitle: {
      "shell__shellStyles.modalTitle": "shell__shellStyles.modalTitle",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "xypbdpq",
      "margin-kogj98": "x1ghz6dp",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:781"
    },
    modalBody: {
      "shell__shellStyles.modalBody": "shell__shellStyles.modalBody",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "x1aut5rd",
      "minHeight-kAzted": "x2lwn1j",
      "overflowY-kORKVm": "x1odjw0f",
      "padding-kmVPX3": "xcaa3tu",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:786"
    },
    modalFooter: {
      "shell__shellStyles.modalFooter": "shell__shellStyles.modalFooter",
      "alignItems-kGNEyG": "x6s0dn4",
      "borderTopColor-kLZC3w": "xxxrwdy",
      "borderTopStyle-kPef9Z": "x13fuv20",
      "borderTopWidth-kEafiO": "x178xt8z",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x167g77z",
      "justifyContent-kjj79g": "x13a6bvl",
      "padding-kmVPX3": "x140b5qe",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:794"
    },
    label: {
      "shell__shellStyles.label": "shell__shellStyles.label",
      "color-kMwMTN": "xo854b3",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "fontWeight-k63SB2": "x1xlr1w8",
      "gap-kOIVth": "x17d4w8g",
      "letterSpacing-kb6lSQ": "x1dor1uw",
      "textTransform-kP9fke": "xtvhhri",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:804"
    },
    linkButton: {
      "shell__shellStyles.linkButton": "shell__shellStyles.linkButton",
      "backgroundColor-kWkggS": "xjbqb8w",
      "borderStyle-ksu8eU": "xng3xce",
      "color-kMwMTN": "x4j61rs",
      "cursor-kkrTdU": "x1ypdohk",
      "fontFamily-kMv6JI": "xjb2p0i",
      "fontSize-kGuDYH": "x1cup61c",
      "padding-kmVPX3": "x1717udv",
      "textAlign-k9WMMc": "xdpxx8g",
      "textDecoration-kybGjl": "x1bvjpef",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:815"
    },
    fieldHeaderRow: {
      "shell__shellStyles.fieldHeaderRow": "shell__shellStyles.fieldHeaderRow",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x167g77z",
      "justifyContent-kjj79g": "x1qughib",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:826"
    },
    fieldHeaderAction: {
      "shell__shellStyles.fieldHeaderAction": "shell__shellStyles.fieldHeaderAction",
      "alignItems-kGNEyG": "x6s0dn4",
      "appearance-kysU6D": "xjyslct",
      "backgroundColor-kWkggS": "xjbqb8w x1ylul73",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "xng3xce",
      "color-kMwMTN": "x4j61rs xncbdvr",
      "cursor-kkrTdU": "x1ypdohk x1s07b3s",
      "display-k1xSpc": "x3nfvp2",
      "flexShrink-kmuXW": "x2lah0s",
      "fontFamily-kMv6JI": "x43irar",
      "fontSize-kGuDYH": "xyeytgb",
      "fontWeight-k63SB2": "xk50ysn",
      "gap-kOIVth": "x1jnr06f",
      "lineHeight-kLWn49": "x1u7k74",
      "margin-kogj98": "x1acv0fa",
      "outline-kI3sdo": "xtyp3i9",
      "outlineOffset-kInvED": "x1y3gkto",
      "padding-kmVPX3": "x1dumkz1",
      "whiteSpace-khDVqt": "xuxw1ft",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:833"
    },
    folderEmptyState: {
      "shell__shellStyles.folderEmptyState": "shell__shellStyles.folderEmptyState",
      "alignItems-kGNEyG": "x1cy8zhl",
      "backgroundColor-kWkggS": "xq0kyp4",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "x883omv",
      "padding-kmVPX3": "x6yrr3s",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:854"
    },
    folderEmptyCopy: {
      "shell__shellStyles.folderEmptyCopy": "shell__shellStyles.folderEmptyCopy",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "x43irar",
      "fontSize-kGuDYH": "x1cup61c",
      "lineHeight-kLWn49": "xfrs9s4",
      "margin-kogj98": "x1ghz6dp",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:866"
    },
    workspaceDetailsAvailable: {
      "shell__shellStyles.workspaceDetailsAvailable": "shell__shellStyles.workspaceDetailsAvailable",
      "gridTemplateColumns-kumcoG": "x455il0",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:873"
    },
    detailRefreshStatus: {
      "shell__shellStyles.detailRefreshStatus": "shell__shellStyles.detailRefreshStatus",
      "backgroundColor-kWkggS": "xdhltx3",
      "borderBottomColor-kL6WhQ": "xxgfo9o",
      "borderBottomStyle-kfdmCh": "x1q0q8m5",
      "borderBottomWidth-kt9PQ7": "xso031l",
      "color-kMwMTN": "x7xlkyz",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "padding-kmVPX3": "xhrpmxf",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:876"
    },
    detailLoadError: {
      "shell__shellStyles.detailLoadError": "shell__shellStyles.detailLoadError",
      "alignItems-kGNEyG": "x1cy8zhl",
      "color-kMwMTN": "xo854b3",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "fontSize-kGuDYH": "x1cup61c",
      "gap-kOIVth": "x883omv",
      "lineHeight-kLWn49": "x1evy7pa",
      "padding-kmVPX3": "x5rnbve",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:886"
    },
    detailSkeleton: {
      "shell__shellStyles.detailSkeleton": "shell__shellStyles.detailSkeleton",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "x883omv",
      "overflow-kVQacm": "xb3r6kr",
      "padding-kmVPX3": "xc7ga6q",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:896"
    },
    detailSkeletonSection: {
      "shell__shellStyles.detailSkeletonSection": "shell__shellStyles.detailSkeletonSection",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "xmmi0ta",
      "padding-kmVPX3": "x7z7khe",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:903"
    },
    detailSkeletonLabel: {
      "shell__shellStyles.detailSkeletonLabel": "shell__shellStyles.detailSkeletonLabel",
      "backgroundColor-kWkggS": "x2g18bg",
      "borderRadius-kaIpWk": "xnazypp",
      "height-kZKoxP": "xdk7pt",
      "marginBottom-k1K539": "xahult9",
      "opacity-kSiTet": "x1ks1olk",
      "width-kzqmXN": "x1iy3nof",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:914"
    },
    detailSkeletonLine: {
      "shell__shellStyles.detailSkeletonLine": "shell__shellStyles.detailSkeletonLine",
      "backgroundColor-kWkggS": "x1ttc42c",
      "borderRadius-kaIpWk": "xnazypp",
      "height-kZKoxP": "x1kpxq89",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:922"
    },
    detailStatistics: {
      "shell__shellStyles.detailStatistics": "shell__shellStyles.detailStatistics",
      "marginBlock-kqGvvJ": "xjvwokm",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:927"
    },
    detailStatisticRow: {
      "shell__shellStyles.detailStatisticRow": "shell__shellStyles.detailStatisticRow",
      "alignItems-kGNEyG": "x1pha0wt",
      "borderTopColor-kLZC3w": "xza5tr9",
      "borderTopStyle-kPef9Z": "x13fuv20",
      "borderTopWidth-kEafiO": "x972fbf x10n88xp",
      "color-kMwMTN": "xo854b3",
      "columnGap-k1C7PZ": "x1amjocr",
      "display-k1xSpc": "xrvj5dj",
      "fontSize-kGuDYH": "xyeytgb",
      "gridTemplateColumns-kumcoG": "xju1xpo",
      "paddingBlock-k8WAf4": "xifx94n",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:930"
    },
    detailStatisticValue: {
      "shell__shellStyles.detailStatisticValue": "shell__shellStyles.detailStatisticValue",
      "color-kMwMTN": "xzam3hi",
      "fontVariantNumeric-kcqcaj": "xss6m8b",
      "fontWeight-k63SB2": "x19s9jnd",
      "marginInlineStart-keTefX": "x1lziwak",
      "textAlign-k9WMMc": "xp4054r",
      $$css: "my-agent:components/my-agent-classic-ui/stylex/shell.js:942"
    }
  };

  // components/my-agent-graphite-ui/stylex/composer.js
  var composerStyles2 = {
    composerBand: {
      "composer__composerStyles.composerBand": "composer__composerStyles.composerBand",
      "backgroundColor-kWkggS": "xjbqb8w",
      "boxSizing-kB7OPa": "x9f619",
      "flexShrink-kmuXW": "x2lah0s",
      "paddingBlock-k8WAf4": "x12bvszp",
      "paddingInline-kg3NbH": "x1z083uj",
      "position-kVAEAm": "x1n2onr6",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/composer.js:12"
    },
    composerShell: {
      "composer__composerStyles.composerShell": "composer__composerStyles.composerShell",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "x168ap1u",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/composer.js:20"
    },
    composerBox: {
      "composer__composerStyles.composerBox": "composer__composerStyles.composerBox",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x1yi43by xd4alyq",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "boxSizing-kB7OPa": "x9f619",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "xb9movc",
      "paddingBlock-k8WAf4": "x1h0azhd",
      "paddingInline-kg3NbH": "xuo94py",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/composer.js:26"
    },
    composerEditor: {
      "composer__composerStyles.composerEditor": "composer__composerStyles.composerEditor",
      "backgroundColor-kWkggS": "xjbqb8w",
      "borderStyle-ksu8eU": "xng3xce",
      "boxSizing-kB7OPa": "x9f619",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "xgpeb6w",
      "lineHeight-kLWn49": "xsm23h4",
      "maxHeight-kskxy": "x1hkcv85",
      "minHeight-kAzted": "x1wiwyrm",
      "outline-kI3sdo": "xk2swo9",
      "overflowY-kORKVm": "x1odjw0f",
      "paddingBlock-k8WAf4": "x12mau8q",
      "paddingInline-kg3NbH": "x4fbfiq",
      "resize-kHenm0": "xtt52l0",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/composer.js:42"
    },
    composerToolbar: {
      "composer__composerStyles.composerToolbar": "composer__composerStyles.composerToolbar",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x1baocgg",
      "justifyContent-kjj79g": "x1qughib",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/composer.js:59"
    },
    composerToolbarGroup: {
      "composer__composerStyles.composerToolbarGroup": "composer__composerStyles.composerToolbarGroup",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x1i5ola1",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/composer.js:66"
    },
    composerModelTrigger: {
      "composer__composerStyles.composerModelTrigger": "composer__composerStyles.composerModelTrigger",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "xjbqb8w",
      "borderStyle-ksu8eU": "xng3xce",
      "color-kMwMTN": "xo854b3 x1f0c75h",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x3nfvp2",
      "fontSize-kGuDYH": "x4z9k3i",
      "gap-kOIVth": "x1i5ola1",
      "height-kZKoxP": "x1gnnpzl",
      "maxWidth-ks0D6T": "xucsts",
      "minWidth-k7Eaqz": "xeuugli",
      "paddingInline-kg3NbH": "xzlrgxw",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/composer.js:72"
    },
    composerModelName: {
      "composer__composerStyles.composerModelName": "composer__composerStyles.composerModelName",
      "overflow-kVQacm": "xb3r6kr",
      "textOverflow-kg5iWk": "xlyipyv",
      "whiteSpace-khDVqt": "xuxw1ft",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/composer.js:86"
    },
    composerModelPopover: {
      "composer__composerStyles.composerModelPopover": "composer__composerStyles.composerModelPopover",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "bottom-krVfgx": "xdlbh9d",
      "boxShadow-kGVxlE": "xhey1pd",
      "boxSizing-kB7OPa": "x9f619",
      "color-kMwMTN": "xzam3hi",
      "fontSize-kGuDYH": "x4z9k3i",
      "left-kbCHJM": "xcmu3r9",
      "margin-kogj98": "x1ghz6dp",
      "maxHeight-kskxy": "x1u4bd8g",
      "overflowWrap-kHjlTd": "xj0a0fe",
      "padding-kmVPX3": "x1sk86g5",
      "right-kCIrl2": "xwukr4l",
      "top-k87sOh": "x80663w",
      "width-kzqmXN": "x13fw8lv",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/composer.js:91"
    },
    composerModelRow: {
      "composer__composerStyles.composerModelRow": "composer__composerStyles.composerModelRow",
      "display-k1xSpc": "x78zum5",
      "flexWrap-kwnvtZ": "x1a02dak",
      "gap-kOIVth": "x168ap1u",
      "justifyContent-kjj79g": "x1qughib",
      "marginTop-keoZOQ": "xa47gdo",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/composer.js:111"
    },
    composerIconButton: {
      "composer__composerStyles.composerIconButton": "composer__composerStyles.composerIconButton",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "xjbqb8w x1ylul73",
      "borderStyle-ksu8eU": "xng3xce",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "color-kMwMTN": "xo854b3",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x3nfvp2",
      "height-kZKoxP": "x1gnnpzl",
      "justifyContent-kjj79g": "xl56j7k",
      "opacity-kSiTet": "x1t5pwa4",
      "padding-kmVPX3": "x1717udv",
      "width-kzqmXN": "x1849jeq",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/composer.js:118"
    },
    composerPrimaryButton: {
      "composer__composerStyles.composerPrimaryButton": "composer__composerStyles.composerPrimaryButton",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "xisamgg x1y2ag8f x1oqui1x",
      "borderStyle-ksu8eU": "xng3xce",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "color-kMwMTN": "xzn77dy xncbdvr",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x3nfvp2",
      "height-kZKoxP": "x1gnnpzl",
      "justifyContent-kjj79g": "xl56j7k",
      "opacity-kSiTet": "xk0mbs4",
      "padding-kmVPX3": "x1717udv",
      "width-kzqmXN": "x1849jeq",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/composer.js:135"
    },
    composerDangerButton: {
      "composer__composerStyles.composerDangerButton": "composer__composerStyles.composerDangerButton",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "xdknhm1",
      "borderStyle-ksu8eU": "xng3xce",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "color-kMwMTN": "xhlxirx",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x3nfvp2",
      "height-kZKoxP": "x1gnnpzl",
      "justifyContent-kjj79g": "xl56j7k",
      "padding-kmVPX3": "x1717udv",
      "width-kzqmXN": "x1849jeq",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/composer.js:156"
    },
    composerAttachments: {
      "composer__composerStyles.composerAttachments": "composer__composerStyles.composerAttachments",
      "borderTopColor-kLZC3w": "xxxrwdy",
      "borderTopStyle-kPef9Z": "x13fuv20",
      "borderTopWidth-kEafiO": "x178xt8z",
      "display-k1xSpc": "x1s85apg",
      "flexWrap-kwnvtZ": "x1a02dak",
      "gap-kOIVth": "x168ap1u",
      "paddingTop-kLKAdn": "x1r0yrgj",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/composer.js:169"
    },
    composerAttachmentsVisible: {
      "composer__composerStyles.composerAttachmentsVisible": "composer__composerStyles.composerAttachmentsVisible",
      "display-k1xSpc": "x78zum5",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/composer.js:178"
    },
    composerAttachment: {
      "composer__composerStyles.composerAttachment": "composer__composerStyles.composerAttachment",
      "alignItems-kGNEyG": "x1cy8zhl",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "x1i5ola1",
      "maxWidth-ks0D6T": "x1chcg4z",
      "position-kVAEAm": "x1n2onr6",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/composer.js:181"
    },
    composerAttachmentImage: {
      "composer__composerStyles.composerAttachmentImage": "composer__composerStyles.composerAttachmentImage",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x1yi43by",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "height-kZKoxP": "x14baz6b",
      "objectFit-kVIFPx": "xl1xv1r",
      "width-kzqmXN": "x1d7z9mz",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/composer.js:189"
    },
    composerAttachmentRemove: {
      "composer__composerStyles.composerAttachmentRemove": "composer__composerStyles.composerAttachmentRemove",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "x1l9ydpy",
      "borderColor-kVAM5u": "xsvwg1g",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "x8qahuj",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x78zum5",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "height-kZKoxP": "x17rw0jw",
      "justifyContent-kjj79g": "xl56j7k",
      "padding-kmVPX3": "x1717udv",
      "position-kVAEAm": "x10l6tqk",
      "right-kCIrl2": "x1pzoy33",
      "top-k87sOh": "xndqk7f",
      "width-kzqmXN": "x17z2i9w",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/composer.js:199"
    },
    composerAttachmentName: {
      "composer__composerStyles.composerAttachmentName": "composer__composerStyles.composerAttachmentName",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "overflow-kVQacm": "xb3r6kr",
      "textOverflow-kg5iWk": "xlyipyv",
      "whiteSpace-khDVqt": "xuxw1ft",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/composer.js:219"
    },
    composerError: {
      "composer__composerStyles.composerError": "composer__composerStyles.composerError",
      "backgroundColor-kWkggS": "xdknhm1",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "color-kMwMTN": "xhlxirx",
      "fontSize-kGuDYH": "x1cup61c",
      "lineHeight-kLWn49": "x1u9v6ox",
      "paddingBlock-k8WAf4": "x1i2ekh2",
      "paddingInline-kg3NbH": "xuo94py",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/composer.js:228"
    },
    composerTokenInput: {
      "composer__composerStyles.composerTokenInput": "composer__composerStyles.composerTokenInput",
      "display-k1xSpc": "x1lliihq",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/composer.js:237"
    },
    composerToken: {
      "composer__composerStyles.composerToken": "composer__composerStyles.composerToken",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "xq0kyp4",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "color-kMwMTN": "xzam3hi",
      "display-k1xSpc": "x3nfvp2",
      "fontSize-kGuDYH": "x1cup61c",
      "gap-kOIVth": "x1ed6fcf",
      "lineHeight-kLWn49": "x1dbl2gt",
      "marginInline-kUOVxO": "x1dhlr3c",
      "maxWidth-ks0D6T": "x193iq5w",
      "paddingBlock-k8WAf4": "xsplgde",
      "paddingInline-kg3NbH": "xzlrgxw",
      "verticalAlign-kXLuUW": "x11njtxf",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/composer.js:240"
    },
    composerTokenRemove: {
      "composer__composerStyles.composerTokenRemove": "composer__composerStyles.composerTokenRemove",
      "alignItems-kGNEyG": "x6s0dn4",
      "color-kMwMTN": "xo854b3",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x3nfvp2",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/composer.js:255"
    },
    composerMenu: {
      "composer__composerStyles.composerMenu": "composer__composerStyles.composerMenu",
      "zIndex-kY2c9j": "x1u8a7rm",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/composer.js:261"
    },
    composerMenuContent: {
      "composer__composerStyles.composerMenuContent": "composer__composerStyles.composerMenuContent",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderRadius-kaIpWk": "x1lpxpf2",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "boxShadow-kGVxlE": "xjdkkca",
      "fontSize-kGuDYH": "x1cup61c",
      "maxHeight-kskxy": "x1xiyphd",
      "overflow-kVQacm": "xysyzu8",
      "padding-kmVPX3": "x1qgal7",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/composer.js:264"
    },
    composerMenuItem: {
      "composer__composerStyles.composerMenuItem": "composer__composerStyles.composerMenuItem",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "cursor-kkrTdU": "x1ypdohk",
      "overflow-kVQacm": "xb3r6kr",
      "paddingBlock-k8WAf4": "x1i2ekh2",
      "paddingInline-kg3NbH": "xuo94py",
      "textOverflow-kg5iWk": "xlyipyv",
      "whiteSpace-khDVqt": "xuxw1ft",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/composer.js:276"
    },
    folioAnnotationDock: {
      "composer__composerStyles.folioAnnotationDock": "composer__composerStyles.folioAnnotationDock",
      "position-kVAEAm": "x10l6tqk",
      "bottom-krVfgx": "x10w3d4m",
      "insetInlineStart-kLqNvP": "x169f3pf",
      "maxWidth-ks0D6T": "x199l9p1",
      "zIndex-kY2c9j": "x1u8a7rm",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/composer.js:285"
    },
    folioAnnotationList: {
      "composer__composerStyles.folioAnnotationList": "composer__composerStyles.folioAnnotationList",
      "position-kVAEAm": "x10l6tqk",
      "bottom-krVfgx": "x1jvywgs",
      "insetInlineStart-kLqNvP": "x1o0tod",
      "width-kzqmXN": "x180dqbn",
      "maxHeight-kskxy": "xbe37ce",
      "overflowY-kORKVm": "x1odjw0f",
      "boxSizing-kB7OPa": "x9f619",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x1yi43by",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "boxShadow-kGVxlE": "xjdkkca",
      "padding-kmVPX3": "x9ms5i6",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/composer.js:292"
    }
  };

  // components/my-agent-graphite-ui/stylex/recipes.js
  var token6 = (name) => `var(--web-ui-${name})`;
  var ink6 = token6("color-text");
  var mutedInk6 = token6("color-text-muted");
  var paper6 = token6("color-surface-muted");
  var paperRaised6 = token6("color-surface");
  var paperMuted5 = token6("color-canvas");
  var surfaceSubtle3 = token6("color-surface-subtle");
  var rule6 = token6("color-border");
  var ruleStrong6 = token6("color-border-strong");
  var green6 = token6("color-accent");
  var greenContrast4 = token6("color-accent-contrast");
  var greenWash5 = token6("color-accent-muted");
  var amber3 = token6("color-warning");
  var amberWash3 = token6("color-warning-muted");
  var red5 = token6("color-danger");
  var redWash4 = token6("color-danger-muted");
  var overlay4 = token6("color-overlay");
  var blueInk3 = token6("color-info");
  var blueWash3 = token6("color-info-muted");
  var violetInk3 = token6("color-review");
  var violetWash3 = token6("color-review-muted");
  var sans5 = token6("font-family-sans");
  var display6 = token6("font-family-display");
  var mono5 = token6("font-family-mono");
  var typeMicro4 = token6("type-micro-size");
  var typeCaption5 = token6("type-caption-size");
  var typeLabel6 = token6("type-label-size");
  var typeBodySmall6 = token6("type-body-small-size");
  var typeBody3 = token6("type-body-size");
  var typeBodyLarge2 = token6("type-body-large-size");
  var typeHeadingSmall3 = token6("type-heading-small-size");
  var typeHeading4 = token6("type-heading-size");
  var typeCodeSmall2 = token6("type-code-small-size");
  var typeCodeSmallLineHeight2 = token6("type-code-small-line-height");
  var typeCode2 = token6("type-code-size");
  var typeCodeLineHeight2 = token6("type-code-line-height");
  var radiusControl5 = token6("radius-control");
  var radiusDialog3 = token6("radius-dialog");
  var radiusCircle4 = token6("radius-circle");
  var elevationMenu4 = token6("elevation-menu");
  var elevationDialog3 = token6("elevation-dialog");
  var motionFast3 = token6("motion-fast");
  var folioPaperSoft2 = `color-mix(in srgb, ${paperRaised6} 36%, ${paper6} 64%)`;
  var folioPaperMuted2 = `color-mix(in srgb, ${paperMuted5} 55%, ${paper6} 45%)`;
  var folioPaperWarm2 = `color-mix(in srgb, ${paperRaised6} 72%, ${amberWash3} 28%)`;
  var folioPaperEdge2 = `color-mix(in srgb, ${paper6} 58%, ${rule6} 42%)`;
  var folioAccentRule2 = `color-mix(in srgb, ${green6} 42%, ${rule6})`;
  var workbenchDividerWidth3 = token6("space-workbench-divider-width");
  var workbenchDividerLine3 = token6("style-workbench-divider-line");
  var workbenchSelectionEdge3 = token6("space-workbench-selection-edge");
  var styles2 = {
    threadIndexBody: {
      "recipes__styles.threadIndexBody": "recipes__styles.threadIndexBody",
      "--agent-chat-bg": "x1e3db2m",
      "--agent-chat-fg": "x1cloh3g",
      "display-k1xSpc": "x78zum5",
      "flex-kUk6DE": "x98rzlu",
      "flexDirection-kXwgrk": "xdt5ytf",
      "minHeight-kAzted": "x2lwn1j",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:77"
    },
    field: {
      "recipes__styles.field": "recipes__styles.field",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "boxSizing-kB7OPa": "x9f619",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "xjb2p0i",
      "fontSize-kGuDYH": "x1cup61c",
      "minHeight-kAzted": "xu97haq",
      "outline-kI3sdo": "xtyp3i9",
      "outlineOffset-kInvED": "x13iak60",
      "padding-kmVPX3": "x1qmqqgu",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:85"
    },
    mobileListBody: {
      "recipes__styles.mobileListBody": "recipes__styles.mobileListBody",
      "--agent-chat-bg": "x1e3db2m",
      "--agent-chat-fg": "x1cloh3g",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:101"
    },
    mobileEmptyTitle: {
      "recipes__styles.mobileEmptyTitle": "recipes__styles.mobileEmptyTitle",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "x19d36u7",
      "fontWeight-k63SB2": "x1s688f",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:106"
    },
    mobileEmptyHint: {
      "recipes__styles.mobileEmptyHint": "recipes__styles.mobileEmptyHint",
      "fontSize-kGuDYH": "xyeytgb",
      "marginTop-keoZOQ": "x1ok221b",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:112"
    },
    disclosureGlyph: {
      "recipes__styles.disclosureGlyph": "recipes__styles.disclosureGlyph",
      "color-kMwMTN": "xo854b3",
      "flexShrink-kmuXW": "x2lah0s",
      "height-kZKoxP": "x1kpxq89",
      "width-kzqmXN": "xsmyaan",
      "transform-k3aq6I": "x144clck",
      "transitionDuration-kIyJzY": "xgdialr",
      "transitionProperty-k1ekBW": "x11xpdln",
      "@media (prefers-reduced-motion: reduce)_transitionDuration-k6CgDc": "x12w9bfk",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:124"
    },
    empty: {
      "recipes__styles.empty": "recipes__styles.empty",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "xgpeb6w",
      "lineHeight-kLWn49": "x1evy7pa",
      "padding-kmVPX3": "x1n79iv5",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:136"
    },
    emptyTitle: {
      "recipes__styles.emptyTitle": "recipes__styles.emptyTitle",
      "color-kMwMTN": "xzam3hi",
      "fontSize-kGuDYH": "x1jvydc1",
      "fontWeight-k63SB2": "x1s688f",
      "marginBottom-k1K539": "x12nagc",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:143"
    },
    emptyHint: {
      "recipes__styles.emptyHint": "recipes__styles.emptyHint",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:149"
    },
    error: {
      "recipes__styles.error": "recipes__styles.error",
      "backgroundColor-kWkggS": "xdknhm1",
      "borderColor-kVAM5u": "x3unyxx",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xhlxirx",
      "fontSize-kGuDYH": "x1cup61c",
      "lineHeight-kLWn49": "xfrs9s4",
      "padding-kmVPX3": "x1uzaqoa",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:154"
    },
    folioTrajectoryGroup: {
      "recipes__styles.folioTrajectoryGroup": "recipes__styles.folioTrajectoryGroup",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "x1v2ro7d",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:164"
    },
    folioTrajectoryToggle: {
      "recipes__styles.folioTrajectoryToggle": "recipes__styles.folioTrajectoryToggle",
      "alignItems-kGNEyG": "x6s0dn4",
      "appearance-kysU6D": "xjyslct",
      "backgroundColor-kWkggS": "x1u2x198",
      "borderBottomColor-kL6WhQ": "x1ws6nkb",
      "borderBottomStyle-kfdmCh": "x1q0q8m5",
      "borderBottomWidth-kt9PQ7": "xso031l",
      "borderLeftWidth-kZ1KPB": "xyj58a3",
      "borderRightWidth-kWqL5O": "xgfja2r",
      "borderTopColor-kLZC3w": "xxxrwdy",
      "borderTopStyle-kPef9Z": "x13fuv20",
      "borderTopWidth-kEafiO": "x178xt8z",
      "color-kMwMTN": "x4j61rs",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x78zum5",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "fontWeight-k63SB2": "xuv8nkb",
      "gap-kOIVth": "x1j9xkj6",
      "letterSpacing-kb6lSQ": "xwhmn0f",
      "outline-kI3sdo": "xtyp3i9",
      "outlineOffset-kInvED": "x7s97pk",
      "padding-kmVPX3": "x12s40zk",
      "textAlign-k9WMMc": "xdpxx8g",
      "textTransform-kP9fke": "xtvhhri",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:169"
    },
    folioTrajectoryChevron: {
      "recipes__styles.folioTrajectoryChevron": "recipes__styles.folioTrajectoryChevron",
      "fontSize-kGuDYH": "x1cup61c",
      "lineHeight-kLWn49": "xo5v014",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:196"
    },
    folioTrajectoryLabel: {
      "recipes__styles.folioTrajectoryLabel": "recipes__styles.folioTrajectoryLabel",
      "flex-kUk6DE": "x98rzlu",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:200"
    },
    folioTrajectoryItems: {
      "recipes__styles.folioTrajectoryItems": "recipes__styles.folioTrajectoryItems",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "x1v2ro7d",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:203"
    },
    folioTrajectoryImages: {
      "recipes__styles.folioTrajectoryImages": "recipes__styles.folioTrajectoryImages",
      "display-k1xSpc": "x78zum5",
      "flexWrap-kwnvtZ": "x1a02dak",
      "gap-kOIVth": "xmmi0ta",
      "padding-kmVPX3": "xxepmn2",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:208"
    },
    folioTrajectoryStatus: {
      "recipes__styles.folioTrajectoryStatus": "recipes__styles.folioTrajectoryStatus",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "padding-kmVPX3": "xs45064",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:214"
    },
    folioTrajectoryError: {
      "recipes__styles.folioTrajectoryError": "recipes__styles.folioTrajectoryError",
      "color-kMwMTN": "xhlxirx",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "padding-kmVPX3": "xs45064",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:220"
    },
    indexHeader: {
      "recipes__styles.indexHeader": "recipes__styles.indexHeader",
      "alignItems-kGNEyG": "x6s0dn4",
      "borderBottomColor-kL6WhQ": "x1ws6nkb",
      "borderBottomStyle-kfdmCh": "x1q0q8m5",
      "borderBottomWidth-kt9PQ7": "xso031l",
      "display-k1xSpc": "x78zum5",
      "justifyContent-kjj79g": "x1qughib",
      "padding-kmVPX3": "xp7cgd8",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:226"
    },
    indexHeadingGroup: {
      "recipes__styles.indexHeadingGroup": "recipes__styles.indexHeadingGroup",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:235"
    },
    indexCount: {
      "recipes__styles.indexCount": "recipes__styles.indexCount",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "x18xktdw",
      "margin-kogj98": "x1pz56wa",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:238"
    },
    threadCreateButton: {
      "recipes__styles.threadCreateButton": "recipes__styles.threadCreateButton",
      "backgroundColor-kWkggS": "xisamgg",
      "borderColor-kVAM5u": "x1kqwip6",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xzn77dy",
      "cursor-kkrTdU": "x1ypdohk",
      "fontFamily-kMv6JI": "xjb2p0i",
      "fontSize-kGuDYH": "x1cup61c",
      "fontWeight-k63SB2": "x1xlr1w8",
      "minHeight-kAzted": "x21xpn4",
      "outline-kI3sdo": "xtyp3i9",
      "outlineOffset-kInvED": "x7s97pk",
      "padding-kmVPX3": "x1otgul",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:243"
    },
    filters: {
      "recipes__styles.filters": "recipes__styles.filters",
      "borderBottomColor-kL6WhQ": "x1ws6nkb",
      "borderBottomStyle-kfdmCh": "x1q0q8m5",
      "borderBottomWidth-kt9PQ7": "xso031l",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "x167g77z",
      "padding-kmVPX3": "x1gqud3g",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:259"
    },
    threadList: {
      "recipes__styles.threadList": "recipes__styles.threadList",
      "display-k1xSpc": "x78zum5",
      "flex-kUk6DE": "x98rzlu",
      "flexDirection-kXwgrk": "xdt5ytf",
      "minHeight-kAzted": "x2lwn1j",
      "overflowY-kORKVm": "x1odjw0f",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:267"
    },
    threadGroup: {
      "recipes__styles.threadGroup": "recipes__styles.threadGroup",
      "borderBottomColor-kL6WhQ": "xkckr4a",
      "borderBottomStyle-kfdmCh": "x1tbapdt",
      "borderBottomWidth-kt9PQ7": "x1nxpncd",
      "flexShrink-kmuXW": "x2lah0s",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:274"
    },
    threadGroupToggle: {
      "recipes__styles.threadGroupToggle": "recipes__styles.threadGroupToggle",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "x1ttc42c x17veivm",
      "borderStyle-ksu8eU": "xng3xce",
      "color-kMwMTN": "xzam3hi",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x1j9xkj6",
      "minHeight-kAzted": "xu0aao5",
      "minWidth-k7Eaqz": "xeuugli",
      "outline-kI3sdo": "xtyp3i9",
      "outlineOffset-kInvED": "x1bqaal",
      "padding-kmVPX3": "xwln32d",
      "textAlign-k9WMMc": "xdpxx8g",
      "flex-kUk6DE": "x98rzlu",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:281"
    },
    threadGroupToggleIcon: {
      "recipes__styles.threadGroupToggleIcon": "recipes__styles.threadGroupToggleIcon",
      "color-kMwMTN": "xo854b3",
      "flexShrink-kmuXW": "x2lah0s",
      "height-kZKoxP": "x1kpxq89",
      "width-kzqmXN": "xsmyaan",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:299"
    },
    threadGroupLabel: {
      "recipes__styles.threadGroupLabel": "recipes__styles.threadGroupLabel",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "x1cup61c",
      "fontWeight-k63SB2": "x1xlr1w8",
      "letterSpacing-kb6lSQ": "x1yf5rgg",
      "lineHeight-kLWn49": "x132q4wb",
      "minWidth-k7Eaqz": "xeuugli",
      "overflow-kVQacm": "xb3r6kr",
      "textOverflow-kg5iWk": "xlyipyv",
      "whiteSpace-khDVqt": "xuxw1ft",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:305"
    },
    threadGroupItems: {
      "recipes__styles.threadGroupItems": "recipes__styles.threadGroupItems",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:316"
    },
    threadShell: {
      "recipes__styles.threadShell": "recipes__styles.threadShell",
      "borderBottomWidth-kt9PQ7": "x1qhh985",
      "outlineColor-kjBf7l": "x4blgkx",
      "outlineOffset-kInvED": "x6l55q4",
      "position-kVAEAm": "x1n2onr6",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:319"
    },
    threadItem: {
      "recipes__styles.threadItem": "recipes__styles.threadItem",
      "backgroundColor-kWkggS": "xjbqb8w xbzs8nc x1q6k4p7",
      "borderRadius-kaIpWk": "x2u8bby x1m4dq1k",
      "borderStyle-ksu8eU": "xng3xce",
      "boxShadow-kGVxlE": "xqtzvtq",
      "color-kMwMTN": "xzam3hi",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x1lliihq",
      "fontWeight-k63SB2": "x1s688f",
      "paddingBottom-kGO01o": "x1wdjwfa",
      "paddingLeft-kE3dHu": "x163pfp x1quiz7k",
      "paddingRight-kpe85a": "x1o8a8up",
      "paddingTop-kLKAdn": "x1blhfrz",
      "textAlign-k9WMMc": "xdpxx8g",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:332"
    },
    threadTree: {
      "recipes__styles.threadTree": "recipes__styles.threadTree",
      "display-k1xSpc": "x1lliihq",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:370"
    },
    threadBranchChildren: {
      "recipes__styles.threadBranchChildren": "recipes__styles.threadBranchChildren",
      "borderLeftColor-kaZRDh": "xry6n3d",
      "borderLeftStyle-k4WBpm": "x19ypqd9",
      "borderLeftWidth-kZ1KPB": "xe0pwq",
      "marginLeft-koQZXg": "xq1n1xh",
      "minWidth-k7Eaqz": "xeuugli",
      "paddingLeft-kE3dHu": "x6wrskw",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:374"
    },
    disclosureToggle: {
      "recipes__styles.disclosureToggle": "recipes__styles.disclosureToggle",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "xjbqb8w x13g7n6z",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "color-kMwMTN": "xo854b3",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x3nfvp2",
      "flexShrink-kmuXW": "x2lah0s",
      "height-kZKoxP": "xxk0z11",
      "justifyContent-kjj79g": "xl56j7k",
      "marginLeft-koQZXg": "x11yfylt",
      "marginRight-km5ZXQ": "x1x862rh",
      "outline-kI3sdo": "xtyp3i9",
      "transform-k3aq6I": "xos16hz",
      "transitionDuration-kIyJzY": "xgdialr",
      "transitionProperty-k1ekBW": "x11xpdln",
      "width-kzqmXN": "xvy4d1p",
      "@media (prefers-reduced-motion: reduce)_transitionDuration-k6CgDc": "x12w9bfk",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:389"
    },
    disclosureToggleMobile: {
      "recipes__styles.disclosureToggleMobile": "recipes__styles.disclosureToggleMobile",
      "backgroundColor-kWkggS": "xjbqb8w",
      "height-kZKoxP": "xxk0z11",
      "marginLeft-koQZXg": "xiz41ja",
      "marginRight-km5ZXQ": "x1yf7rl7",
      "width-kzqmXN": "xvy4d1p",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:417"
    },
    threadBranchAttention: {
      "recipes__styles.threadBranchAttention": "recipes__styles.threadBranchAttention",
      "opacity-kSiTet": "xf9vgkq",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:426"
    },
    threadTitle: {
      "recipes__styles.threadTitle": "recipes__styles.threadTitle",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "xgpeb6w",
      "gap-kOIVth": "x17d4w8g",
      "lineHeight-kLWn49": "x132q4wb",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:429"
    },
    threadMeta: {
      "recipes__styles.threadMeta": "recipes__styles.threadMeta",
      "color-kMwMTN": "xo854b3",
      "display-k1xSpc": "x78zum5",
      "flexWrap-kwnvtZ": "x1a02dak",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "gap-kOIVth": "x167g77z",
      "marginTop-keoZOQ": "x1k70j0n",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:438"
    },
    threadPreview: {
      "recipes__styles.threadPreview": "recipes__styles.threadPreview",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x1yi43by",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "boxShadow-kGVxlE": "xjdkkca",
      "boxSizing-kB7OPa": "x9f619",
      "color-kMwMTN": "xzam3hi",
      "maxHeight-kskxy": "x1dmywv1",
      "maxWidth-ks0D6T": "x1ryd2o9",
      "overflowY-kORKVm": "x1odjw0f",
      "padding-kmVPX3": "xw35obg",
      "pointerEvents-kfzvcC": "x67bb7w",
      "position-kVAEAm": "xixxii4",
      "width-kzqmXN": "x1fwfoet",
      "zIndex-kY2c9j": "xf5e64p",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:447"
    },
    threadPreviewHeader: {
      "recipes__styles.threadPreviewHeader": "recipes__styles.threadPreviewHeader",
      "alignItems-kGNEyG": "x1cy8zhl",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x1af02g3",
      "justifyContent-kjj79g": "x1qughib",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:467"
    },
    threadPreviewTitle: {
      "recipes__styles.threadPreviewTitle": "recipes__styles.threadPreviewTitle",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "x1g2vprg",
      "fontWeight-k63SB2": "x1xlr1w8",
      "lineHeight-kLWn49": "xwn7fz2",
      "minWidth-k7Eaqz": "xeuugli",
      "overflowWrap-kHjlTd": "xj0a0fe",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:473"
    },
    threadPreviewState: {
      "recipes__styles.threadPreviewState": "recipes__styles.threadPreviewState",
      "backgroundColor-kWkggS": "x1ahhr0g",
      "borderColor-kVAM5u": "xvn16rh",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "x4j61rs",
      "flexShrink-kmuXW": "x2lah0s",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "padding-kmVPX3": "x18juh3m",
      "textTransform-kP9fke": "xtvhhri",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:481"
    },
    threadPreviewTiming: {
      "recipes__styles.threadPreviewTiming": "recipes__styles.threadPreviewTiming",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "lineHeight-kLWn49": "xfrs9s4",
      "margin-kogj98": "xe6w4ck",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:494"
    },
    threadPreviewDivider: {
      "recipes__styles.threadPreviewDivider": "recipes__styles.threadPreviewDivider",
      "borderTopColor-kLZC3w": "xxxrwdy",
      "borderTopStyle-kPef9Z": "x13fuv20",
      "borderTopWidth-kEafiO": "x178xt8z",
      "margin-kogj98": "x14mnh3j",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:501"
    },
    threadPreviewGrid: {
      "recipes__styles.threadPreviewGrid": "recipes__styles.threadPreviewGrid",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "x18clois",
      "gridTemplateColumns-kumcoG": "x1hxcnyl",
      "margin-kogj98": "x1ghz6dp",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:507"
    },
    threadPreviewLabel: {
      "recipes__styles.threadPreviewLabel": "recipes__styles.threadPreviewLabel",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "margin-kogj98": "x1ghz6dp",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:513"
    },
    threadPreviewValue: {
      "recipes__styles.threadPreviewValue": "recipes__styles.threadPreviewValue",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "x1cup61c",
      "margin-kogj98": "x1ghz6dp",
      "minWidth-k7Eaqz": "xeuugli",
      "overflow-kVQacm": "xb3r6kr",
      "textOverflow-kg5iWk": "xlyipyv",
      "whiteSpace-khDVqt": "xuxw1ft",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:519"
    },
    threadAttention: {
      "recipes__styles.threadAttention": "recipes__styles.threadAttention",
      "borderRadius-kaIpWk": "x1rlkpou",
      "boxSizing-kB7OPa": "x9f619",
      "flex-kUk6DE": "x3psx0u",
      "height-kZKoxP": "xdk7pt",
      "width-kzqmXN": "x1xc55vz",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:529"
    },
    threadAttentionRunning: {
      "recipes__styles.threadAttentionRunning": "recipes__styles.threadAttentionRunning",
      "animationDuration-k44tkh": "xegkacw",
      "animationIterationCount-ko0y90": "xa4qsjk",
      "animationName-kKVMdj": "x1ka1v4i",
      "animationTimingFunction-kyAemX": "x1esw782",
      "borderBottomColor-kL6WhQ": "x1ws6nkb",
      "borderLeftColor-kaZRDh": "x656nhc",
      "borderRightColor-k26BEO": "x1sft1f",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderTopColor-kLZC3w": "x1mkelun",
      "borderWidth-kMzoRj": "xvndefy",
      "@media (prefers-reduced-motion: reduce)_animationName-kjO2d4": "x1aquc0h",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:538"
    },
    threadAttentionUnread: {
      "recipes__styles.threadAttentionUnread": "recipes__styles.threadAttentionUnread",
      "backgroundColor-kWkggS": "xisamgg",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:556"
    },
    threadAttentionUnreadFailed: {
      "recipes__styles.threadAttentionUnreadFailed": "recipes__styles.threadAttentionUnreadFailed",
      "backgroundColor-kWkggS": "xfiqc0o",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:561"
    },
    threadActionButton: {
      "recipes__styles.threadActionButton": "recipes__styles.threadActionButton",
      "backgroundColor-kWkggS": "xjbqb8w x1xbp5r9",
      "borderColor-kVAM5u": "x9r1u3d x16znfdb",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xo854b3 x1f0c75h",
      "cursor-kkrTdU": "x1ypdohk",
      "fontFamily-kMv6JI": "xjb2p0i",
      "fontSize-kGuDYH": "x9b3uko",
      "minHeight-kAzted": "x7hwdi7",
      "outline-kI3sdo": "xtyp3i9",
      "padding-kmVPX3": "x1m3ybwc",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:564"
    },
    threadMenuPanel: {
      "recipes__styles.threadMenuPanel": "recipes__styles.threadMenuPanel",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x1yi43by",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "boxShadow-kGVxlE": "xjdkkca",
      "minWidth-k7Eaqz": "x1fvg1xb",
      "padding-kmVPX3": "xfawy5m",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:580"
    },
    threadTagRegionHeader: {
      "recipes__styles.threadTagRegionHeader": "recipes__styles.threadTagRegionHeader",
      "alignItems-kGNEyG": "x1pha0wt",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x167g77z",
      "justifyContent-kjj79g": "x1qughib",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:590"
    },
    threadTagRegionTitle: {
      "recipes__styles.threadTagRegionTitle": "recipes__styles.threadTagRegionTitle",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "x9b3uko",
      "fontWeight-k63SB2": "x1xlr1w8",
      "letterSpacing-kb6lSQ": "x1dgsrnt",
      "textTransform-kP9fke": "xtvhhri",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:596"
    },
    threadTagList: {
      "recipes__styles.threadTagList": "recipes__styles.threadTagList",
      "display-k1xSpc": "x78zum5",
      "flexWrap-kwnvtZ": "x1a02dak",
      "gap-kOIVth": "x1jnr06f",
      "marginTop-keoZOQ": "x7r5mf7",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:603"
    },
    threadTag: {
      "recipes__styles.threadTag": "recipes__styles.threadTag",
      "alignItems-kGNEyG": "x6s0dn4",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "display-k1xSpc": "x3nfvp2",
      "fontFamily-kMv6JI": "xjb2p0i",
      "fontSize-kGuDYH": "x9b3uko",
      "gap-kOIVth": "x1ed6fcf",
      "lineHeight-kLWn49": "x1u7k74",
      "maxWidth-ks0D6T": "x193iq5w",
      "padding-kmVPX3": "x1dumkz1",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:609"
    },
    threadTagLabel: {
      "recipes__styles.threadTagLabel": "recipes__styles.threadTagLabel",
      "overflow-kVQacm": "xb3r6kr",
      "textOverflow-kg5iWk": "xlyipyv",
      "whiteSpace-khDVqt": "xuxw1ft",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:622"
    },
    threadTagRemove: {
      "recipes__styles.threadTagRemove": "recipes__styles.threadTagRemove",
      "backgroundColor-kWkggS": "xjbqb8w",
      "borderStyle-ksu8eU": "xng3xce",
      "color-kMwMTN": "x1heor9g",
      "cursor-kkrTdU": "x1ypdohk",
      "fontSize-kGuDYH": "x9b3uko",
      "lineHeight-kLWn49": "xo5v014",
      "padding-kmVPX3": "x1rdwyez",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:627"
    },
    threadTagOverflow: {
      "recipes__styles.threadTagOverflow": "recipes__styles.threadTagOverflow",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "x9b3uko",
      "padding-kmVPX3": "xbsehbd",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:636"
    },
    threadTagGray: {
      "recipes__styles.threadTagGray": "recipes__styles.threadTagGray",
      "backgroundColor-kWkggS": "x1ttc42c",
      "borderColor-kVAM5u": "x3m1fhv",
      "color-kMwMTN": "xo854b3",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:641"
    },
    threadTagRed: {
      "recipes__styles.threadTagRed": "recipes__styles.threadTagRed",
      "backgroundColor-kWkggS": "xdknhm1",
      "borderColor-kVAM5u": "x3unyxx",
      "color-kMwMTN": "xhlxirx",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:642"
    },
    threadTagOrange: {
      "recipes__styles.threadTagOrange": "recipes__styles.threadTagOrange",
      "backgroundColor-kWkggS": "xzur3x9",
      "borderColor-kVAM5u": "x1rnp7q2",
      "color-kMwMTN": "x15u823f",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:643"
    },
    threadTagGreen: {
      "recipes__styles.threadTagGreen": "recipes__styles.threadTagGreen",
      "backgroundColor-kWkggS": "x1ahhr0g",
      "borderColor-kVAM5u": "x1kqwip6",
      "color-kMwMTN": "x4j61rs",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:644"
    },
    threadTagBlue: {
      "recipes__styles.threadTagBlue": "recipes__styles.threadTagBlue",
      "backgroundColor-kWkggS": "xdhltx3",
      "borderColor-kVAM5u": "xkeelil",
      "color-kMwMTN": "x7xlkyz",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:645"
    },
    threadTagPurple: {
      "recipes__styles.threadTagPurple": "recipes__styles.threadTagPurple",
      "backgroundColor-kWkggS": "x1qru5d7",
      "borderColor-kVAM5u": "x15e1s9o",
      "color-kMwMTN": "x11pqodi",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:646"
    },
    threadTagEmpty: {
      "recipes__styles.threadTagEmpty": "recipes__styles.threadTagEmpty",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "x9b3uko",
      "fontStyle-kKX8nH": "x1k4tb9n",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:647"
    },
    threadTagEdit: {
      "recipes__styles.threadTagEdit": "recipes__styles.threadTagEdit",
      "backgroundColor-kWkggS": "xjbqb8w",
      "borderStyle-ksu8eU": "xng3xce",
      "color-kMwMTN": "x4j61rs",
      "cursor-kkrTdU": "x1ypdohk",
      "flexShrink-kmuXW": "x2lah0s",
      "fontFamily-kMv6JI": "xjb2p0i",
      "fontSize-kGuDYH": "x9b3uko",
      "padding-kmVPX3": "x1717udv",
      "textDecorationLine-kMnn75": "xujl8zx",
      "textUnderlineOffset-kcSHmL": "xrys4gj",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:652"
    },
    threadTagEditor: {
      "recipes__styles.threadTagEditor": "recipes__styles.threadTagEditor",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "x1j9xkj6",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:664"
    },
    threadTagEditorList: {
      "recipes__styles.threadTagEditorList": "recipes__styles.threadTagEditorList",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "x195vfkc",
      "listStyle-kB88ic": "xe8uvvx",
      "margin-kogj98": "x1ghz6dp",
      "maxHeight-kskxy": "xl5ka8d",
      "overflowY-kORKVm": "x1odjw0f",
      "padding-kmVPX3": "x1717udv",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:669"
    },
    threadTagEditorRow: {
      "recipes__styles.threadTagEditorRow": "recipes__styles.threadTagEditorRow",
      "alignItems-kGNEyG": "x6s0dn4",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "color-kMwMTN": "xzam3hi",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x17d4w8g",
      "fontSize-kGuDYH": "x9b3uko",
      "minWidth-k7Eaqz": "xeuugli",
      "padding-kmVPX3": "xbsehbd",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:679"
    },
    threadTagEditorRowSelected: {
      "recipes__styles.threadTagEditorRowSelected": "recipes__styles.threadTagEditorRowSelected",
      "backgroundColor-kWkggS": "x1ttc42c",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:689"
    },
    threadTagEditorToggle: {
      "recipes__styles.threadTagEditorToggle": "recipes__styles.threadTagEditorToggle",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "xjbqb8w",
      "borderStyle-ksu8eU": "xng3xce",
      "color-kMwMTN": "x1heor9g",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x3nfvp2",
      "flexShrink-kmuXW": "xs83m0k",
      "fontFamily-kMv6JI": "xjb2p0i",
      "gap-kOIVth": "x1nejdyq",
      "maxWidth-ks0D6T": "x193iq5w",
      "minWidth-k7Eaqz": "xeuugli",
      "padding-kmVPX3": "x1717udv",
      "textAlign-k9WMMc": "xdpxx8g",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:692"
    },
    threadTagEditorToggleBox: {
      "recipes__styles.threadTagEditorToggleBox": "recipes__styles.threadTagEditorToggleBox",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "flexShrink-kmuXW": "x2lah0s",
      "height-kZKoxP": "x18gnavp",
      "width-kzqmXN": "x1fxhmyf",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:709"
    },
    threadTagEditorToggleOff: {
      "recipes__styles.threadTagEditorToggleOff": "recipes__styles.threadTagEditorToggleOff",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x1yi43by",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:717"
    },
    threadTagEditorToggleOn: {
      "recipes__styles.threadTagEditorToggleOn": "recipes__styles.threadTagEditorToggleOn",
      "backgroundColor-kWkggS": "xisamgg",
      "borderColor-kVAM5u": "x1kqwip6",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:718"
    },
    threadTagEditorActions: {
      "recipes__styles.threadTagEditorActions": "recipes__styles.threadTagEditorActions",
      "display-k1xSpc": "x78zum5",
      "flexShrink-kmuXW": "x2lah0s",
      "gap-kOIVth": "x1nejdyq",
      "marginLeft-koQZXg": "x8x9d4c",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:719"
    },
    threadTagEditorAction: {
      "recipes__styles.threadTagEditorAction": "recipes__styles.threadTagEditorAction",
      "backgroundColor-kWkggS": "xjbqb8w",
      "borderStyle-ksu8eU": "xng3xce",
      "color-kMwMTN": "xo854b3",
      "cursor-kkrTdU": "x1ypdohk",
      "fontFamily-kMv6JI": "xjb2p0i",
      "fontSize-kGuDYH": "x9b3uko",
      "padding-kmVPX3": "x1717udv",
      "textDecorationLine-kMnn75": "xujl8zx",
      "textUnderlineOffset-kcSHmL": "xrys4gj",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:725"
    },
    threadTagEditorRename: {
      "recipes__styles.threadTagEditorRename": "recipes__styles.threadTagEditorRename",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x1nejdyq",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:736"
    },
    threadTagEditorInput: {
      "recipes__styles.threadTagEditorInput": "recipes__styles.threadTagEditorInput",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "xjb2p0i",
      "fontSize-kGuDYH": "x9b3uko",
      "minHeight-kAzted": "x50cjq",
      "minWidth-k7Eaqz": "xeuugli",
      "padding-kmVPX3": "x18juh3m",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:742"
    },
    threadTagEditorSave: {
      "recipes__styles.threadTagEditorSave": "recipes__styles.threadTagEditorSave",
      "backgroundColor-kWkggS": "xisamgg",
      "borderColor-kVAM5u": "x1kqwip6",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "x8qahuj",
      "cursor-kkrTdU": "x1ypdohk",
      "flexShrink-kmuXW": "x2lah0s",
      "fontFamily-kMv6JI": "xjb2p0i",
      "fontSize-kGuDYH": "x9b3uko",
      "padding-kmVPX3": "x10ed91l",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:756"
    },
    threadTagEditorCancel: {
      "recipes__styles.threadTagEditorCancel": "recipes__styles.threadTagEditorCancel",
      "backgroundColor-kWkggS": "xjbqb8w",
      "borderStyle-ksu8eU": "xng3xce",
      "color-kMwMTN": "xo854b3",
      "cursor-kkrTdU": "x1ypdohk",
      "flexShrink-kmuXW": "x2lah0s",
      "fontFamily-kMv6JI": "xjb2p0i",
      "fontSize-kGuDYH": "x9b3uko",
      "padding-kmVPX3": "x1717udv",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:769"
    },
    threadTagEditorConfirm: {
      "recipes__styles.threadTagEditorConfirm": "recipes__styles.threadTagEditorConfirm",
      "alignItems-kGNEyG": "x6s0dn4",
      "color-kMwMTN": "xhlxirx",
      "display-k1xSpc": "x78zum5",
      "flexWrap-kwnvtZ": "x1a02dak",
      "fontSize-kGuDYH": "x9b3uko",
      "gap-kOIVth": "x17d4w8g",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:779"
    },
    threadTagEditorConfirmDelete: {
      "recipes__styles.threadTagEditorConfirmDelete": "recipes__styles.threadTagEditorConfirmDelete",
      "backgroundColor-kWkggS": "xp2euoe",
      "borderColor-kVAM5u": "x3unyxx",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "x8qahuj",
      "cursor-kkrTdU": "x1ypdohk",
      "fontFamily-kMv6JI": "xjb2p0i",
      "fontSize-kGuDYH": "x9b3uko",
      "padding-kmVPX3": "x10ed91l",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:788"
    },
    threadTagEditorConfirmCancel: {
      "recipes__styles.threadTagEditorConfirmCancel": "recipes__styles.threadTagEditorConfirmCancel",
      "backgroundColor-kWkggS": "xjbqb8w",
      "borderStyle-ksu8eU": "xng3xce",
      "color-kMwMTN": "xo854b3",
      "cursor-kkrTdU": "x1ypdohk",
      "fontFamily-kMv6JI": "xjb2p0i",
      "fontSize-kGuDYH": "x9b3uko",
      "padding-kmVPX3": "x1717udv",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:800"
    },
    threadTagEditorEmpty: {
      "recipes__styles.threadTagEditorEmpty": "recipes__styles.threadTagEditorEmpty",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "x9b3uko",
      "margin-kogj98": "x1ghz6dp",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:809"
    },
    threadTagCreate: {
      "recipes__styles.threadTagCreate": "recipes__styles.threadTagCreate",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "x1nejdyq",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:814"
    },
    threadTagCreateRow: {
      "recipes__styles.threadTagCreateRow": "recipes__styles.threadTagCreateRow",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x1nejdyq",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:819"
    },
    threadTagCreateInput: {
      "recipes__styles.threadTagCreateInput": "recipes__styles.threadTagCreateInput",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xzam3hi",
      "flex-kUk6DE": "x1iojvbi",
      "fontFamily-kMv6JI": "xjb2p0i",
      "fontSize-kGuDYH": "x9b3uko",
      "minHeight-kAzted": "x7hwdi7",
      "minWidth-k7Eaqz": "xeuugli",
      "padding-kmVPX3": "x1whlmpv",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:824"
    },
    threadTagCreateSubmit: {
      "recipes__styles.threadTagCreateSubmit": "recipes__styles.threadTagCreateSubmit",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x1yi43by",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xzam3hi",
      "cursor-kkrTdU": "x1ypdohk",
      "fontFamily-kMv6JI": "xjb2p0i",
      "fontSize-kGuDYH": "x9b3uko",
      "padding-kmVPX3": "xdqdrvq",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:838"
    },
    threadTagColorRow: {
      "recipes__styles.threadTagColorRow": "recipes__styles.threadTagColorRow",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x17d4w8g",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:851"
    },
    threadTagColorLabel: {
      "recipes__styles.threadTagColorLabel": "recipes__styles.threadTagColorLabel",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "x9b3uko",
      "letterSpacing-kb6lSQ": "x1vyo3qp",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:856"
    },
    threadTagColors: {
      "recipes__styles.threadTagColors": "recipes__styles.threadTagColors",
      "display-k1xSpc": "x3nfvp2",
      "gap-kOIVth": "x1jnr06f",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:861"
    },
    threadTagColorSwatch: {
      "recipes__styles.threadTagColorSwatch": "recipes__styles.threadTagColorSwatch",
      "borderRadius-kaIpWk": "x16rqkct",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "cursor-kkrTdU": "x1ypdohk",
      "flexShrink-kmuXW": "x2lah0s",
      "height-kZKoxP": "x1kpxq89",
      "padding-kmVPX3": "x1717udv",
      "width-kzqmXN": "xsmyaan",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:866"
    },
    threadTagColorSwatchGray: {
      "recipes__styles.threadTagColorSwatchGray": "recipes__styles.threadTagColorSwatchGray",
      "backgroundColor-kWkggS": "x1ttc42c",
      "borderColor-kVAM5u": "x3m1fhv",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:876"
    },
    threadTagColorSwatchRed: {
      "recipes__styles.threadTagColorSwatchRed": "recipes__styles.threadTagColorSwatchRed",
      "backgroundColor-kWkggS": "xdknhm1",
      "borderColor-kVAM5u": "x3unyxx",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:877"
    },
    threadTagColorSwatchOrange: {
      "recipes__styles.threadTagColorSwatchOrange": "recipes__styles.threadTagColorSwatchOrange",
      "backgroundColor-kWkggS": "xzur3x9",
      "borderColor-kVAM5u": "x1rnp7q2",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:878"
    },
    threadTagColorSwatchGreen: {
      "recipes__styles.threadTagColorSwatchGreen": "recipes__styles.threadTagColorSwatchGreen",
      "backgroundColor-kWkggS": "x1ahhr0g",
      "borderColor-kVAM5u": "x1kqwip6",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:879"
    },
    threadTagColorSwatchBlue: {
      "recipes__styles.threadTagColorSwatchBlue": "recipes__styles.threadTagColorSwatchBlue",
      "backgroundColor-kWkggS": "xdhltx3",
      "borderColor-kVAM5u": "xkeelil",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:880"
    },
    threadTagColorSwatchPurple: {
      "recipes__styles.threadTagColorSwatchPurple": "recipes__styles.threadTagColorSwatchPurple",
      "backgroundColor-kWkggS": "x1qru5d7",
      "borderColor-kVAM5u": "x15e1s9o",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:881"
    },
    threadTagColorSwatchSelected: {
      "recipes__styles.threadTagColorSwatchSelected": "recipes__styles.threadTagColorSwatchSelected",
      "outlineColor-kjBf7l": "xitaufd",
      "outlineOffset-kInvED": "x1y3gkto",
      "outlineStyle-k3XXqK": "xaatb59",
      "outlineWidth-kMeerF": "x1qgsegg",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:883"
    },
    threadTagLimitNote: {
      "recipes__styles.threadTagLimitNote": "recipes__styles.threadTagLimitNote",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "x9b3uko",
      "margin-kogj98": "x1ghz6dp",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:889"
    },
    threadTagError: {
      "recipes__styles.threadTagError": "recipes__styles.threadTagError",
      "color-kMwMTN": "xhlxirx",
      "fontSize-kGuDYH": "x9b3uko",
      "margin-kogj98": "x1ghz6dp",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:894"
    },
    threadTagFilterSurface: {
      "recipes__styles.threadTagFilterSurface": "recipes__styles.threadTagFilterSurface",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "x17d4w8g",
      "gridColumn-kBCFzs": "x1osaytk",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:899"
    },
    threadTagFilterTrigger: {
      "recipes__styles.threadTagFilterTrigger": "recipes__styles.threadTagFilterTrigger",
      "alignItems-kGNEyG": "x6s0dn4",
      "alignSelf-kSGwAc": "xqcrz7y",
      "backgroundColor-kWkggS": "xjbqb8w x1xbp5r9",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xo854b3",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x3nfvp2",
      "fontFamily-kMv6JI": "xjb2p0i",
      "fontSize-kGuDYH": "x9b3uko",
      "gap-kOIVth": "x1nejdyq",
      "padding-kmVPX3": "x8lhhth",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:906"
    },
    threadTagFilterCount: {
      "recipes__styles.threadTagFilterCount": "recipes__styles.threadTagFilterCount",
      "backgroundColor-kWkggS": "xisamgg",
      "borderRadius-kaIpWk": "x1e6avla",
      "color-kMwMTN": "x8qahuj",
      "fontSize-kGuDYH": "x9b3uko",
      "minWidth-k7Eaqz": "x6taa2c",
      "padding-kmVPX3": "xehqz9p",
      "textAlign-k9WMMc": "x2b8uid",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:922"
    },
    threadTagFilter: {
      "recipes__styles.threadTagFilter": "recipes__styles.threadTagFilter",
      "display-k1xSpc": "x78zum5",
      "flexWrap-kwnvtZ": "x1a02dak",
      "gap-kOIVth": "x1jnr06f",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:931"
    },
    threadTagFilterChip: {
      "recipes__styles.threadTagFilterChip": "recipes__styles.threadTagFilterChip",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "cursor-kkrTdU": "x1ypdohk",
      "fontFamily-kMv6JI": "xjb2p0i",
      "fontSize-kGuDYH": "x9b3uko",
      "padding-kmVPX3": "x10ed91l",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:936"
    },
    threadTagFilterChipIdle: {
      "recipes__styles.threadTagFilterChipIdle": "recipes__styles.threadTagFilterChipIdle",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x3m1fhv",
      "color-kMwMTN": "xo854b3",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:945"
    },
    threadTagFilterChipSelected: {
      "recipes__styles.threadTagFilterChipSelected": "recipes__styles.threadTagFilterChipSelected",
      "backgroundColor-kWkggS": "x1ahhr0g",
      "borderColor-kVAM5u": "x1kqwip6",
      "color-kMwMTN": "x4j61rs",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:946"
    },
    threadTagFilterClear: {
      "recipes__styles.threadTagFilterClear": "recipes__styles.threadTagFilterClear",
      "alignSelf-kSGwAc": "xqcrz7y",
      "backgroundColor-kWkggS": "xjbqb8w",
      "borderStyle-ksu8eU": "xng3xce",
      "color-kMwMTN": "xo854b3",
      "cursor-kkrTdU": "x1ypdohk",
      "fontFamily-kMv6JI": "xjb2p0i",
      "fontSize-kGuDYH": "x9b3uko",
      "padding-kmVPX3": "x1717udv",
      "textDecorationLine-kMnn75": "xujl8zx",
      "textUnderlineOffset-kcSHmL": "xrys4gj",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:951"
    },
    threadPreviewTags: {
      "recipes__styles.threadPreviewTags": "recipes__styles.threadPreviewTags",
      "borderTopColor-kLZC3w": "xxxrwdy",
      "borderTopStyle-kPef9Z": "x13fuv20",
      "borderTopWidth-kEafiO": "x178xt8z",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "x17d4w8g",
      "paddingTop-kLKAdn": "x889kno",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:963"
    },
    threadMenuTags: {
      "recipes__styles.threadMenuTags": "recipes__styles.threadMenuTags",
      "backgroundColor-kWkggS": "xjbqb8w x1xbp5r9",
      "borderColor-kVAM5u": "x9r1u3d x16znfdb",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xo854b3 x1f0c75h",
      "cursor-kkrTdU": "x1ypdohk",
      "fontFamily-kMv6JI": "xjb2p0i",
      "fontSize-kGuDYH": "x9b3uko",
      "minHeight-kAzted": "x7hwdi7",
      "outline-kI3sdo": "xtyp3i9",
      "padding-kmVPX3": "x1m3ybwc",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:972"
    },
    mobileListHeader: {
      "recipes__styles.mobileListHeader": "recipes__styles.mobileListHeader",
      "alignItems-kGNEyG": "x6s0dn4",
      "borderBottomColor-kL6WhQ": "xu964pa",
      "borderBottomStyle-kfdmCh": "xxdu08m",
      "borderBottomWidth-kt9PQ7": "x2x41l1",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x1v2ro7d",
      "justifyContent-kjj79g": "x1qughib",
      "marginBottom-k1K539": "xod5an3",
      "padding-kmVPX3": "xkewg9e",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:986"
    },
    mobileHeadingGroup: {
      "recipes__styles.mobileHeadingGroup": "recipes__styles.mobileHeadingGroup",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:997"
    },
    mobileCount: {
      "recipes__styles.mobileCount": "recipes__styles.mobileCount",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "x18xktdw",
      "margin-kogj98": "x1pz56wa",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1000"
    },
    mobileNewButton: {
      "recipes__styles.mobileNewButton": "recipes__styles.mobileNewButton",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "xisamgg",
      "borderColor-kVAM5u": "x1kqwip6",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xzn77dy",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x3nfvp2",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "xz46xeh",
      "fontWeight-k63SB2": "x1xlr1w8",
      "height-kZKoxP": "x5kalc8",
      "justifyContent-kjj79g": "xl56j7k",
      "minWidth-k7Eaqz": "x4m7ku4",
      "padding-kmVPX3": "xhwt3jn",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1005"
    },
    mobileFiltersShell: {
      "recipes__styles.mobileFiltersShell": "recipes__styles.mobileFiltersShell",
      "borderBottomColor-kL6WhQ": "x1ws6nkb",
      "borderBottomStyle-kfdmCh": "x1q0q8m5",
      "borderBottomWidth-kt9PQ7": "xso031l",
      "marginBottom-k1K539": "xod5an3",
      "paddingBottom-kGO01o": "xsag5q8",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1023"
    },
    mobileFilters: {
      "recipes__styles.mobileFilters": "recipes__styles.mobileFilters",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "x167g77z",
      "gridTemplateColumns-kumcoG": "xnby9oq",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1030"
    },
    mobileField: {
      "recipes__styles.mobileField": "recipes__styles.mobileField",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x1yi43by",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "boxSizing-kB7OPa": "x9f619",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "xjb2p0i",
      "fontSize-kGuDYH": "x1cup61c",
      "minHeight-kAzted": "x141feeh",
      "minWidth-k7Eaqz": "xeuugli",
      "outline-kI3sdo": "xtyp3i9",
      "outlineOffset-kInvED": "x13iak60",
      "padding-kmVPX3": "xw7j2vy",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1035"
    },
    mobileThreadList: {
      "recipes__styles.mobileThreadList": "recipes__styles.mobileThreadList",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "x883omv",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1052"
    },
    mobileThreadGroup: {
      "recipes__styles.mobileThreadGroup": "recipes__styles.mobileThreadGroup",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1057"
    },
    mobileThreadGroupToggle: {
      "recipes__styles.mobileThreadGroupToggle": "recipes__styles.mobileThreadGroupToggle",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "xjbqb8w x1xbp5r9",
      "borderColor-kVAM5u": "xqt0086",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xzam3hi",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x167g77z",
      "minHeight-kAzted": "xgujvf1",
      "minWidth-k7Eaqz": "xeuugli",
      "outline-kI3sdo": "xtyp3i9",
      "outlineOffset-kInvED": "x7s97pk",
      "padding-kmVPX3": "x12s40zk",
      "textAlign-k9WMMc": "xdpxx8g",
      "flex-kUk6DE": "x98rzlu",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1060"
    },
    mobileThreadGroupLabel: {
      "recipes__styles.mobileThreadGroupLabel": "recipes__styles.mobileThreadGroupLabel",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "xgpeb6w",
      "fontWeight-k63SB2": "x1xlr1w8",
      "lineHeight-kLWn49": "x132q4wb",
      "minWidth-k7Eaqz": "xeuugli",
      "overflow-kVQacm": "xb3r6kr",
      "textOverflow-kg5iWk": "xlyipyv",
      "whiteSpace-khDVqt": "xuxw1ft",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1079"
    },
    mobileThreadGroupItems: {
      "recipes__styles.mobileThreadGroupItems": "recipes__styles.mobileThreadGroupItems",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "x1j9xkj6",
      "marginTop-keoZOQ": "x1rhet7l",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1089"
    },
    mobileThreadCardShell: {
      "recipes__styles.mobileThreadCardShell": "recipes__styles.mobileThreadCardShell",
      "minWidth-k7Eaqz": "xeuugli",
      "position-kVAEAm": "x1n2onr6",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1095"
    },
    mobileThreadCard: {
      "recipes__styles.mobileThreadCard": "recipes__styles.mobileThreadCard",
      "backgroundColor-kWkggS": "xbfg7vj xse5a22",
      "borderColor-kVAM5u": "xqt0086 x1lpyp08",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "boxSizing-kB7OPa": "x9f619",
      "color-kMwMTN": "xzam3hi",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x1lliihq",
      "fontWeight-k63SB2": "x1s688f",
      "minWidth-k7Eaqz": "xeuugli",
      "outlineColor-kjBf7l": "x4blgkx",
      "paddingBottom-kGO01o": "xxbrewl",
      "paddingLeft-kE3dHu": "xf18ygs x15r5vhk",
      "paddingRight-kpe85a": "x1o8a8up",
      "paddingTop-kLKAdn": "xzi3mdb",
      "textAlign-k9WMMc": "xdpxx8g",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1099"
    },
    mobileThreadTree: {
      "recipes__styles.mobileThreadTree": "recipes__styles.mobileThreadTree",
      "display-k1xSpc": "x1lliihq",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1125"
    },
    mobileThreadBranchChildren: {
      "recipes__styles.mobileThreadBranchChildren": "recipes__styles.mobileThreadBranchChildren",
      "borderLeftColor-kaZRDh": "xry6n3d",
      "borderLeftStyle-k4WBpm": "x19ypqd9",
      "borderLeftWidth-kZ1KPB": "xe0pwq",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "x1j9xkj6",
      "marginLeft-koQZXg": "xcco8mr",
      "marginTop-keoZOQ": "x1rhet7l",
      "paddingLeft-kE3dHu": "xyms1uu",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1129"
    },
    mobileBranchAttention: {
      "recipes__styles.mobileBranchAttention": "recipes__styles.mobileBranchAttention",
      "opacity-kSiTet": "xf9vgkq",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1140"
    },
    mobileThreadTitleRow: {
      "recipes__styles.mobileThreadTitleRow": "recipes__styles.mobileThreadTitleRow",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x1j9xkj6",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1143"
    },
    mobileThreadTitle: {
      "recipes__styles.mobileThreadTitle": "recipes__styles.mobileThreadTitle",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "x1jvydc1",
      "lineHeight-kLWn49": "x132q4wb",
      "margin-kogj98": "x1ghz6dp",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1149"
    },
    mobileThreadMeta: {
      "recipes__styles.mobileThreadMeta": "recipes__styles.mobileThreadMeta",
      "color-kMwMTN": "xo854b3",
      "display-k1xSpc": "x78zum5",
      "flexWrap-kwnvtZ": "x1a02dak",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "gap-kOIVth": "xzgdlkz",
      "lineHeight-kLWn49": "x1xfvgam",
      "marginTop-keoZOQ": "x1k70j0n",
      "overflow-kVQacm": "xb3r6kr",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1156"
    },
    mobileThreadAction: {
      "recipes__styles.mobileThreadAction": "recipes__styles.mobileThreadAction",
      "backgroundColor-kWkggS": "xq0kyp4 xfyv0b1",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xo854b3",
      "cursor-kkrTdU": "x1ypdohk",
      "fontFamily-kMv6JI": "xjb2p0i",
      "fontSize-kGuDYH": "x18xktdw",
      "minHeight-kAzted": "x21xpn4",
      "outline-kI3sdo": "xtyp3i9",
      "padding-kmVPX3": "x1u11clr",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1167"
    },
    mobileEmpty: {
      "recipes__styles.mobileEmpty": "recipes__styles.mobileEmpty",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x1yi43by",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "xbsl7fq",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xo854b3",
      "padding-kmVPX3": "x15wra9c",
      "textAlign-k9WMMc": "x2b8uid",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1181"
    },
    mobileFolioConversation: {
      "recipes__styles.mobileFolioConversation": "recipes__styles.mobileFolioConversation",
      "gap-kOIVth": "x1af02g3",
      "padding-kmVPX3": "x1tdhcf5",
      "scrollbarGutter-kZ7BSC": "x24f09q",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1191"
    },
    mobileFolioUserMessage: {
      "recipes__styles.mobileFolioUserMessage": "recipes__styles.mobileFolioUserMessage",
      "maxWidth-ks0D6T": "x1k5yvld",
      "padding-kmVPX3": "xg95sts",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1196"
    },
    mobileFolioText: {
      "recipes__styles.mobileFolioText": "recipes__styles.mobileFolioText",
      "fontSize-kGuDYH": "xgpeb6w",
      "lineHeight-kLWn49": "x1dbl2gt",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1200"
    },
    mobileFolioComposer: {
      "recipes__styles.mobileFolioComposer": "recipes__styles.mobileFolioComposer",
      "padding-kmVPX3": "xd35vpe",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1204"
    },
    mobileFolioComposerInput: {
      "recipes__styles.mobileFolioComposerInput": "recipes__styles.mobileFolioComposerInput",
      "fontSize-kGuDYH": "x1g2vprg",
      "minHeight-kAzted": "xvkrg5o",
      "padding-kmVPX3": "x1uzaqoa",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1207"
    },
    folioTitleRoot: {
      "recipes__styles.folioTitleRoot": "recipes__styles.folioTitleRoot",
      "backgroundColor-kWkggS": "xjbqb8w",
      "borderStyle-ksu8eU": "xng3xce",
      "flex-kUk6DE": "x98rzlu",
      "minWidth-k7Eaqz": "xeuugli",
      "padding-kmVPX3": "x1717udv",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1212"
    },
    folioTitleRow: {
      "recipes__styles.folioTitleRow": "recipes__styles.folioTitleRow",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1219"
    },
    folioTitleView: {
      "recipes__styles.folioTitleView": "recipes__styles.folioTitleView",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x167g77z",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1224"
    },
    folioTitle: {
      "recipes__styles.folioTitle": "recipes__styles.folioTitle",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "xosj86m",
      "fontWeight-k63SB2": "x1s688f",
      "lineHeight-kLWn49": "x1uo3zyz",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1230"
    },
    folioMeta: {
      "recipes__styles.folioMeta": "recipes__styles.folioMeta",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "letterSpacing-kb6lSQ": "x3gc2hl",
      "marginTop-keoZOQ": "x1k70j0n",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1237"
    },
    folioIconButton: {
      "recipes__styles.folioIconButton": "recipes__styles.folioIconButton",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "xfyv0b1",
      "borderColor-kVAM5u": "x16znfdb",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xo854b3",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x3nfvp2",
      "justifyContent-kjj79g": "xl56j7k",
      "minHeight-kAzted": "x1rz828m",
      "minWidth-k7Eaqz": "x17s4nb9",
      "padding-kmVPX3": "x14odnwx",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1244"
    },
    folioEditForm: {
      "recipes__styles.folioEditForm": "recipes__styles.folioEditForm",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x17d4w8g",
      "maxWidth-ks0D6T": "xapjn7j",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1259"
    },
    folioTitleInput: {
      "recipes__styles.folioTitleInput": "recipes__styles.folioTitleInput",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x1yi43by",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xzam3hi",
      "flex-kUk6DE": "x98rzlu",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "x1g2vprg",
      "minWidth-k7Eaqz": "xeuugli",
      "outline-kI3sdo": "xtyp3i9",
      "padding-kmVPX3": "x8lhhth",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1266"
    },
    folioBehaviorList: {
      "recipes__styles.folioBehaviorList": "recipes__styles.folioBehaviorList",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "flexWrap-kwnvtZ": "x1a02dak",
      "gap-kOIVth": "x1nejdyq",
      "marginTop-keoZOQ": "x1rhet7l",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1280"
    },
    folioBehaviorLabel: {
      "recipes__styles.folioBehaviorLabel": "recipes__styles.folioBehaviorLabel",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "letterSpacing-kb6lSQ": "x9pfba7",
      "textTransform-kP9fke": "xtvhhri",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1287"
    },
    folioBehaviorChip: {
      "recipes__styles.folioBehaviorChip": "recipes__styles.folioBehaviorChip",
      "backgroundColor-kWkggS": "x1ahhr0g",
      "borderColor-kVAM5u": "x1kqwip6",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "x4j61rs",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "padding-kmVPX3": "x1987f1p",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1294"
    },
    folioConversation: {
      "recipes__styles.folioConversation": "recipes__styles.folioConversation",
      "backgroundColor-kWkggS": "xbfg7vj",
      "display-k1xSpc": "x78zum5",
      "flex-kUk6DE": "x98rzlu",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "xaobbuh",
      "height-kZKoxP": "x5yr21d",
      "minHeight-kAzted": "x2lwn1j",
      "overflowY-kORKVm": "x1odjw0f",
      "overscrollBehavior-kZeWKH": "xish69e",
      "padding-kmVPX3": "xipw60m",
      "scrollbarGutter-kZ7BSC": "x185mbhu",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1305"
    },
    folioEmpty: {
      "recipes__styles.folioEmpty": "recipes__styles.folioEmpty",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "xosj86m",
      "margin-kogj98": "x1bpp3o7",
      "padding-kmVPX3": "x1ukjkzj",
      "textAlign-k9WMMc": "x2b8uid",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1318"
    },
    folioConversationLoading: {
      "recipes__styles.folioConversationLoading": "recipes__styles.folioConversationLoading",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "x1v2ro7d",
      "margin-kogj98": "x1bpp3o7",
      "maxWidth-ks0D6T": "x1lwm3bp",
      "padding-kmVPX3": "x1m8ls7q",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1326"
    },
    folioConversationLoadingMark: {
      "recipes__styles.folioConversationLoadingMark": "recipes__styles.folioConversationLoadingMark",
      "animationName-kKVMdj": "x1ka1v4i",
      "animationDuration-k44tkh": "xemfg65",
      "animationIterationCount-ko0y90": "xa4qsjk",
      "animationTimingFunction-kyAemX": "x1esw782",
      "borderBottomColor-kL6WhQ": "x117hk62",
      "borderLeftColor-kaZRDh": "x10yqhqv",
      "borderRadius-kaIpWk": "x16rqkct",
      "borderRightColor-k26BEO": "x1sft1f",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderTopColor-kLZC3w": "xxxrwdy",
      "borderWidth-kMzoRj": "xdh2fpr",
      "height-kZKoxP": "x17rw0jw",
      "width-kzqmXN": "x17z2i9w",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1336"
    },
    folioConversationLoadingCopy: {
      "recipes__styles.folioConversationLoadingCopy": "recipes__styles.folioConversationLoadingCopy",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "xz46xeh",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1354"
    },
    folioConversationLoadingSkeleton: {
      "recipes__styles.folioConversationLoadingSkeleton": "recipes__styles.folioConversationLoadingSkeleton",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "xmmi0ta",
      "marginTop-keoZOQ": "x1ok221b",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1359"
    },
    folioConversationLoadingLine: {
      "recipes__styles.folioConversationLoadingLine": "recipes__styles.folioConversationLoadingLine",
      "backgroundColor-kWkggS": "x2g18bg",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "height-kZKoxP": "xegnrdp",
      "opacity-kSiTet": "x1ks1olk",
      "width-kzqmXN": "xh8yej3 x1dy25vx x1e1mmkr xl9wob8",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1366"
    },
    folioConversationError: {
      "recipes__styles.folioConversationError": "recipes__styles.folioConversationError",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "xdknhm1",
      "borderColor-kVAM5u": "x3unyxx",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xhlxirx",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "x167g77z",
      "margin-kogj98": "x1bpp3o7",
      "maxWidth-ks0D6T": "xq2pcee",
      "padding-kmVPX3": "xmbxx08",
      "textAlign-k9WMMc": "x2b8uid",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1378"
    },
    folioConversationErrorRetry: {
      "recipes__styles.folioConversationErrorRetry": "recipes__styles.folioConversationErrorRetry",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x3unyxx",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xhlxirx",
      "cursor-kkrTdU": "x1ypdohk",
      "fontFamily-kMv6JI": "xmsun05",
      "marginTop-keoZOQ": "x1gslohp",
      "padding-kmVPX3": "xhrpmxf",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1394"
    },
    folioUserMessage: {
      "recipes__styles.folioUserMessage": "recipes__styles.folioUserMessage",
      "--user-actions-opacity": "xf2rqc0 x1kuaay6 x1judctb",
      "--user-actions-pointer-events": "x6p5803 x16vuwb5 x12yxbid",
      "backgroundColor-kWkggS": "x1ahhr0g",
      "borderColor-kVAM5u": "xvn16rh",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "marginLeft-koQZXg": "x8x9d4c",
      "maxWidth-ks0D6T": "x119zljq",
      "outline-kI3sdo": "x3kuvkz",
      "outlineOffset-kInvED": "x1cm8ssg",
      "padding-kmVPX3": "x1gqud3g",
      "position-kVAEAm": "x1n2onr6",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1406"
    },
    folioUserMessageActions: {
      "recipes__styles.folioUserMessageActions": "recipes__styles.folioUserMessageActions",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "marginTop-keoZOQ": "xdj266r",
      "opacity-kSiTet": "xyjje10",
      "pointerEvents-kfzvcC": "x1q1dr86",
      "position-kVAEAm": "x10l6tqk",
      "right-kCIrl2": "x1qb1y8o",
      "top-k87sOh": "x1lg0oad",
      "transitionDuration-kIyJzY": "xcfkz4t",
      "transitionProperty-k1ekBW": "x19991ni",
      "transitionTimingFunction-kAMwcw": "x9lcvmn",
      "zIndex-kY2c9j": "xzkaem6",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1429"
    },
    mobileFolioUserMessageActions: {
      "recipes__styles.mobileFolioUserMessageActions": "recipes__styles.mobileFolioUserMessageActions",
      "opacity-kSiTet": "x1hc1fzr",
      "pointerEvents-kfzvcC": "x67bb7w",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1443"
    },
    folioUserActionMenu: {
      "recipes__styles.folioUserActionMenu": "recipes__styles.folioUserActionMenu",
      "position-kVAEAm": "x1n2onr6",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1447"
    },
    folioUserActionTrigger: {
      "recipes__styles.folioUserActionTrigger": "recipes__styles.folioUserActionTrigger",
      "alignItems-kGNEyG": "x6s0dn4",
      "appearance-kysU6D": "xjyslct",
      "backgroundColor-kWkggS": "xbfg7vj xfyv0b1",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderRadius-kaIpWk": "x16rqkct",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xo854b3",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x3nfvp2",
      "height-kZKoxP": "xd7y6wv",
      "justifyContent-kjj79g": "xl56j7k",
      "listStyle-kB88ic": "xe8uvvx",
      "outline-kI3sdo": "xtyp3i9",
      "outlineOffset-kInvED": "x13iak60",
      "padding-kmVPX3": "x1717udv",
      "width-kzqmXN": "x23j0i4",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1450"
    },
    folioUserActionPanel: {
      "recipes__styles.folioUserActionPanel": "recipes__styles.folioUserActionPanel",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x1yi43by",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "boxShadow-kGVxlE": "xjdkkca",
      "minWidth-k7Eaqz": "xoifl8l",
      "padding-kmVPX3": "xfawy5m",
      "position-kVAEAm": "x10l6tqk",
      "right-kCIrl2": "x3m8u43",
      "top-k87sOh": "x6eb32v",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1469"
    },
    folioUserActionItem: {
      "recipes__styles.folioUserActionItem": "recipes__styles.folioUserActionItem",
      "backgroundColor-kWkggS": "xjbqb8w xfyv0b1",
      "borderWidth-kMzoRj": "xc342km",
      "color-kMwMTN": "xzam3hi",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x1lliihq",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "outline-kI3sdo": "xtyp3i9",
      "padding-kmVPX3": "xup17s2",
      "textAlign-k9WMMc": "xdpxx8g",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1482"
    },
    folioTruncateOverlay: {
      "recipes__styles.folioTruncateOverlay": "recipes__styles.folioTruncateOverlay",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "x1ixf6sa",
      "display-k1xSpc": "x78zum5",
      "inset-kpwlN0": "x10a8y8t",
      "justifyContent-kjj79g": "xl56j7k",
      "padding-kmVPX3": "x1qhigcl",
      "position-kVAEAm": "xixxii4",
      "zIndex-kY2c9j": "x13tdkmf",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1495"
    },
    folioTruncatePanel: {
      "recipes__styles.folioTruncatePanel": "recipes__styles.folioTruncatePanel",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x1yi43by",
      "borderRadius-kaIpWk": "x1a8t66s",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "boxShadow-kGVxlE": "x1op9wgr",
      "maxWidth-ks0D6T": "xq2pcee",
      "padding-kmVPX3": "xp9y95v",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1505"
    },
    folioTruncateTitle: {
      "recipes__styles.folioTruncateTitle": "recipes__styles.folioTruncateTitle",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "x1g2vprg",
      "margin-kogj98": "x1ghz6dp",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1516"
    },
    folioTruncateMessage: {
      "recipes__styles.folioTruncateMessage": "recipes__styles.folioTruncateMessage",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "x1cup61c",
      "lineHeight-kLWn49": "x1dbl2gt",
      "marginBottom-k1K539": "xieb3on",
      "marginTop-keoZOQ": "x1anpbxc",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1522"
    },
    folioTruncateActions: {
      "recipes__styles.folioTruncateActions": "recipes__styles.folioTruncateActions",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "xmmi0ta",
      "justifyContent-kjj79g": "x13a6bvl",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1529"
    },
    folioTruncateCancel: {
      "recipes__styles.folioTruncateCancel": "recipes__styles.folioTruncateCancel",
      "backgroundColor-kWkggS": "xbfg7vj xfyv0b1",
      "borderColor-kVAM5u": "x1yi43by",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xzam3hi",
      "cursor-kkrTdU": "x1ypdohk",
      "fontSize-kGuDYH": "x1cup61c",
      "padding-kmVPX3": "x1hq6iwc",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1534"
    },
    folioTruncateSubmit: {
      "recipes__styles.folioTruncateSubmit": "recipes__styles.folioTruncateSubmit",
      "backgroundColor-kWkggS": "xp2euoe x1bypwgs",
      "borderColor-kVAM5u": "x3unyxx",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xzn77dy",
      "cursor-kkrTdU": "x1ypdohk",
      "fontSize-kGuDYH": "x1cup61c",
      "fontWeight-k63SB2": "x1xlr1w8",
      "padding-kmVPX3": "x1hq6iwc",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1545"
    },
    folioUserImages: {
      "recipes__styles.folioUserImages": "recipes__styles.folioUserImages",
      "display-k1xSpc": "x78zum5",
      "flexWrap-kwnvtZ": "x1a02dak",
      "gap-kOIVth": "xmmi0ta",
      "marginBottom-k1K539": "xyorhqc",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1557"
    },
    folioUserImageThumb: {
      "recipes__styles.folioUserImageThumb": "recipes__styles.folioUserImageThumb",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "x1jnr06f",
      "maxWidth-ks0D6T": "x15gq3tw",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1563"
    },
    folioUserImage: {
      "recipes__styles.folioUserImage": "recipes__styles.folioUserImage",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "height-kZKoxP": "x14nwjz3",
      "objectFit-kVIFPx": "xl1xv1r",
      "width-kzqmXN": "x29ncy0",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1570"
    },
    folioUserImageFallback: {
      "recipes__styles.folioUserImageFallback": "recipes__styles.folioUserImageFallback",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xo854b3",
      "display-k1xSpc": "x78zum5",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "height-kZKoxP": "x14nwjz3",
      "justifyContent-kjj79g": "xl56j7k",
      "objectFit-kVIFPx": "xl1xv1r",
      "width-kzqmXN": "x29ncy0",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1580"
    },
    folioUserImageName: {
      "recipes__styles.folioUserImageName": "recipes__styles.folioUserImageName",
      "color-kMwMTN": "xo854b3",
      "display-k1xSpc": "x1lliihq",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "maxWidth-ks0D6T": "x15gq3tw",
      "overflow-kVQacm": "xb3r6kr",
      "textOverflow-kg5iWk": "xlyipyv",
      "whiteSpace-khDVqt": "xuxw1ft",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1596"
    },
    folioAssistantMessage: {
      "recipes__styles.folioAssistantMessage": "recipes__styles.folioAssistantMessage",
      "--message-actions-opacity": "xrfdtdt xk2ldo8 x1d8aefq",
      "--message-actions-pointer-events": "x11u0mlr xzrahgy x1yi7qqf",
      "backgroundColor-kWkggS": "xjbqb8w",
      "borderBottomColor-kL6WhQ": "x1ws6nkb",
      "borderBottomStyle-kfdmCh": "x1q0q8m5",
      "borderBottomWidth-kt9PQ7": "xso031l",
      "borderLeftStyle-k4WBpm": "x1b16gh4",
      "borderRadius-kaIpWk": "x2u8bby",
      "outline-kI3sdo": "xgqna3q",
      "outlineOffset-kInvED": "x1cm8ssg",
      "padding-kmVPX3": "x1daosiw",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1606"
    },
    folioMessageContent: {
      "recipes__styles.folioMessageContent": "recipes__styles.folioMessageContent",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "x1jvydc1",
      "lineHeight-kLWn49": "xv9g4s7",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1631"
    },
    folioMessageStatus: {
      "recipes__styles.folioMessageStatus": "recipes__styles.folioMessageStatus",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "letterSpacing-kb6lSQ": "x1dgsrnt",
      "marginTop-keoZOQ": "x1xmf6yo",
      "textTransform-kP9fke": "xtvhhri",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1638"
    },
    folioInlineError: {
      "recipes__styles.folioInlineError": "recipes__styles.folioInlineError",
      "color-kMwMTN": "xhlxirx",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "xz46xeh",
      "lineHeight-kLWn49": "x1evy7pa",
      "marginTop-keoZOQ": "x1xmf6yo",
      "whiteSpace-khDVqt": "x126k92a",
      "wordBreak-kTgw9": "x13faqbe",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1646"
    },
    folioInlineErrorDetail: {
      "recipes__styles.folioInlineErrorDetail": "recipes__styles.folioInlineErrorDetail",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "lineHeight-kLWn49": "x1evy7pa",
      "marginTop-keoZOQ": "x1gslohp",
      "whiteSpace-khDVqt": "x126k92a",
      "wordBreak-kTgw9": "x13faqbe",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1655"
    },
    folioMarkdownContent: {
      "recipes__styles.folioMarkdownContent": "recipes__styles.folioMarkdownContent",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "x1jvydc1",
      "lineHeight-kLWn49": "xv9g4s7",
      "whiteSpace-khDVqt": "xeaf4i8",
      "wordBreak-kTgw9": "x13faqbe",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1664"
    },
    folioMarkdownParagraph: {
      "recipes__styles.folioMarkdownParagraph": "recipes__styles.folioMarkdownParagraph",
      "margin-kogj98": "x8o5f6s",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1673"
    },
    folioMarkdownHeading1: {
      "recipes__styles.folioMarkdownHeading1": "recipes__styles.folioMarkdownHeading1",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "x1pvqxga",
      "fontWeight-k63SB2": "x1s688f",
      "lineHeight-kLWn49": "x1u7k74",
      "margin-kogj98": "xaumwlq",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1676"
    },
    folioMarkdownHeading2: {
      "recipes__styles.folioMarkdownHeading2": "recipes__styles.folioMarkdownHeading2",
      "borderBottomColor-kL6WhQ": "x1ws6nkb",
      "borderBottomStyle-kfdmCh": "x1q0q8m5",
      "borderBottomWidth-kt9PQ7": "xso031l",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "xypbdpq",
      "fontWeight-k63SB2": "x1s688f",
      "lineHeight-kLWn49": "x132q4wb",
      "margin-kogj98": "xhn726v",
      "paddingBottom-kGO01o": "xjkvuk6",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1684"
    },
    folioMarkdownHeading3: {
      "recipes__styles.folioMarkdownHeading3": "recipes__styles.folioMarkdownHeading3",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "x19d36u7",
      "fontWeight-k63SB2": "x1xlr1w8",
      "lineHeight-kLWn49": "xwn7fz2",
      "margin-kogj98": "xd79spw",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1696"
    },
    folioMarkdownHeading4: {
      "recipes__styles.folioMarkdownHeading4": "recipes__styles.folioMarkdownHeading4",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "xyeytgb",
      "fontWeight-k63SB2": "xuv8nkb",
      "letterSpacing-kb6lSQ": "x9pfba7",
      "lineHeight-kLWn49": "x37zpob",
      "margin-kogj98": "x1a5p0yu",
      "textTransform-kP9fke": "xtvhhri",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1704"
    },
    folioMarkdownUnorderedList: {
      "recipes__styles.folioMarkdownUnorderedList": "recipes__styles.folioMarkdownUnorderedList",
      "listStyleType-kH6xsr": "xtaz4m5",
      "margin-kogj98": "xb0mln7",
      "paddingLeft-kE3dHu": "xd3ty66",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1714"
    },
    folioMarkdownOrderedList: {
      "recipes__styles.folioMarkdownOrderedList": "recipes__styles.folioMarkdownOrderedList",
      "listStyleType-kH6xsr": "x3yw8vx",
      "margin-kogj98": "xb0mln7",
      "paddingLeft-kE3dHu": "xd3ty66",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1719"
    },
    folioMarkdownListItem: {
      "recipes__styles.folioMarkdownListItem": "recipes__styles.folioMarkdownListItem",
      "marginBottom-k1K539": "xu06os2",
      "paddingLeft-kE3dHu": "xj9uezu",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1724"
    },
    folioMarkdownQuote: {
      "recipes__styles.folioMarkdownQuote": "recipes__styles.folioMarkdownQuote",
      "backgroundColor-kWkggS": "x1u2x198",
      "borderLeftColor-kaZRDh": "x1hc7a2l",
      "borderLeftStyle-k4WBpm": "x19ypqd9",
      "borderLeftWidth-kZ1KPB": "xe0pwq",
      "color-kMwMTN": "xo854b3",
      "fontStyle-kKX8nH": "x1k4tb9n",
      "margin-kogj98": "x1gz1zie",
      "padding-kmVPX3": "xzlze7p",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1728"
    },
    folioMarkdownLink: {
      "recipes__styles.folioMarkdownLink": "recipes__styles.folioMarkdownLink",
      "color-kMwMTN": "x4j61rs",
      "textDecorationLine-kMnn75": "xujl8zx",
      "textDecorationThickness-kNySMw": "xyi4chj",
      "textUnderlineOffset-kcSHmL": "xrys4gj",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1738"
    },
    folioMarkdownPre: {
      "recipes__styles.folioMarkdownPre": "recipes__styles.folioMarkdownPre",
      "backgroundColor-kWkggS": "xtul5aa",
      "borderColor-kVAM5u": "x1yi43by",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "margin-kogj98": "x2jticl",
      "maxWidth-ks0D6T": "x193iq5w",
      "overflowX-kXHlph": "xw2csxc",
      "padding-kmVPX3": "x1u325tb",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1744"
    },
    folioMarkdownCode: {
      "recipes__styles.folioMarkdownCode": "recipes__styles.folioMarkdownCode",
      "backgroundColor-kWkggS": "x1ahhr0g",
      "borderColor-kVAM5u": "xvn16rh",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "x4j61rs",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x1dc4exh",
      "padding-kmVPX3": "x1nyoefi",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1755"
    },
    folioMarkdownCodeBlock: {
      "recipes__styles.folioMarkdownCodeBlock": "recipes__styles.folioMarkdownCodeBlock",
      "backgroundColor-kWkggS": "xjbqb8w",
      "borderStyle-ksu8eU": "xng3xce",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "xew6w6r",
      "lineHeight-kLWn49": "xqbw90o",
      "padding-kmVPX3": "x1717udv",
      "whiteSpace-khDVqt": "x1sdyfia",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1766"
    },
    folioMarkdownTable: {
      "recipes__styles.folioMarkdownTable": "recipes__styles.folioMarkdownTable",
      "borderCollapse-kLvRdT": "x1mwwwfo",
      "display-k1xSpc": "x1lliihq",
      "margin-kogj98": "xlc38mo",
      "maxWidth-ks0D6T": "x193iq5w",
      "overflowX-kXHlph": "xw2csxc",
      "width-kzqmXN": "xezivpi",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1776"
    },
    folioMarkdownTableHead: {
      "recipes__styles.folioMarkdownTableHead": "recipes__styles.folioMarkdownTableHead",
      "backgroundColor-kWkggS": "x1ttc42c",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1784"
    },
    folioMarkdownTableHeader: {
      "recipes__styles.folioMarkdownTableHeader": "recipes__styles.folioMarkdownTableHeader",
      "borderColor-kVAM5u": "x1yi43by",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "fontWeight-k63SB2": "xuv8nkb",
      "padding-kmVPX3": "x1qmqqgu",
      "textAlign-k9WMMc": "xdpxx8g",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1787"
    },
    folioMarkdownTableCell: {
      "recipes__styles.folioMarkdownTableCell": "recipes__styles.folioMarkdownTableCell",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "minWidth-k7Eaqz": "x1i9suas",
      "padding-kmVPX3": "x1qmqqgu",
      "textAlign-k9WMMc": "xdpxx8g",
      "verticalAlign-kXLuUW": "x16dsc37",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1798"
    },
    folioMarkdownRule: {
      "recipes__styles.folioMarkdownRule": "recipes__styles.folioMarkdownRule",
      "borderBottomStyle-kfdmCh": "x1sy0etr",
      "borderLeftStyle-k4WBpm": "x1b16gh4",
      "borderRightStyle-kSWEuD": "x11pwa6s",
      "borderTopColor-kLZC3w": "xi060kq",
      "borderTopStyle-kPef9Z": "x13fuv20",
      "borderTopWidth-kEafiO": "x178xt8z",
      "margin-kogj98": "x18bl9w9",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1807"
    },
    folioMarkdownStrong: {
      "recipes__styles.folioMarkdownStrong": "recipes__styles.folioMarkdownStrong",
      "color-kMwMTN": "xzam3hi",
      "fontWeight-k63SB2": "x1xlr1w8",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1816"
    },
    folioMarkdownEmphasis: {
      "recipes__styles.folioMarkdownEmphasis": "recipes__styles.folioMarkdownEmphasis",
      "color-kMwMTN": "xo854b3",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1820"
    },
    folioAuxRecord: {
      "recipes__styles.folioAuxRecord": "recipes__styles.folioAuxRecord",
      "backgroundColor-kWkggS": "x1u2x198",
      "borderBottomColor-kL6WhQ": "x1ws6nkb",
      "borderBottomStyle-kfdmCh": "x1q0q8m5",
      "borderBottomWidth-kt9PQ7": "xso031l",
      "borderRadius-kaIpWk": "x2u8bby",
      "borderTopColor-kLZC3w": "xxxrwdy",
      "borderTopStyle-kPef9Z": "x13fuv20",
      "borderTopWidth-kEafiO": "x178xt8z",
      "margin-kogj98": "xuam002",
      "outline-kI3sdo": "xt0gb3i",
      "outlineOffset-kInvED": "x1cm8ssg",
      "padding-kmVPX3": "x12s40zk",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1823"
    },
    folioAuxLabel: {
      "recipes__styles.folioAuxLabel": "recipes__styles.folioAuxLabel",
      "color-kMwMTN": "x4j61rs",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "fontWeight-k63SB2": "xuv8nkb",
      "letterSpacing-kb6lSQ": "x1g5djsm",
      "marginBottom-k1K539": "xu06os2",
      "textTransform-kP9fke": "xtvhhri",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1837"
    },
    folioAuxBody: {
      "recipes__styles.folioAuxBody": "recipes__styles.folioAuxBody",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "xz46xeh",
      "lineHeight-kLWn49": "x1evy7pa",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1846"
    },
    folioAuxText: {
      "recipes__styles.folioAuxText": "recipes__styles.folioAuxText",
      "whiteSpace-khDVqt": "x126k92a",
      "wordBreak-kTgw9": "x13faqbe",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1852"
    },
    folioAuxMeta: {
      "recipes__styles.folioAuxMeta": "recipes__styles.folioAuxMeta",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "marginTop-keoZOQ": "x1ok221b",
      "wordBreak-kTgw9": "x13faqbe",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1856"
    },
    folioErrorRecord: {
      "recipes__styles.folioErrorRecord": "recipes__styles.folioErrorRecord",
      "backgroundColor-kWkggS": "xdknhm1",
      "borderColor-kVAM5u": "x3unyxx",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xhlxirx",
      "outline-kI3sdo": "x679aen",
      "outlineOffset-kInvED": "x1cm8ssg",
      "padding-kmVPX3": "x6yrr3s",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1863"
    },
    folioErrorLabel: {
      "recipes__styles.folioErrorLabel": "recipes__styles.folioErrorLabel",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "fontWeight-k63SB2": "xuv8nkb",
      "letterSpacing-kb6lSQ": "x1g5djsm",
      "marginBottom-k1K539": "xzueoph",
      "textTransform-kP9fke": "xtvhhri",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1874"
    },
    folioErrorText: {
      "recipes__styles.folioErrorText": "recipes__styles.folioErrorText",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "xz46xeh",
      "lineHeight-kLWn49": "x1evy7pa",
      "whiteSpace-khDVqt": "x126k92a",
      "wordBreak-kTgw9": "x13faqbe",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1882"
    },
    folioErrorSuggestion: {
      "recipes__styles.folioErrorSuggestion": "recipes__styles.folioErrorSuggestion",
      "borderTopColor-kLZC3w": "xel8dsn",
      "borderTopStyle-kPef9Z": "x13fuv20",
      "borderTopWidth-kEafiO": "x178xt8z",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "x1cup61c",
      "lineHeight-kLWn49": "x1evy7pa",
      "marginTop-keoZOQ": "x1xmf6yo",
      "paddingTop-kLKAdn": "xm7lytj",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1889"
    },
    folioCatalogRecord: {
      "recipes__styles.folioCatalogRecord": "recipes__styles.folioCatalogRecord",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x1yi43by",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "outline-kI3sdo": "xt0gb3i",
      "outlineOffset-kInvED": "x1cm8ssg",
      "padding-kmVPX3": "x1u325tb",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1899"
    },
    folioCatalogHeader: {
      "recipes__styles.folioCatalogHeader": "recipes__styles.folioCatalogHeader",
      "alignItems-kGNEyG": "x1pha0wt",
      "borderBottomColor-kL6WhQ": "x1ws6nkb",
      "borderBottomStyle-kfdmCh": "x1q0q8m5",
      "borderBottomWidth-kt9PQ7": "xso031l",
      "display-k1xSpc": "x78zum5",
      "flexWrap-kwnvtZ": "x1a02dak",
      "gap-kOIVth": "xbc5af1",
      "marginBottom-k1K539": "x1e56ztr",
      "paddingBottom-kGO01o": "x1ykpatu",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1909"
    },
    folioCatalogTitle: {
      "recipes__styles.folioCatalogTitle": "recipes__styles.folioCatalogTitle",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "x1jvydc1",
      "fontWeight-k63SB2": "x1xlr1w8",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1920"
    },
    folioCatalogQuery: {
      "recipes__styles.folioCatalogQuery": "recipes__styles.folioCatalogQuery",
      "color-kMwMTN": "x4j61rs",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1926"
    },
    folioCatalogList: {
      "recipes__styles.folioCatalogList": "recipes__styles.folioCatalogList",
      "display-k1xSpc": "xrvj5dj",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1931"
    },
    folioCatalogItem: {
      "recipes__styles.folioCatalogItem": "recipes__styles.folioCatalogItem",
      "borderBottomColor-kL6WhQ": "x1ws6nkb",
      "borderBottomStyle-kfdmCh": "x1q0q8m5",
      "borderBottomWidth-kt9PQ7": "xso031l",
      "padding-kmVPX3": "x1gwsi4x",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1934"
    },
    folioCatalogItemId: {
      "recipes__styles.folioCatalogItemId": "recipes__styles.folioCatalogItemId",
      "color-kMwMTN": "x4j61rs",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "fontWeight-k63SB2": "xuv8nkb",
      "wordBreak-kTgw9": "x13faqbe",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1940"
    },
    folioCatalogItemMeta: {
      "recipes__styles.folioCatalogItemMeta": "recipes__styles.folioCatalogItemMeta",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "marginTop-keoZOQ": "x7r5mf7",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1947"
    },
    folioCatalogReason: {
      "recipes__styles.folioCatalogReason": "recipes__styles.folioCatalogReason",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "x1cup61c",
      "lineHeight-kLWn49": "x1evy7pa",
      "marginTop-keoZOQ": "x1ok221b",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1953"
    },
    folioCatalogEmpty: {
      "recipes__styles.folioCatalogEmpty": "recipes__styles.folioCatalogEmpty",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "x1cup61c",
      "padding-kmVPX3": "x1gwsi4x",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1960"
    },
    folioCatalogFooter: {
      "recipes__styles.folioCatalogFooter": "recipes__styles.folioCatalogFooter",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "marginTop-keoZOQ": "x1xmf6yo",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1966"
    },
    folioThinking: {
      "recipes__styles.folioThinking": "recipes__styles.folioThinking",
      "backgroundColor-kWkggS": "x1u2x198",
      "borderBottomColor-kL6WhQ": "x1ws6nkb",
      "borderBottomStyle-kfdmCh": "x1q0q8m5",
      "borderBottomWidth-kt9PQ7": "xso031l",
      "borderRadius-kaIpWk": "x2u8bby",
      "borderTopColor-kLZC3w": "xxxrwdy",
      "borderTopStyle-kPef9Z": "x13fuv20",
      "borderTopWidth-kEafiO": "x178xt8z",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "xz46xeh",
      "lineHeight-kLWn49": "x1dbl2gt",
      "marginBottom-k1K539": "x1sfzahb",
      "padding-kmVPX3": "x12s40zk",
      "whiteSpace-khDVqt": "x126k92a",
      "wordBreak-kTgw9": "x13faqbe",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1972"
    },
    folioTokenInfo: {
      "recipes__styles.folioTokenInfo": "recipes__styles.folioTokenInfo",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "letterSpacing-kb6lSQ": "x1yf5rgg",
      "marginTop-keoZOQ": "xzbgwbi",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1990"
    },
    folioMessageActions: {
      "recipes__styles.folioMessageActions": "recipes__styles.folioMessageActions",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x17d4w8g",
      "justifyContent-kjj79g": "x13a6bvl",
      "marginTop-keoZOQ": "x1xmf6yo",
      "opacity-kSiTet": "x1i6iqpf",
      "pointerEvents-kfzvcC": "x13o6vyb",
      "position-kVAEAm": "x1uhb9sk",
      "transitionDuration-kIyJzY": "xcfkz4t",
      "transitionProperty-k1ekBW": "x19991ni",
      "transitionTimingFunction-kAMwcw": "x9lcvmn",
      "zIndex-kY2c9j": "xhtitgo",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:1997"
    },
    mobileFolioMessageActions: {
      "recipes__styles.mobileFolioMessageActions": "recipes__styles.mobileFolioMessageActions",
      "opacity-kSiTet": "x1hc1fzr",
      "pointerEvents-kfzvcC": "x67bb7w",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:2011"
    },
    folioCopyIcon: {
      "recipes__styles.folioCopyIcon": "recipes__styles.folioCopyIcon",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x3nfvp2",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:2015"
    },
    folioCopyConfirmationIcon: {
      "recipes__styles.folioCopyConfirmationIcon": "recipes__styles.folioCopyConfirmationIcon",
      "alignItems-kGNEyG": "x6s0dn4",
      "color-kMwMTN": "x4j61rs",
      "display-k1xSpc": "x3nfvp2",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:2019"
    },
    folioPhaseBadge: {
      "recipes__styles.folioPhaseBadge": "recipes__styles.folioPhaseBadge",
      "backgroundColor-kWkggS": "x1ttc42c",
      "borderColor-kVAM5u": "x1yi43by",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "fontWeight-k63SB2": "x1xlr1w8",
      "letterSpacing-kb6lSQ": "x9pfba7",
      "marginBottom-k1K539": "xfitlp5",
      "padding-kmVPX3": "x1987f1p",
      "textTransform-kP9fke": "xtvhhri",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:2024"
    },
    folioActionButton: {
      "recipes__styles.folioActionButton": "recipes__styles.folioActionButton",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "xfyv0b1",
      "borderColor-kVAM5u": "x16znfdb",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xo854b3",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x3nfvp2",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "justifyContent-kjj79g": "xl56j7k",
      "minHeight-kAzted": "xe0p6wg",
      "minWidth-k7Eaqz": "x1264ykn",
      "opacity-kSiTet": "xwq05k6",
      "padding-kmVPX3": "x1whlmpv",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:2039"
    },
    folioRetryButton: {
      "recipes__styles.folioRetryButton": "recipes__styles.folioRetryButton",
      "backgroundColor-kWkggS": "xisamgg",
      "borderColor-kVAM5u": "x1kqwip6",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "x8qahuj",
      "cursor-kkrTdU": "x1ypdohk",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "marginTop-keoZOQ": "xzbgwbi",
      "padding-kmVPX3": "x1jmcyos",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:2057"
    },
    folioTool: {
      "recipes__styles.folioTool": "recipes__styles.folioTool",
      "backgroundColor-kWkggS": "x1ttc42c",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "outline-kI3sdo": "x1vgedyu",
      "outlineOffset-kInvED": "x1cm8ssg",
      "padding-kmVPX3": "x6yrr3s",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:2070"
    },
    folioToolHeader: {
      "recipes__styles.folioToolHeader": "recipes__styles.folioToolHeader",
      "alignItems-kGNEyG": "x1pha0wt",
      "borderBottomColor-kL6WhQ": "x1ws6nkb",
      "borderBottomStyle-kfdmCh": "x1q0q8m5",
      "borderBottomWidth-kt9PQ7": "xso031l",
      "display-k1xSpc": "x78zum5",
      "marginBottom-k1K539": "x1e56ztr",
      "minWidth-k7Eaqz": "xeuugli",
      "paddingBottom-kGO01o": "x1ykpatu",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:2080"
    },
    folioToolHeaderMain: {
      "recipes__styles.folioToolHeaderMain": "recipes__styles.folioToolHeaderMain",
      "alignItems-kGNEyG": "x1pha0wt",
      "display-k1xSpc": "x78zum5",
      "flexWrap-kwnvtZ": "x1a02dak",
      "gap-kOIVth": "x1j9xkj6",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:2090"
    },
    folioToolTitle: {
      "recipes__styles.folioToolTitle": "recipes__styles.folioToolTitle",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "xyeytgb",
      "fontWeight-k63SB2": "xuv8nkb",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:2097"
    },
    folioToolDuration: {
      "recipes__styles.folioToolDuration": "recipes__styles.folioToolDuration",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "fontWeight-k63SB2": "x1xlr1w8",
      "padding-kmVPX3": "x1987f1p",
      "whiteSpace-khDVqt": "xuxw1ft",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:2103"
    },
    folioToolSection: {
      "recipes__styles.folioToolSection": "recipes__styles.folioToolSection",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "marginTop-keoZOQ": "x1rhet7l",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:2116"
    },
    folioToolSectionToggle: {
      "recipes__styles.folioToolSectionToggle": "recipes__styles.folioToolSectionToggle",
      "backgroundColor-kWkggS": "xfyv0b1",
      "borderStyle-ksu8eU": "xng3xce",
      "color-kMwMTN": "x4j61rs",
      "cursor-kkrTdU": "x1ypdohk",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "fontWeight-k63SB2": "xuv8nkb",
      "letterSpacing-kb6lSQ": "x9pfba7",
      "padding-kmVPX3": "x1qmqqgu",
      "textAlign-k9WMMc": "xdpxx8g",
      "textTransform-kP9fke": "xtvhhri",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:2124"
    },
    folioToolSectionContent: {
      "recipes__styles.folioToolSectionContent": "recipes__styles.folioToolSectionContent",
      "borderTopColor-kLZC3w": "xxxrwdy",
      "borderTopStyle-kPef9Z": "x13fuv20",
      "borderTopWidth-kEafiO": "x178xt8z",
      "padding-kmVPX3": "xe8ttls",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:2138"
    },
    folioToolData: {
      "recipes__styles.folioToolData": "recipes__styles.folioToolData",
      "backgroundColor-kWkggS": "xm5wyw8",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "overflow-kVQacm": "xysyzu8",
      "padding-kmVPX3": "xw7j2vy",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:2144"
    },
    folioToolDataLabel: {
      "recipes__styles.folioToolDataLabel": "recipes__styles.folioToolDataLabel",
      "color-kMwMTN": "x4j61rs",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "fontWeight-k63SB2": "xuv8nkb",
      "letterSpacing-kb6lSQ": "x9pfba7",
      "marginBottom-k1K539": "xzueoph",
      "textTransform-kP9fke": "xtvhhri",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:2153"
    },
    folioToolCode: {
      "recipes__styles.folioToolCode": "recipes__styles.folioToolCode",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "xew6w6r",
      "lineHeight-kLWn49": "xqbw90o",
      "margin-kogj98": "x1ghz6dp",
      "whiteSpace-khDVqt": "x126k92a",
      "wordBreak-kTgw9": "x13faqbe",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:2162"
    },
    folioToolDiff: {
      "recipes__styles.folioToolDiff": "recipes__styles.folioToolDiff",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "x167g77z",
      "gridTemplateColumns-kumcoG": "xcrp9iq",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:2171"
    },
    folioDiffEnhancementStatus: {
      "recipes__styles.folioDiffEnhancementStatus": "recipes__styles.folioDiffEnhancementStatus",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "letterSpacing-kb6lSQ": "x1vyo3qp",
      "marginBottom-k1K539": "xzueoph",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:2176"
    },
    folioSyntaxDiff: {
      "recipes__styles.folioSyntaxDiff": "recipes__styles.folioSyntaxDiff",
      "backgroundColor-kWkggS": "xm5wyw8",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "xng3xce",
      "borderWidth-kMzoRj": "xmkeg23",
      "overflowX-kXHlph": "xw2csxc",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:2183"
    },
    folioSyntaxDiffHead: {
      "recipes__styles.folioSyntaxDiffHead": "recipes__styles.folioSyntaxDiffHead",
      "backgroundColor-kWkggS": "x1ttc42c",
      "color-kMwMTN": "xo854b3",
      "display-k1xSpc": "xrvj5dj",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "fontWeight-k63SB2": "xuv8nkb",
      "gridTemplateColumns-kumcoG": "xnby9oq",
      "letterSpacing-kb6lSQ": "x9pfba7",
      "padding-kmVPX3": "x1jmcyos",
      "textTransform-kP9fke": "xtvhhri",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:2191"
    },
    folioSyntaxDiffRow: {
      "recipes__styles.folioSyntaxDiffRow": "recipes__styles.folioSyntaxDiffRow",
      "borderTopColor-kLZC3w": "xxxrwdy",
      "borderTopStyle-kPef9Z": "x1ejq31n",
      "borderTopWidth-kEafiO": "x178xt8z",
      "display-k1xSpc": "xrvj5dj",
      "gridTemplateColumns-kumcoG": "xnby9oq",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:2203"
    },
    folioSyntaxDiffCell: {
      "recipes__styles.folioSyntaxDiffCell": "recipes__styles.folioSyntaxDiffCell",
      "borderRightColor-k26BEO": "x1sft1f",
      "borderRightStyle-kSWEuD": "x11pwa6s",
      "borderRightWidth-kWqL5O": "xs1s249",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "xew6w6r",
      "lineHeight-kLWn49": "xqbw90o",
      "margin-kogj98": "x1ghz6dp",
      "minWidth-k7Eaqz": "xeuugli",
      "overflowWrap-kHjlTd": "xj0a0fe",
      "padding-kmVPX3": "xbjd7y",
      "whiteSpace-khDVqt": "x126k92a",
      "wordBreak-kTgw9": "x13faqbe",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:2210"
    },
    folioSyntaxDiffHeader: {
      "recipes__styles.folioSyntaxDiffHeader": "recipes__styles.folioSyntaxDiffHeader",
      "backgroundColor-kWkggS": "x1ttc42c",
      "borderTopColor-kLZC3w": "xxxrwdy",
      "borderTopStyle-kPef9Z": "x1ejq31n",
      "borderTopWidth-kEafiO": "x178xt8z",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "fontWeight-k63SB2": "x1xlr1w8",
      "padding-kmVPX3": "x8h5oo0",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:2225"
    },
    folioSyntaxDiffEllipsis: {
      "recipes__styles.folioSyntaxDiffEllipsis": "recipes__styles.folioSyntaxDiffEllipsis",
      "borderTopColor-kLZC3w": "xxxrwdy",
      "borderTopStyle-kPef9Z": "x1ejq31n",
      "borderTopWidth-kEafiO": "x178xt8z",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "xyeytgb",
      "padding-kmVPX3": "xbjd7y",
      "textAlign-k9WMMc": "x2b8uid",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:2236"
    },
    folioSyntaxDiffAdd: {
      "recipes__styles.folioSyntaxDiffAdd": "recipes__styles.folioSyntaxDiffAdd",
      "backgroundColor-kWkggS": "x1ahhr0g",
      "color-kMwMTN": "x4j61rs",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:2246"
    },
    folioSyntaxDiffRemove: {
      "recipes__styles.folioSyntaxDiffRemove": "recipes__styles.folioSyntaxDiffRemove",
      "backgroundColor-kWkggS": "xdknhm1",
      "color-kMwMTN": "xhlxirx",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:2250"
    },
    folioSyntaxDiffChange: {
      "recipes__styles.folioSyntaxDiffChange": "recipes__styles.folioSyntaxDiffChange",
      "backgroundColor-kWkggS": "xzur3x9",
      "color-kMwMTN": "x15u823f",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:2254"
    },
    folioSyntaxDiffMeta: {
      "recipes__styles.folioSyntaxDiffMeta": "recipes__styles.folioSyntaxDiffMeta",
      "color-kMwMTN": "x7xlkyz",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:2258"
    },
    folioSyntaxDiffCyan: {
      "recipes__styles.folioSyntaxDiffCyan": "recipes__styles.folioSyntaxDiffCyan",
      "color-kMwMTN": "x7xlkyz",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:2261"
    },
    folioSyntaxDiffMuted: {
      "recipes__styles.folioSyntaxDiffMuted": "recipes__styles.folioSyntaxDiffMuted",
      "color-kMwMTN": "xo854b3",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:2264"
    },
    folioSyntaxDiffLineNumber: {
      "recipes__styles.folioSyntaxDiffLineNumber": "recipes__styles.folioSyntaxDiffLineNumber",
      "color-kMwMTN": "xo854b3",
      "userSelect-kfSwDN": "x87ps6o",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:2267"
    },
    folioReviewDiffToolbar: {
      "recipes__styles.folioReviewDiffToolbar": "recipes__styles.folioReviewDiffToolbar",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "x1ttc42c",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x883omv",
      "justifyContent-kjj79g": "x1qughib",
      "minHeight-kAzted": "xe0p6wg",
      "padding-kmVPX3": "x8h5oo0",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:2271"
    },
    folioReviewDiffFile: {
      "recipes__styles.folioReviewDiffFile": "recipes__styles.folioReviewDiffFile",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "xhv6frz",
      "fontWeight-k63SB2": "x1xlr1w8",
      "lineHeight-kLWn49": "x1ymj0o",
      "minWidth-k7Eaqz": "xeuugli",
      "overflow-kVQacm": "xb3r6kr",
      "textOverflow-kg5iWk": "xlyipyv",
      "whiteSpace-khDVqt": "xuxw1ft",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:2280"
    },
    folioReviewDiffToggleAll: {
      "recipes__styles.folioReviewDiffToggleAll": "recipes__styles.folioReviewDiffToggleAll",
      "backgroundColor-kWkggS": "xjbqb8w x6p8pi0",
      "borderRadius-kaIpWk": "x2u8bby",
      "borderStyle-ksu8eU": "xng3xce",
      "borderWidth-kMzoRj": "xc342km",
      "color-kMwMTN": "x4j61rs",
      "cursor-kkrTdU": "x1ypdohk",
      "flexShrink-kmuXW": "x2lah0s",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "fontWeight-k63SB2": "x1xlr1w8",
      "outline-kI3sdo": "xtyp3i9",
      "outlineOffset-kInvED": "x13iak60",
      "padding-kmVPX3": "x1jzfyzl",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:2291"
    },
    folioReviewDiffGap: {
      "recipes__styles.folioReviewDiffGap": "recipes__styles.folioReviewDiffGap",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "x1u2x198",
      "display-k1xSpc": "x78zum5",
      "justifyContent-kjj79g": "xl56j7k",
      "minHeight-kAzted": "xe0p6wg",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:2309"
    },
    folioReviewDiffGapButton: {
      "recipes__styles.folioReviewDiffGapButton": "recipes__styles.folioReviewDiffGapButton",
      "alignItems-kGNEyG": "x6s0dn4",
      "alignSelf-kSGwAc": "xkh2ocl",
      "backgroundColor-kWkggS": "xjbqb8w x6p8pi0",
      "borderRadius-kaIpWk": "x2u8bby",
      "borderStyle-ksu8eU": "xng3xce",
      "borderWidth-kMzoRj": "xc342km",
      "color-kMwMTN": "x4j61rs",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x78zum5",
      "justifyContent-kjj79g": "xl56j7k",
      "minWidth-k7Eaqz": "x17s4nb9",
      "outline-kI3sdo": "xtyp3i9",
      "outlineOffset-kInvED": "xhfxdjs",
      "padding-kmVPX3": "xdqdrvq",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:2316"
    },
    folioReviewDiffGapLabel: {
      "recipes__styles.folioReviewDiffGapLabel": "recipes__styles.folioReviewDiffGapLabel",
      "backgroundColor-kWkggS": "xjbqb8w",
      "borderRadius-kaIpWk": "x2u8bby",
      "borderStyle-ksu8eU": "xng3xce",
      "borderWidth-kMzoRj": "xc342km",
      "color-kMwMTN": "xo854b3",
      "cursor-kkrTdU": "x1ypdohk",
      "flex-kUk6DE": "x12lumcd",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "outline-kI3sdo": "xtyp3i9",
      "outlineOffset-kInvED": "xhfxdjs",
      "padding-kmVPX3": "xdqdrvq",
      "textAlign-k9WMMc": "x2b8uid",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:2335"
    },
    folioToolGroup: {
      "recipes__styles.folioToolGroup": "recipes__styles.folioToolGroup",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:2350"
    },
    folioToolGroupSummary: {
      "recipes__styles.folioToolGroupSummary": "recipes__styles.folioToolGroupSummary",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "x1u2x198",
      "color-kMwMTN": "x4j61rs",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x78zum5",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "fontWeight-k63SB2": "xuv8nkb",
      "gap-kOIVth": "x167g77z",
      "letterSpacing-kb6lSQ": "xwhmn0f",
      "outline-kI3sdo": "xtyp3i9",
      "outlineOffset-kInvED": "x7s97pk",
      "padding-kmVPX3": "x1q773pt",
      "textAlign-k9WMMc": "xdpxx8g",
      "textTransform-kP9fke": "xtvhhri",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:2355"
    },
    folioToolGroupLabel: {
      "recipes__styles.folioToolGroupLabel": "recipes__styles.folioToolGroupLabel",
      "flexShrink-kmuXW": "xs83m0k",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:2373"
    },
    folioToolGroupMeta: {
      "recipes__styles.folioToolGroupMeta": "recipes__styles.folioToolGroupMeta",
      "color-kMwMTN": "xo854b3",
      "fontWeight-k63SB2": "xk50ysn",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:2376"
    },
    folioToolGroupItems: {
      "recipes__styles.folioToolGroupItems": "recipes__styles.folioToolGroupItems",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "x167g77z",
      "padding-kmVPX3": "x1ica2du",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:2380"
    },
    folioCompactTool: {
      "recipes__styles.folioCompactTool": "recipes__styles.folioCompactTool",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "x1xqlerd",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderLeftColor-kaZRDh": "x656nhc x1oahhx4",
      "borderLeftWidth-kZ1KPB": "xe0pwq x7x6jat",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "display-k1xSpc": "x78zum5",
      "flexWrap-kwnvtZ": "x1a02dak",
      "gap-kOIVth": "x1j9xkj6",
      "padding-kmVPX3": "x2lkgqm",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:2388"
    },
    folioToolTop: {
      "recipes__styles.folioToolTop": "recipes__styles.folioToolTop",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "flex-kUk6DE": "x12lumcd",
      "gap-kOIVth": "x167g77z",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:2408"
    },
    folioStandaloneTool: {
      "recipes__styles.folioStandaloneTool": "recipes__styles.folioStandaloneTool",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "xjbqb8w xng4f5b",
      "borderLeftColor-kaZRDh": "xxm3rhz x1oahhx4",
      "borderLeftStyle-k4WBpm": "x19ypqd9",
      "borderLeftWidth-kZ1KPB": "x19sr0n1 x7x6jat",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "display-k1xSpc": "x78zum5",
      "flexWrap-kwnvtZ": "x1a02dak",
      "gap-kOIVth": "x1j9xkj6",
      "padding-kmVPX3": "x1ys2ahg",
      "transitionProperty-k1ekBW": "x15406qy",
      "transitionDuration-kIyJzY": "xcfkz4t",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:2420"
    },
    folioStandaloneToolGlyph: {
      "recipes__styles.folioStandaloneToolGlyph": "recipes__styles.folioStandaloneToolGlyph",
      "alignItems-kGNEyG": "x6s0dn4",
      "color-kMwMTN": "x4j61rs",
      "display-k1xSpc": "x3nfvp2",
      "flexShrink-kmuXW": "x2lah0s",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:2434"
    },
    folioStandaloneToolVerb: {
      "recipes__styles.folioStandaloneToolVerb": "recipes__styles.folioStandaloneToolVerb",
      "color-kMwMTN": "xzam3hi",
      "flexShrink-kmuXW": "x2lah0s",
      "fontSize-kGuDYH": "xyeytgb",
      "fontWeight-k63SB2": "xujcg47",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:2440"
    },
    folioStandaloneToolObject: {
      "recipes__styles.folioStandaloneToolObject": "recipes__styles.folioStandaloneToolObject",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "xyeytgb",
      "maxWidth-ks0D6T": "x193iq5w",
      "minWidth-k7Eaqz": "xeuugli",
      "overflow-kVQacm": "xb3r6kr",
      "textOverflow-kg5iWk": "xlyipyv",
      "whiteSpace-khDVqt": "xuxw1ft",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:2449"
    },
    folioToolActions: {
      "recipes__styles.folioToolActions": "recipes__styles.folioToolActions",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "flexShrink-kmuXW": "x2lah0s",
      "gap-kOIVth": "x195vfkc",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:2460"
    },
    folioToolImages: {
      "recipes__styles.folioToolImages": "recipes__styles.folioToolImages",
      "flexBasis-kCS8Yb": "x1l7klhg",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:2466"
    },
    folioToolSummary: {
      "recipes__styles.folioToolSummary": "recipes__styles.folioToolSummary",
      "color-kMwMTN": "xzam3hi",
      "flex-kUk6DE": "x98rzlu",
      "fontSize-kGuDYH": "xyeytgb",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:2469"
    },
    folioToolLabel: {
      "recipes__styles.folioToolLabel": "recipes__styles.folioToolLabel",
      "fontFamily-kMv6JI": "xmsun05",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:2475"
    },
    folioToolMeta: {
      "recipes__styles.folioToolMeta": "recipes__styles.folioToolMeta",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:2478"
    },
    folioToolToggle: {
      "recipes__styles.folioToolToggle": "recipes__styles.folioToolToggle",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "xjbqb8w xfyv0b1",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "color-kMwMTN": "xo854b3",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x3nfvp2",
      "flexShrink-kmuXW": "x2lah0s",
      "height-kZKoxP": "xmix8c7",
      "justifyContent-kjj79g": "xl56j7k",
      "marginLeft-koQZXg": "x11yfylt",
      "outline-kI3sdo": "xtyp3i9",
      "padding-kmVPX3": "x1717udv",
      "width-kzqmXN": "x1xp8n7a",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:2485"
    },
    folioToolArgText: {
      "recipes__styles.folioToolArgText": "recipes__styles.folioToolArgText",
      "fontFamily-kMv6JI": "x43irar",
      "fontSize-kGuDYH": "x1cup61c",
      "lineHeight-kLWn49": "x1dbl2gt",
      "whiteSpace-khDVqt": "x126k92a",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:2503"
    },
    folioToolContent: {
      "recipes__styles.folioToolContent": "recipes__styles.folioToolContent",
      "borderTopColor-kLZC3w": "xxxrwdy",
      "borderTopStyle-kPef9Z": "x13fuv20",
      "borderTopWidth-kEafiO": "x178xt8z",
      "flexBasis-kCS8Yb": "x1l7klhg",
      "marginTop-keoZOQ": "x7r5mf7",
      "padding-kmVPX3": "xdzhmzf",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:2509"
    },
    folioAnnotationTrigger: {
      "recipes__styles.folioAnnotationTrigger": "recipes__styles.folioAnnotationTrigger",
      "display-k1xSpc": "x78zum5",
      "alignItems-kGNEyG": "x6s0dn4",
      "gap-kOIVth": "x17d4w8g",
      "width-kzqmXN": "xezivpi",
      "padding-kmVPX3": "x9f0cxo",
      "backgroundColor-kWkggS": "xbfg7vj xfyv0b1",
      "borderColor-kVAM5u": "x1yi43by",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "x4j61rs",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "cursor-kkrTdU": "x1ypdohk",
      "outline-kI3sdo": "xtyp3i9",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:2517"
    },
    folioAnnotationItem: {
      "recipes__styles.folioAnnotationItem": "recipes__styles.folioAnnotationItem",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "x1ed6fcf",
      "width-kzqmXN": "xh8yej3",
      "padding-kmVPX3": "x1qmqqgu",
      "textAlign-k9WMMc": "x1yc453h",
      "backgroundColor-kWkggS": "xjbqb8w xfyv0b1",
      "borderWidth-kMzoRj": "xc342km",
      "borderRadius-kaIpWk": "x2u8bby",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "xif65rj",
      "lineHeight-kLWn49": "x37zpob",
      "overflowWrap-kHjlTd": "xj0a0fe",
      "cursor-kkrTdU": "x1ypdohk",
      "outline-kI3sdo": "xtyp3i9",
      "outlineOffset-kInvED": "x2ssjo2",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:2533"
    },
    folioAnnotationQuote: {
      "recipes__styles.folioAnnotationQuote": "recipes__styles.folioAnnotationQuote",
      "color-kMwMTN": "x4j61rs",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "whiteSpace-khDVqt": "xuxw1ft",
      "overflow-kVQacm": "xb3r6kr",
      "textOverflow-kg5iWk": "xlyipyv",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:2551"
    },
    folioConversationAnnotationDock: {
      "recipes__styles.folioConversationAnnotationDock": "recipes__styles.folioConversationAnnotationDock",
      "marginTop-keoZOQ": "x1k70j0n",
      "maxWidth-ks0D6T": "x193iq5w",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:2561"
    },
    folioConversationAnnotationList: {
      "recipes__styles.folioConversationAnnotationList": "recipes__styles.folioConversationAnnotationList",
      "marginTop-keoZOQ": "x1gslohp",
      "maxHeight-kskxy": "xbe37ce",
      "overflowY-kORKVm": "x1odjw0f",
      "overscrollBehavior-kZeWKH": "xish69e",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:2565"
    },
    folioAnnotationMarker: {
      "recipes__styles.folioAnnotationMarker": "recipes__styles.folioAnnotationMarker",
      "display-k1xSpc": "xrvj5dj",
      "placeItems-kgQiWS": "x1ku5rj1",
      "boxSizing-kB7OPa": "x9f619",
      "width-kzqmXN": "xvy4d1p",
      "height-kZKoxP": "x17rw0jw",
      "padding-kmVPX3": "x1717udv",
      "backgroundColor-kWkggS": "xjbqb8w x1xbp5r9",
      "color-kMwMTN": "x4j61rs",
      "borderColor-kVAM5u": "x9r1u3d x8yds74",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "borderRadius-kaIpWk": "x2u8bby",
      "cursor-kkrTdU": "x1ypdohk",
      "transitionProperty-k1ekBW": "xts7igz",
      "transitionDuration-kIyJzY": "xcfkz4t",
      "outline-kI3sdo": "xtyp3i9",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:2576"
    },
    folioAnnotationPopover: {
      "recipes__styles.folioAnnotationPopover": "recipes__styles.folioAnnotationPopover",
      "zIndex-kY2c9j": "x1w0boku",
      "boxSizing-kB7OPa": "x9f619",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "x883omv",
      "width-kzqmXN": "x1782fbm",
      "overflowWrap-kHjlTd": "xj0a0fe",
      "padding-kmVPX3": "xc7ga6q",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x1yi43by",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "boxShadow-kGVxlE": "xjdkkca",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "x1cup61c",
      "lineHeight-kLWn49": "x1evy7pa",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:2594"
    },
    folioAnnotationContent: {
      "recipes__styles.folioAnnotationContent": "recipes__styles.folioAnnotationContent",
      "minHeight-kAzted": "x2lwn1j",
      "overflowY-kORKVm": "x1odjw0f",
      "overscrollBehavior-kZeWKH": "xish69e",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:2613"
    },
    folioAnnotationInput: {
      "recipes__styles.folioAnnotationInput": "recipes__styles.folioAnnotationInput",
      "boxSizing-kB7OPa": "x9f619",
      "width-kzqmXN": "xh8yej3",
      "padding-kmVPX3": "x18tqr4w",
      "resize-kHenm0": "x288g5",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x1yi43by",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xzam3hi",
      "font-kVVagm": "xln7xf2",
      "outline-kI3sdo": "xtyp3i9",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:2618"
    },
    folioAnnotationActions: {
      "recipes__styles.folioAnnotationActions": "recipes__styles.folioAnnotationActions",
      "display-k1xSpc": "x78zum5",
      "flexShrink-kmuXW": "x2lah0s",
      "gap-kOIVth": "x17d4w8g",
      "flexWrap-kwnvtZ": "x1a02dak",
      "justifyContent-kjj79g": "x13a6bvl",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:2631"
    },
    folioAnnotationSave: {
      "recipes__styles.folioAnnotationSave": "recipes__styles.folioAnnotationSave",
      "borderStyle-ksu8eU": "xng3xce",
      "padding-kmVPX3": "x1hq6iwc",
      "backgroundColor-kWkggS": "xisamgg",
      "color-kMwMTN": "xzn77dy",
      "fontSize-kGuDYH": "x1cup61c",
      "cursor-kkrTdU": "x1ypdohk",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:2638"
    },
    folioEmbeddedToolTrigger: {
      "recipes__styles.folioEmbeddedToolTrigger": "recipes__styles.folioEmbeddedToolTrigger",
      "alignItems-kGNEyG": "x1pha0wt",
      "backgroundColor-kWkggS": "xjbqb8w",
      "borderStyle-ksu8eU": "xng3xce",
      "color-kMwMTN": "xzam3hi",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x167g77z",
      "minWidth-k7Eaqz": "xeuugli",
      "padding-kmVPX3": "x1717udv",
      "textAlign-k9WMMc": "xdpxx8g",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:2646"
    },
    folioEmbeddedToolPreview: {
      "recipes__styles.folioEmbeddedToolPreview": "recipes__styles.folioEmbeddedToolPreview",
      "color-kMwMTN": "xo854b3",
      "flex-kUk6DE": "x98rzlu",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "minWidth-k7Eaqz": "xeuugli",
      "overflow-kVQacm": "xb3r6kr",
      "textOverflow-kg5iWk": "xlyipyv",
      "whiteSpace-khDVqt": "xuxw1ft",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:2659"
    },
    folioEmbeddedToolOpen: {
      "recipes__styles.folioEmbeddedToolOpen": "recipes__styles.folioEmbeddedToolOpen",
      "color-kMwMTN": "x4j61rs",
      "flexShrink-kmuXW": "x2lah0s",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "xyeytgb",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:2669"
    },
    threadGroupHeader: {
      "recipes__styles.threadGroupHeader": "recipes__styles.threadGroupHeader",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "x1ttc42c",
      "display-k1xSpc": "x78zum5",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:2675"
    },
    threadGroupCreate: {
      "recipes__styles.threadGroupCreate": "recipes__styles.threadGroupCreate",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "xjbqb8w x17veivm",
      "borderStyle-ksu8eU": "xng3xce",
      "color-kMwMTN": "xo854b3",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x78zum5",
      "flexShrink-kmuXW": "x2lah0s",
      "height-kZKoxP": "x1gnnpzl",
      "justifyContent-kjj79g": "xl56j7k",
      "marginRight-km5ZXQ": "x15ku74s",
      "outline-kI3sdo": "xtyp3i9",
      "outlineOffset-kInvED": "x1bqaal",
      "padding-kmVPX3": "x1717udv",
      "width-kzqmXN": "x1849jeq",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:2683"
    },
    mobileThreadGroupHeader: {
      "recipes__styles.mobileThreadGroupHeader": "recipes__styles.mobileThreadGroupHeader",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:2699"
    },
    mobileThreadGroupCreate: {
      "recipes__styles.mobileThreadGroupCreate": "recipes__styles.mobileThreadGroupCreate",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "xjbqb8w x1xbp5r9",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xo854b3",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x78zum5",
      "flexShrink-kmuXW": "x2lah0s",
      "height-kZKoxP": "x5kalc8",
      "justifyContent-kjj79g": "xl56j7k",
      "marginLeft-koQZXg": "x16vho4v",
      "outline-kI3sdo": "xtyp3i9",
      "outlineOffset-kInvED": "x7s97pk",
      "padding-kmVPX3": "x1717udv",
      "width-kzqmXN": "x10h3iyq",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/recipes.js:2704"
    }
  };

  // components/my-agent-graphite-ui/stylex/controls.js
  var token7 = (name) => `var(--web-ui-${name})`;
  var ink7 = token7("color-text");
  var mutedInk7 = token7("color-text-muted");
  var paper7 = token7("color-surface-muted");
  var paperRaised7 = token7("color-surface");
  var rule7 = token7("color-border");
  var ruleStrong7 = token7("color-border-strong");
  var green7 = token7("color-accent");
  var greenContrast5 = token7("color-accent-contrast");
  var greenWash6 = token7("color-accent-muted");
  var overlay5 = token7("color-overlay");
  var sans6 = token7("font-family-sans");
  var display7 = token7("font-family-display");
  var typeLabel7 = token7("type-label-size");
  var typeBodySmall7 = token7("type-body-small-size");
  var radiusControl6 = token7("radius-control");
  var radiusPill5 = token7("radius-pill");
  var elevationMenu5 = token7("elevation-menu");
  var motionFast4 = token7("motion-fast");
  var controlsStyles2 = {
    settingsSearch: {
      "controls__controlsStyles.settingsSearch": "controls__controlsStyles.settingsSearch",
      "display-k1xSpc": "x1lliihq",
      "position-kVAEAm": "x1n2onr6",
      "maxWidth-ks0D6T": "x6ymgno",
      "marginTop-keoZOQ": "xhrpt6u",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/controls.js:25"
    },
    settingsPickerInput: {
      "controls__controlsStyles.settingsPickerInput": "controls__controlsStyles.settingsPickerInput",
      "boxSizing-kB7OPa": "x9f619",
      "width-kzqmXN": "xh8yej3",
      "minHeight-kAzted": "xgujvf1",
      "padding-kmVPX3": "x153ncpu",
      "borderColor-kVAM5u": "x1yi43by",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "backgroundColor-kWkggS": "xbfg7vj",
      "color-kMwMTN": "xzam3hi xmmk2wl",
      "font-kVVagm": "xln7xf2",
      "opacity-kSiTet": "xfqoyci",
      "outline-kI3sdo": "xtyp3i9",
      "outlineOffset-kInvED": "x1ewu8gn",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/controls.js:31"
    },
    settingsModelInput: {
      "controls__controlsStyles.settingsModelInput": "controls__controlsStyles.settingsModelInput",
      "width-kzqmXN": "xz7d24",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/controls.js:47"
    },
    filterComboboxWidth: {
      "controls__controlsStyles.filterComboboxWidth": "controls__controlsStyles.filterComboboxWidth",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/controls.js:50"
    },
    filterComboboxControl: {
      "controls__controlsStyles.filterComboboxControl": "controls__controlsStyles.filterComboboxControl",
      "minWidth-k7Eaqz": "xeuugli",
      "position-kVAEAm": "x1n2onr6",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/controls.js:53"
    },
    filterComboboxInput: {
      "controls__controlsStyles.filterComboboxInput": "controls__controlsStyles.filterComboboxInput",
      "display-k1xSpc": "x1lliihq",
      "minWidth-k7Eaqz": "xeuugli",
      "paddingInlineEnd-kwRFfy": "x5zjp28",
      "textOverflow-kg5iWk": "xlyipyv",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/controls.js:57"
    },
    filterComboboxTrigger: {
      "controls__controlsStyles.filterComboboxTrigger": "controls__controlsStyles.filterComboboxTrigger",
      "position-kVAEAm": "x10l6tqk",
      "insetBlock-kYYq5F": "xbj9g94",
      "insetInlineEnd-kt4wiu": "x1h1655f",
      "width-kzqmXN": "x1849jeq",
      "display-k1xSpc": "xrvj5dj",
      "placeItems-kgQiWS": "x1ku5rj1",
      "padding-kmVPX3": "x1717udv",
      "backgroundColor-kWkggS": "xjbqb8w",
      "color-kMwMTN": "xzam3hi",
      "cursor-kkrTdU": "x1ypdohk",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/controls.js:63"
    },
    filterComboboxItem: {
      "controls__controlsStyles.filterComboboxItem": "controls__controlsStyles.filterComboboxItem",
      "whiteSpace-khDVqt": "xuxw1ft",
      "overflow-kVQacm": "xb3r6kr",
      "textOverflow-kg5iWk": "xlyipyv",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/controls.js:76"
    },
    filterComboboxDescription: {
      "controls__controlsStyles.filterComboboxDescription": "controls__controlsStyles.filterComboboxDescription",
      "whiteSpace-khDVqt": "xuxw1ft",
      "overflow-kVQacm": "xb3r6kr",
      "textOverflow-kg5iWk": "xlyipyv",
      "direction-ksoyAI": "xzyj77d",
      "textAlign-k9WMMc": "xdpxx8g",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/controls.js:81"
    },
    settingsPickerPopup: {
      "controls__controlsStyles.settingsPickerPopup": "controls__controlsStyles.settingsPickerPopup",
      "zIndex-kY2c9j": "x1n327nk",
      "boxSizing-kB7OPa": "x9f619",
      "padding-kmVPX3": "xfawy5m",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "backgroundColor-kWkggS": "xbfg7vj",
      "color-kMwMTN": "xzam3hi",
      "boxShadow-kGVxlE": "xjdkkca",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/controls.js:88"
    },
    settingsSearchResults: {
      "controls__controlsStyles.settingsSearchResults": "controls__controlsStyles.settingsSearchResults",
      "position-kVAEAm": "x10l6tqk",
      "inset-kpwlN0": "xzsq9en",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/controls.js:98"
    },
    settingsPickerList: {
      "controls__controlsStyles.settingsPickerList": "controls__controlsStyles.settingsPickerList",
      "maxHeight-kskxy": "xkdsgaw",
      "overflow-kVQacm": "xysyzu8",
      "overscrollBehavior-kZeWKH": "xish69e",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/controls.js:102"
    },
    settingsPickerItem: {
      "controls__controlsStyles.settingsPickerItem": "controls__controlsStyles.settingsPickerItem",
      "padding-kmVPX3": "x1160tuk",
      "borderRadius-kaIpWk": "x12oqio5",
      "overflowWrap-kHjlTd": "xj0a0fe",
      "cursor-kkrTdU": "x1ypdohk",
      "backgroundColor-kWkggS": "xf12j37",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/controls.js:107"
    },
    settingsPickerDescription: {
      "controls__controlsStyles.settingsPickerDescription": "controls__controlsStyles.settingsPickerDescription",
      "display-k1xSpc": "x1lliihq",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "xyeytgb",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/controls.js:114"
    },
    settingsSelectTrigger: {
      "controls__controlsStyles.settingsSelectTrigger": "controls__controlsStyles.settingsSelectTrigger",
      "display-k1xSpc": "x78zum5",
      "alignItems-kGNEyG": "x6s0dn4",
      "justifyContent-kjj79g": "x1qughib",
      "gap-kOIVth": "x167g77z",
      "textAlign-k9WMMc": "x1yc453h",
      "cursor-kkrTdU": "x1ypdohk xtgyt42",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/controls.js:119"
    },
    settingsLabeledSelect: {
      "controls__controlsStyles.settingsLabeledSelect": "controls__controlsStyles.settingsLabeledSelect",
      "maxWidth-ks0D6T": "xenqwtf",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/controls.js:127"
    },
    settingsSelectPopup: {
      "controls__controlsStyles.settingsSelectPopup": "controls__controlsStyles.settingsSelectPopup",
      "width-kzqmXN": "x1hhjr3y",
      "maxWidth-ks0D6T": "x7k7lee",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/controls.js:130"
    },
    settingsSelectItem: {
      "controls__controlsStyles.settingsSelectItem": "controls__controlsStyles.settingsSelectItem",
      "fontWeight-k63SB2": "xkj54ki",
      "opacity-kSiTet": "xtlgd9q",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/controls.js:134"
    },
    settingsPickerEmpty: {
      "controls__controlsStyles.settingsPickerEmpty": "controls__controlsStyles.settingsPickerEmpty",
      "display-k1xSpc": "x1lliihq",
      "padding-kmVPX3": "x1160tuk",
      "color-kMwMTN": "xo854b3",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/controls.js:138"
    },
    settingsPreferenceRow: {
      "controls__controlsStyles.settingsPreferenceRow": "controls__controlsStyles.settingsPreferenceRow",
      "alignItems-kGNEyG": "x1cy8zhl",
      "borderBottomColor-kL6WhQ": "x1ws6nkb",
      "borderBottomStyle-kfdmCh": "x1q0q8m5",
      "borderBottomWidth-kt9PQ7": "xso031l",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x1665zp3",
      "justifyContent-kjj79g": "x1qughib",
      "padding-kmVPX3": "x1easoi4",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/controls.js:143"
    },
    settingsPreferenceCopy: {
      "controls__controlsStyles.settingsPreferenceCopy": "controls__controlsStyles.settingsPreferenceCopy",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "x1nejdyq",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/controls.js:154"
    },
    settingsPreferenceTitle: {
      "controls__controlsStyles.settingsPreferenceTitle": "controls__controlsStyles.settingsPreferenceTitle",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "x1jvydc1",
      "fontWeight-k63SB2": "x1s688f",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/controls.js:159"
    },
    settingsPreferenceDescription: {
      "controls__controlsStyles.settingsPreferenceDescription": "controls__controlsStyles.settingsPreferenceDescription",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "x1cup61c",
      "lineHeight-kLWn49": "x1evy7pa",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/controls.js:164"
    },
    appearanceSelectRow: {
      "controls__controlsStyles.appearanceSelectRow": "controls__controlsStyles.appearanceSelectRow",
      "@media (max-width: 560px)_flexDirection-k7RFa4": "x1oouwu2",
      "@media (max-width: 560px)_gap-kzuudu": "x1ovtwlx",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/controls.js:169"
    },
    settingsSwitchTrack: {
      "controls__controlsStyles.settingsSwitchTrack": "controls__controlsStyles.settingsSwitchTrack",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "xq0kyp4 xavwgc3",
      "borderColor-kVAM5u": "x3m1fhv x42b5cn",
      "borderRadius-kaIpWk": "xnazypp",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "boxSizing-kB7OPa": "x9f619",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x3nfvp2",
      "flexShrink-kmuXW": "x2lah0s",
      "height-kZKoxP": "x1qx5ct2",
      "marginTop-keoZOQ": "xr9ek0c",
      "outline-kI3sdo": "xtyp3i9",
      "outlineOffset-kInvED": "x1hl8ikr",
      "padding-kmVPX3": "x1i3ajwb",
      "transitionDuration-kIyJzY": "xcfkz4t",
      "transitionProperty-k1ekBW": "xts7igz",
      "width-kzqmXN": "x14qfxbe",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/controls.js:175"
    },
    settingsSwitchThumb: {
      "controls__controlsStyles.settingsSwitchThumb": "controls__controlsStyles.settingsSwitchThumb",
      "backgroundColor-kWkggS": "xnahnr7 xgcc42q",
      "borderRadius-kaIpWk": "xnazypp",
      "display-k1xSpc": "x1lliihq",
      "height-kZKoxP": "x1v9usgg",
      "marginInlineStart-keTefX": "x1lziwak x15craib",
      "transitionDuration-kIyJzY": "xcfkz4t",
      "transitionProperty-k1ekBW": "x1v5o1qf",
      "width-kzqmXN": "x6jxa94",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/controls.js:195"
    },
    settingsHeaderActions: {
      "controls__controlsStyles.settingsHeaderActions": "controls__controlsStyles.settingsHeaderActions",
      "alignItems-kGNEyG": "xuk3077",
      "display-k1xSpc": "x78zum5",
      "flexShrink-kmuXW": "x2lah0s",
      "flexWrap-kwnvtZ": "x1a02dak",
      "gap-kOIVth": "x1af02g3",
      "justifyContent-kjj79g": "x13a6bvl",
      "@media (max-width: 680px)_alignItems-kXLlor": "xiavmr3",
      "@media (max-width: 680px)_flexDirection-kQmE7C": "x1nhm2qt",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/controls.js:205"
    },
    fieldGroup: {
      "controls__controlsStyles.fieldGroup": "controls__controlsStyles.fieldGroup",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "x1baocgg",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/controls.js:217"
    },
    fieldLabel: {
      "controls__controlsStyles.fieldLabel": "controls__controlsStyles.fieldLabel",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "x43irar",
      "fontSize-kGuDYH": "xyeytgb",
      "fontWeight-k63SB2": "xujcg47",
      "lineHeight-kLWn49": "x1e6ixt1",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/controls.js:222"
    },
    fieldControl: {
      "controls__controlsStyles.fieldControl": "controls__controlsStyles.fieldControl",
      "appearance-kysU6D": "xjyslct",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x1yi43by",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "boxSizing-kB7OPa": "x9f619",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "x43irar",
      "fontSize-kGuDYH": "x1cup61c",
      "lineHeight-kLWn49": "x1u9v6ox",
      "minHeight-kAzted": "xu97haq",
      "minWidth-k7Eaqz": "xeuugli",
      "outline-kI3sdo": "xfqlk9i",
      "outlineOffset-kInvED": "x1y3gkto",
      "padding-kmVPX3": "xo9ii7c",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/controls.js:229"
    },
    nativeSelect: {
      "controls__controlsStyles.nativeSelect": "controls__controlsStyles.nativeSelect",
      "appearance-kysU6D": "x1xb5t5o",
      "paddingRight-kpe85a": "x18qnlg7",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/controls.js:248"
    },
    dialogOverlay: {
      "controls__controlsStyles.dialogOverlay": "controls__controlsStyles.dialogOverlay",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "x1ixf6sa",
      "display-k1xSpc": "x78zum5",
      "inset-kpwlN0": "x10a8y8t",
      "justifyContent-kjj79g": "xl56j7k",
      "padding-kmVPX3": "x11etush",
      "position-kVAEAm": "xixxii4",
      "zIndex-kY2c9j": "x1478y4x",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/controls.js:252"
    },
    dialogPanel: {
      "controls__controlsStyles.dialogPanel": "controls__controlsStyles.dialogPanel",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x1yi43by",
      "borderRadius-kaIpWk": "x1a8t66s",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "boxShadow-kGVxlE": "x1op9wgr",
      "color-kMwMTN": "xzam3hi",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "maxHeight-kskxy": "xy2oaap",
      "overflow-kVQacm": "xb3r6kr",
      "width-kzqmXN": "x1cy49o3",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/controls.js:262"
    },
    dialogBody: {
      "controls__controlsStyles.dialogBody": "controls__controlsStyles.dialogBody",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "xcu8gk1",
      "minHeight-kAzted": "x2lwn1j",
      "overflowY-kORKVm": "x1odjw0f",
      "padding-kmVPX3": "x1vx3so4",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/controls.js:276"
    }
  };

  // components/my-agent-graphite-ui/stylex/settings.js
  var token8 = (name) => `var(--web-ui-${name})`;
  var ink8 = token8("color-text");
  var mutedInk8 = token8("color-text-muted");
  var paper8 = token8("color-surface-muted");
  var paperRaised8 = token8("color-surface");
  var paperMuted6 = token8("color-canvas");
  var rule8 = token8("color-border");
  var ruleStrong8 = token8("color-border-strong");
  var green8 = token8("color-accent");
  var red6 = token8("color-danger");
  var display8 = token8("font-family-display");
  var mono6 = token8("font-family-mono");
  var typeCaption6 = token8("type-caption-size");
  var typeLabel8 = token8("type-label-size");
  var typeBodySmall8 = token8("type-body-small-size");
  var typeHeading5 = token8("type-heading-size");
  var radiusPanel2 = token8("radius-panel");
  var radiusPill6 = token8("radius-pill");
  var workbenchDividerWidth4 = token8("space-workbench-divider-width");
  var workbenchDividerLine4 = token8("style-workbench-divider-line");
  var workbenchSelectionEdge4 = token8("space-workbench-selection-edge");
  var settingsStyles2 = {
    settingsBody: {
      "settings__settingsStyles.settingsBody": "settings__settingsStyles.settingsBody",
      "--my-agent-settings-heading-family": "xwd7p4d",
      "--my-agent-settings-title-weight": "x7akohu",
      "backgroundColor-kWkggS": "x1ttc42c",
      "boxSizing-kB7OPa": "x9f619",
      "height-kZKoxP": "x5yr21d",
      "minHeight-kAzted": "x2lwn1j",
      "overflowY-kORKVm": "x1odjw0f",
      "padding-kmVPX3": "xvk6vvq",
      "width-kzqmXN": "xh8yej3",
      "@media (max-width: 680px)_padding-kHPQXn": "xisu1pu",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/settings.js:31"
    },
    settingsHeader: {
      "settings__settingsStyles.settingsHeader": "settings__settingsStyles.settingsHeader",
      "borderBottomColor-kL6WhQ": "xkckr4a",
      "borderBottomStyle-kfdmCh": "x1tbapdt",
      "borderBottomWidth-kt9PQ7": "x1nxpncd",
      "margin-kogj98": "x19bbpc0",
      "maxWidth-ks0D6T": "x10xiq2s",
      "paddingBottom-kGO01o": "x1t4gjm",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/settings.js:45"
    },
    settingsWorkspace: {
      "settings__settingsStyles.settingsWorkspace": "settings__settingsStyles.settingsWorkspace",
      "alignItems-kGNEyG": "x7a106z",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "x1y9zxd1",
      "gridTemplateColumns-kumcoG": "x1nceu0g",
      "margin-kogj98": "x19bbpc0",
      "maxWidth-ks0D6T": "x10xiq2s",
      "paddingTop-kLKAdn": "xm77wn2",
      "@media (max-width: 780px)_gap-kD9SO0": "xy8qhry",
      "@media (max-width: 780px)_gridTemplateColumns-kyhfbP": "x1l0jvs",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/settings.js:53"
    },
    settingsNav: {
      "settings__settingsStyles.settingsNav": "settings__settingsStyles.settingsNav",
      "borderTopColor-kLZC3w": "x1pqjyv0",
      "borderTopStyle-kPef9Z": "x13fuv20",
      "borderTopWidth-kEafiO": "x178xt8z",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "position-kVAEAm": "x7wzq59",
      "top-k87sOh": "x8l1umf",
      "@media (max-width: 780px)_position-k281wk": "x1qkatac",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/settings.js:66"
    },
    settingsNavLink: {
      "settings__settingsStyles.settingsNavLink": "settings__settingsStyles.settingsNavLink",
      "alignItems-kGNEyG": "x6s0dn4",
      "borderBottomColor-kL6WhQ": "x179k1d0",
      "borderBottomStyle-kfdmCh": "x1q0q8m5",
      "borderBottomWidth-kt9PQ7": "xso031l",
      "color-kMwMTN": "xzam3hi",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "x883omv",
      "gridTemplateColumns-kumcoG": "xbq0b9i",
      "padding-kmVPX3": "x3ywebk",
      "textDecoration-kybGjl": "x1hl2dhg",
      "outline-kI3sdo": "xsinpg2",
      "outlineOffset-kInvED": "x1hl8ikr",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/settings.js:78"
    },
    settingsNavHeading: {
      "settings__settingsStyles.settingsNavHeading": "settings__settingsStyles.settingsNavHeading",
      "margin-kogj98": "x7jlztq",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "xyeytgb",
      "fontWeight-k63SB2": "x1s688f",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/settings.js:92"
    },
    settingsJumpTarget: {
      "settings__settingsStyles.settingsJumpTarget": "settings__settingsStyles.settingsJumpTarget",
      "outline-kI3sdo": "xt0gb3i",
      "outlineOffset-kInvED": "x1ewu8gn",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/settings.js:98"
    },
    settingsNavLinkSelected: {
      "settings__settingsStyles.settingsNavLinkSelected": "settings__settingsStyles.settingsNavLinkSelected",
      "backgroundColor-kWkggS": "x1i7qj6q",
      "boxShadow-kGVxlE": "xy08867",
      "color-kMwMTN": "xe29kvz",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/settings.js:102"
    },
    settingsNavCopy: {
      "settings__settingsStyles.settingsNavCopy": "settings__settingsStyles.settingsNavCopy",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "x1ed6fcf",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/settings.js:107"
    },
    settingsNavDescription: {
      "settings__settingsStyles.settingsNavDescription": "settings__settingsStyles.settingsNavDescription",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "xyeytgb",
      "lineHeight-kLWn49": "x1xfvgam",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/settings.js:113"
    },
    settingsContent: {
      "settings__settingsStyles.settingsContent": "settings__settingsStyles.settingsContent",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/settings.js:118"
    },
    settingsSectionHeader: {
      "settings__settingsStyles.settingsSectionHeader": "settings__settingsStyles.settingsSectionHeader",
      "borderBottomColor-kL6WhQ": "xkckr4a",
      "borderBottomStyle-kfdmCh": "x1tbapdt",
      "borderBottomWidth-kt9PQ7": "x1nxpncd",
      "paddingBottom-kGO01o": "x1t4gjm",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/settings.js:121"
    },
    settingsTitle: {
      "settings__settingsStyles.settingsTitle": "settings__settingsStyles.settingsTitle",
      "fontFamily-kMv6JI": "x1s0bipz",
      "fontSize-kGuDYH": "x1m6oxru",
      "fontWeight-k63SB2": "xmqi5p1",
      "lineHeight-kLWn49": "x1f41ap9",
      "margin-kogj98": "x177ocmq",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/settings.js:127"
    },
    settingsIntro: {
      "settings__settingsStyles.settingsIntro": "settings__settingsStyles.settingsIntro",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "x1jvydc1",
      "lineHeight-kLWn49": "x1jjo3f5",
      "margin-kogj98": "x1ghz6dp",
      "maxWidth-ks0D6T": "xrlsmeg",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/settings.js:134"
    },
    settingsSection: {
      "settings__settingsStyles.settingsSection": "settings__settingsStyles.settingsSection",
      "marginTop-keoZOQ": "xib59rt",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/settings.js:142"
    },
    settingsTitleRow: {
      "settings__settingsStyles.settingsTitleRow": "settings__settingsStyles.settingsTitleRow",
      "alignItems-kGNEyG": "x7a106z",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x1665zp3",
      "justifyContent-kjj79g": "x1qughib",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/settings.js:145"
    },
    settingsConnectionMark: {
      "settings__settingsStyles.settingsConnectionMark": "settings__settingsStyles.settingsConnectionMark",
      "borderColor-kVAM5u": "x1yi43by",
      "borderRadius-kaIpWk": "xnazypp",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xo854b3",
      "flexShrink-kmuXW": "x2lah0s",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "padding-kmVPX3": "x1jmcyos",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/settings.js:151"
    },
    settingsSectionHeading: {
      "settings__settingsStyles.settingsSectionHeading": "settings__settingsStyles.settingsSectionHeading",
      "borderBottomColor-kL6WhQ": "x179k1d0",
      "borderBottomStyle-kfdmCh": "x1q0q8m5",
      "borderBottomWidth-kt9PQ7": "xso031l",
      "paddingBottom-kGO01o": "x1ug4tga",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/settings.js:162"
    },
    settingsSectionTitle: {
      "settings__settingsStyles.settingsSectionTitle": "settings__settingsStyles.settingsSectionTitle",
      "fontFamily-kMv6JI": "x1s0bipz",
      "fontSize-kGuDYH": "xypbdpq",
      "fontWeight-k63SB2": "x1s688f",
      "margin-kogj98": "x1ghz6dp",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/settings.js:168"
    },
    settingsSectionDescription: {
      "settings__settingsStyles.settingsSectionDescription": "settings__settingsStyles.settingsSectionDescription",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "x1cup61c",
      "lineHeight-kLWn49": "x1evy7pa",
      "margin-kogj98": "x1pz56wa",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/settings.js:174"
    },
    appearanceControl: {
      "settings__settingsStyles.appearanceControl": "settings__settingsStyles.appearanceControl",
      "flexShrink-kmuXW": "x2lah0s",
      "minWidth-k7Eaqz": "xeuugli",
      "width-kzqmXN": "xjcl05r",
      "@media (max-width: 560px)_width-kniXjL": "xc1fze",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/settings.js:180"
    },
    accountSessionRow: {
      "settings__settingsStyles.accountSessionRow": "settings__settingsStyles.accountSessionRow",
      "alignItems-kGNEyG": "x6s0dn4",
      "borderBottomColor-kL6WhQ": "x1ws6nkb",
      "borderBottomStyle-kfdmCh": "x1q0q8m5",
      "borderBottomWidth-kt9PQ7": "xso031l",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x1665zp3",
      "justifyContent-kjj79g": "x1qughib",
      "padding-kmVPX3": "x14pivak",
      "@media (max-width: 560px)_alignItems-kBGVVP": "xpgjd4n",
      "@media (max-width: 560px)_flexDirection-k7RFa4": "x1oouwu2",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/settings.js:186"
    },
    machineAccountRow: {
      "settings__settingsStyles.machineAccountRow": "settings__settingsStyles.machineAccountRow",
      "alignItems-kGNEyG": "x6s0dn4",
      "borderBottomColor-kL6WhQ": "x1ws6nkb",
      "borderBottomStyle-kfdmCh": "x1q0q8m5",
      "borderBottomWidth-kt9PQ7": "xso031l",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x1665zp3",
      "justifyContent-kjj79g": "x1qughib",
      "padding-kmVPX3": "x14pivak",
      "@media (max-width: 680px)_alignItems-kXLlor": "xiavmr3",
      "@media (max-width: 680px)_flexDirection-kQmE7C": "x1nhm2qt",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/settings.js:200"
    },
    machineAccountActions: {
      "settings__settingsStyles.machineAccountActions": "settings__settingsStyles.machineAccountActions",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "flexWrap-kwnvtZ": "x1a02dak",
      "gap-kOIVth": "xmmi0ta",
      "justifyContent-kjj79g": "x13a6bvl",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/settings.js:214"
    },
    machineAccountConfirmation: {
      "settings__settingsStyles.machineAccountConfirmation": "settings__settingsStyles.machineAccountConfirmation",
      "color-kMwMTN": "xo854b3",
      "flexBasis-kCS8Yb": "x1l7klhg",
      "fontSize-kGuDYH": "xyeytgb",
      "lineHeight-kLWn49": "x1evy7pa",
      "maxWidth-ks0D6T": "x1dq269h",
      "textAlign-k9WMMc": "x1hr2gdg",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/settings.js:221"
    },
    machineAccountButton: {
      "settings__settingsStyles.machineAccountButton": "settings__settingsStyles.machineAccountButton",
      "marginTop-keoZOQ": "xdj266r",
      "minHeight-kAzted": "x141feeh",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/settings.js:229"
    },
    machineAccountDangerButton: {
      "settings__settingsStyles.machineAccountDangerButton": "settings__settingsStyles.machineAccountDangerButton",
      "borderColor-kVAM5u": "x3unyxx",
      "color-kMwMTN": "xhlxirx",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/settings.js:233"
    },
    settingsStatus: {
      "settings__settingsStyles.settingsStatus": "settings__settingsStyles.settingsStatus",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "minHeight-kAzted": "x1o1nzlu",
      "paddingTop-kLKAdn": "x889kno",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/settings.js:237"
    },
    settingsStatusError: {
      "settings__settingsStyles.settingsStatusError": "settings__settingsStyles.settingsStatusError",
      "color-kMwMTN": "xhlxirx",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/settings.js:244"
    },
    settingsDirectoryList: {
      "settings__settingsStyles.settingsDirectoryList": "settings__settingsStyles.settingsDirectoryList",
      "listStyle-kB88ic": "xe8uvvx",
      "margin-kogj98": "x1ghz6dp",
      "padding-kmVPX3": "x1717udv",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/settings.js:247"
    },
    settingsDirectoryRow: {
      "settings__settingsStyles.settingsDirectoryRow": "settings__settingsStyles.settingsDirectoryRow",
      "alignItems-kGNEyG": "x6s0dn4",
      "borderBottomColor-kL6WhQ": "x1ws6nkb",
      "borderBottomStyle-kfdmCh": "x1q0q8m5",
      "borderBottomWidth-kt9PQ7": "xso031l",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x1c1vhfx",
      "justifyContent-kjj79g": "x1qughib",
      "padding-kmVPX3": "xwnq9z5",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/settings.js:252"
    },
    settingsDirectoryCopy: {
      "settings__settingsStyles.settingsDirectoryCopy": "settings__settingsStyles.settingsDirectoryCopy",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "fontSize-kGuDYH": "x1cup61c",
      "gap-kOIVth": "x1jnr06f",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/settings.js:262"
    },
    settingsEmptyState: {
      "settings__settingsStyles.settingsEmptyState": "settings__settingsStyles.settingsEmptyState",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "x1cup61c",
      "margin-kogj98": "xhv1u6h",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/settings.js:269"
    },
    settingsAction: {
      "settings__settingsStyles.settingsAction": "settings__settingsStyles.settingsAction",
      "backgroundColor-kWkggS": "x1l9ydpy",
      "borderColor-kVAM5u": "xbqeov2",
      "borderRadius-kaIpWk": "x1lpxpf2",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "x8qahuj",
      "cursor-kkrTdU": "x1ypdohk",
      "fontSize-kGuDYH": "x1cup61c",
      "marginTop-keoZOQ": "xw7yly9",
      "padding-kmVPX3": "x153ncpu",
      "outline-kI3sdo": "xtyp3i9",
      "outlineOffset-kInvED": "x1hl8ikr",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/settings.js:274"
    },
    settingsQuietAction: {
      "settings__settingsStyles.settingsQuietAction": "settings__settingsStyles.settingsQuietAction",
      "backgroundColor-kWkggS": "xjbqb8w",
      "borderColor-kVAM5u": "x1yi43by",
      "borderRadius-kaIpWk": "x1lpxpf2",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xzam3hi",
      "cursor-kkrTdU": "x1ypdohk",
      "fontSize-kGuDYH": "xyeytgb",
      "marginTop-keoZOQ": "xw7yly9",
      "padding-kmVPX3": "x2lkgqm",
      "outline-kI3sdo": "xtyp3i9",
      "outlineOffset-kInvED": "x1hl8ikr",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/settings.js:288"
    },
    settingsServerForm: {
      "settings__settingsStyles.settingsServerForm": "settings__settingsStyles.settingsServerForm",
      "alignItems-kGNEyG": "x1qjc9v5",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "x883omv",
      "gridTemplateColumns-kumcoG": "xxfwaov",
      "marginTop-keoZOQ": "xw7yly9",
      "@media (max-width: 680px)_gridTemplateColumns-kmCKJZ": "x2s4wb2",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/settings.js:302"
    },
    settingsServerInput: {
      "settings__settingsStyles.settingsServerInput": "settings__settingsStyles.settingsServerInput",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x1yi43by",
      "borderRadius-kaIpWk": "x1lpxpf2",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "xyeytgb",
      "minWidth-k7Eaqz": "xeuugli",
      "padding-kmVPX3": "x1uzaqoa",
      "outline-kI3sdo": "xtyp3i9",
      "outlineOffset-kInvED": "x1y3gkto",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/settings.js:312"
    },
    settingsTitleRowResponsive: {
      "settings__settingsStyles.settingsTitleRowResponsive": "settings__settingsStyles.settingsTitleRowResponsive",
      "@media (max-width: 680px)_alignItems-kXLlor": "xiavmr3",
      "@media (max-width: 680px)_flexDirection-kQmE7C": "x1nhm2qt",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/settings.js:326"
    },
    settingsClose: {
      "settings__settingsStyles.settingsClose": "settings__settingsStyles.settingsClose",
      "backgroundColor-kWkggS": "x1xbp5r9",
      "borderColor-kVAM5u": "x1yi43by x1xn58cz",
      "color-kMwMTN": "xzam3hi x1uf8kzk",
      "outline-kI3sdo": "xfqlk9i",
      "outlineOffset-kInvED": "x1hl8ikr",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/settings.js:332"
    }
  };

  // components/my-agent-graphite-ui/stylex/admin.js
  var token9 = (name) => `var(--web-ui-${name})`;
  var ink9 = token9("color-text");
  var mutedInk9 = token9("color-text-muted");
  var paper9 = token9("color-surface-muted");
  var paperRaised9 = token9("color-surface");
  var paperMuted7 = token9("color-canvas");
  var rule9 = token9("color-border");
  var ruleStrong9 = token9("color-border-strong");
  var green9 = token9("color-accent");
  var greenWash7 = token9("color-accent-muted");
  var successWash2 = token9("color-success-muted");
  var red7 = token9("color-danger");
  var redWash5 = token9("color-danger-muted");
  var cloth3 = token9("color-surface-inverse");
  var clothDark2 = token9("color-surface-inverse-strong");
  var inverseInk3 = token9("color-text-inverse");
  var inverseMutedInk2 = token9("color-text-inverse-muted");
  var inverseRule2 = token9("color-border-inverse");
  var sans7 = token9("font-family-sans");
  var display9 = token9("font-family-display");
  var mono7 = token9("font-family-mono");
  var typeMicro5 = token9("type-micro-size");
  var typeCaption7 = token9("type-caption-size");
  var typeLabel9 = token9("type-label-size");
  var typeBodySmall9 = token9("type-body-small-size");
  var typeBody4 = token9("type-body-size");
  var radiusControl7 = token9("radius-control");
  var radiusDialog4 = token9("radius-dialog");
  var radiusPill7 = token9("radius-pill");
  var radiusCircle5 = token9("radius-circle");
  var adminStyles2 = {
    accountPage: {
      "admin__adminStyles.accountPage": "admin__adminStyles.accountPage",
      "backgroundColor-kWkggS": "x1ttc42c",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "x43irar",
      "minHeight-kAzted": "x1ov3xa9",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/admin.js:37"
    },
    accountMasthead: {
      "admin__adminStyles.accountMasthead": "admin__adminStyles.accountMasthead",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "x1e6nu8z",
      "borderBottomColor-kL6WhQ": "x262o2k",
      "borderBottomStyle-kfdmCh": "x1q0q8m5",
      "borderBottomWidth-kt9PQ7": "xso031l",
      "color-kMwMTN": "x1hwsu2i",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "x1c1vhfx",
      "gridTemplateColumns-kumcoG": "xfu4s1e",
      "minHeight-kAzted": "xt55aet",
      "padding-kmVPX3": "xxsrz4m",
      "@media (max-width: 680px)_gap-kabub6": "xz2f5js",
      "@media (max-width: 680px)_gridTemplateColumns-kmCKJZ": "x12d4l24",
      "@media (max-width: 680px)_padding-kHPQXn": "x1wxyd7s",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/admin.js:43"
    },
    accountBrand: {
      "admin__adminStyles.accountBrand": "admin__adminStyles.accountBrand",
      "alignItems-kGNEyG": "x1pha0wt",
      "color-kMwMTN": "x1heor9g",
      "display-k1xSpc": "x78zum5",
      "fontFamily-kMv6JI": "xt26sga",
      "gap-kOIVth": "x1j9xkj6",
      "textDecoration-kybGjl": "x1hl2dhg",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/admin.js:61"
    },
    accountStatusMark: {
      "admin__adminStyles.accountStatusMark": "admin__adminStyles.accountStatusMark",
      "borderColor-kVAM5u": "x85o8vo",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "x1heor9g",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "fontWeight-k63SB2": "x1xlr1w8",
      "letterSpacing-kb6lSQ": "x9pfba7",
      "padding-kmVPX3": "x8lhhth",
      "textTransform-kP9fke": "xtvhhri",
      "@media (max-width: 680px)_display-kt7eWV": "x1mspsdk",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/admin.js:69"
    },
    accountBackLink: {
      "admin__adminStyles.accountBackLink": "admin__adminStyles.accountBackLink",
      "alignItems-kGNEyG": "x6s0dn4",
      "color-kMwMTN": "x1heor9g",
      "display-k1xSpc": "x78zum5",
      "fontSize-kGuDYH": "xyeytgb",
      "gap-kOIVth": "x17d4w8g",
      "justifySelf-kFhvOy": "x1qab1bc",
      "textDecoration-kybGjl": "x1hl2dhg",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/admin.js:83"
    },
    accountCanvas: {
      "admin__adminStyles.accountCanvas": "admin__adminStyles.accountCanvas",
      "boxSizing-kB7OPa": "x9f619",
      "display-k1xSpc": "x78zum5",
      "justifyContent-kjj79g": "xl56j7k",
      "minHeight-kAzted": "x1fzvg6p",
      "padding-kmVPX3": "x1rqijio",
      "@media (max-width: 680px)_padding-kHPQXn": "x1a9o904",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/admin.js:92"
    },
    accountLedger: {
      "admin__adminStyles.accountLedger": "admin__adminStyles.accountLedger",
      "alignSelf-kSGwAc": "xqcrz7y",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x1yi43by",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "boxSizing-kB7OPa": "x9f619",
      "maxWidth-ks0D6T": "xapjn7j",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/admin.js:100"
    },
    accountHeading: {
      "admin__adminStyles.accountHeading": "admin__adminStyles.accountHeading",
      "borderBottomColor-kL6WhQ": "xu964pa",
      "borderBottomStyle-kfdmCh": "xxdu08m",
      "borderBottomWidth-kt9PQ7": "x2x41l1",
      "padding-kmVPX3": "x162fzfw",
      "@media (max-width: 680px)_padding-kHPQXn": "x1sjyxqk",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/admin.js:110"
    },
    accountTitle: {
      "admin__adminStyles.accountTitle": "admin__adminStyles.accountTitle",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "x1lgkstg",
      "fontWeight-k63SB2": "x1s688f",
      "letterSpacing-kb6lSQ": "x1w69ole",
      "lineHeight-kLWn49": "x1f41ap9",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/admin.js:117"
    },
    accountIntro: {
      "admin__adminStyles.accountIntro": "admin__adminStyles.accountIntro",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "xz46xeh",
      "lineHeight-kLWn49": "x1jjo3f5",
      "marginTop-keoZOQ": "x1anpbxc",
      "maxWidth-ks0D6T": "xiky8lt",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/admin.js:124"
    },
    adminLedger: {
      "admin__adminStyles.adminLedger": "admin__adminStyles.adminLedger",
      "maxWidth-ks0D6T": "x4gyc16",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/admin.js:131"
    },
    adminCanvas: {
      "admin__adminStyles.adminCanvas": "admin__adminStyles.adminCanvas",
      "paddingBottom-kGO01o": "x1m7pmia",
      "paddingTop-kLKAdn": "x9orja2",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/admin.js:134"
    },
    adminHeading: {
      "admin__adminStyles.adminHeading": "admin__adminStyles.adminHeading",
      "paddingBottom-kGO01o": "x1hhzuzn",
      "paddingTop-kLKAdn": "x1cnzs8",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/admin.js:138"
    },
    adminHeadingRow: {
      "admin__adminStyles.adminHeadingRow": "admin__adminStyles.adminHeadingRow",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "xaobbuh",
      "justifyContent-kjj79g": "x1qughib",
      "@media (max-width: 680px)_alignItems-kXLlor": "x1n1v5ay",
      "@media (max-width: 680px)_flexDirection-kQmE7C": "x1nhm2qt",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/admin.js:142"
    },
    adminTitle: {
      "admin__adminStyles.adminTitle": "admin__adminStyles.adminTitle",
      "fontSize-kGuDYH": "xkx51l1",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/admin.js:149"
    },
    adminSection: {
      "admin__adminStyles.adminSection": "admin__adminStyles.adminSection",
      "borderBottomColor-kL6WhQ": "x1ws6nkb",
      "borderBottomStyle-kfdmCh": "x1q0q8m5",
      "borderBottomWidth-kt9PQ7": "xso031l",
      "padding-kmVPX3": "xixf7gu",
      "@media (max-width: 680px)_padding-kHPQXn": "x13ryfj5",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/admin.js:152"
    },
    adminCreateLayout: {
      "admin__adminStyles.adminCreateLayout": "admin__adminStyles.adminCreateLayout",
      "alignItems-kGNEyG": "xpqajaz",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "x1rzw5jd",
      "gridTemplateColumns-kumcoG": "xr9o1b1",
      "@media (max-width: 760px)_alignItems-kbBer0": "x1yiwvkq",
      "@media (max-width: 760px)_gap-k1n0Kt": "x7x7q8u",
      "@media (max-width: 760px)_gridTemplateColumns-kL9Mnl": "x1guth9d",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/admin.js:159"
    },
    adminSectionLead: {
      "admin__adminStyles.adminSectionLead": "admin__adminStyles.adminSectionLead",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/admin.js:170"
    },
    adminCreateForm: {
      "admin__adminStyles.adminCreateForm": "admin__adminStyles.adminCreateForm",
      "alignItems-kGNEyG": "x1qjc9v5",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "x883omv",
      "gridTemplateColumns-kumcoG": "x1aa9btg",
      "minWidth-k7Eaqz": "xeuugli",
      "@media (max-width: 760px)_gridTemplateColumns-kL9Mnl": "x1guth9d",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/admin.js:173"
    },
    adminAccountsHeading: {
      "admin__adminStyles.adminAccountsHeading": "admin__adminStyles.adminAccountsHeading",
      "alignItems-kGNEyG": "xpqajaz",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x33pbmt",
      "justifyContent-kjj79g": "x1qughib",
      "@media (max-width: 680px)_alignItems-kXLlor": "xiavmr3",
      "@media (max-width: 680px)_flexDirection-kQmE7C": "x1nhm2qt",
      "@media (max-width: 680px)_gap-kabub6": "x1ofba9l",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/admin.js:183"
    },
    adminSearch: {
      "admin__adminStyles.adminSearch": "admin__adminStyles.adminSearch",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "flexShrink-kmuXW": "x2lah0s",
      "gap-kOIVth": "x1j9xkj6",
      "maxWidth-ks0D6T": "xxc7z9f",
      "width-kzqmXN": "xz84dc7",
      "@media (max-width: 680px)_maxWidth-kjKFuQ": "x6yqyv9",
      "@media (max-width: 680px)_width-kdU6so": "xosipr3",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/admin.js:194"
    },
    adminSearchLabel: {
      "admin__adminStyles.adminSearchLabel": "admin__adminStyles.adminSearchLabel",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "x18xktdw",
      "fontWeight-k63SB2": "x1xlr1w8",
      "letterSpacing-kb6lSQ": "x1dgsrnt",
      "textTransform-kP9fke": "xtvhhri",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/admin.js:206"
    },
    adminSearchField: {
      "admin__adminStyles.adminSearchField": "admin__adminStyles.adminSearchField",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "position-kVAEAm": "x1n2onr6",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/admin.js:213"
    },
    adminSearchInput: {
      "admin__adminStyles.adminSearchInput": "admin__adminStyles.adminSearchInput",
      "paddingLeft-kE3dHu": "x17v3rxn",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/admin.js:218"
    },
    adminSearchIcon: {
      "admin__adminStyles.adminSearchIcon": "admin__adminStyles.adminSearchIcon",
      "color-kMwMTN": "xo854b3",
      "left-kbCHJM": "x1c5ba64",
      "pointerEvents-kfzvcC": "x47corl",
      "position-kVAEAm": "x10l6tqk",
      "zIndex-kY2c9j": "x1vjfegm",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/admin.js:222"
    },
    adminResultsMeta: {
      "admin__adminStyles.adminResultsMeta": "admin__adminStyles.adminResultsMeta",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "marginTop-keoZOQ": "xhrpt6u",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/admin.js:229"
    },
    adminAccountList: {
      "admin__adminStyles.adminAccountList": "admin__adminStyles.adminAccountList",
      "borderTopColor-kLZC3w": "xi060kq",
      "borderTopStyle-kPef9Z": "x13fuv20",
      "borderTopWidth-kEafiO": "x178xt8z",
      "listStyle-kB88ic": "xe8uvvx",
      "margin-kogj98": "xliz465",
      "padding-kmVPX3": "x1717udv",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/admin.js:235"
    },
    adminAccountItem: {
      "admin__adminStyles.adminAccountItem": "admin__adminStyles.adminAccountItem",
      "borderBottomColor-kL6WhQ": "x1ws6nkb",
      "borderBottomStyle-kfdmCh": "x1q0q8m5",
      "borderBottomWidth-kt9PQ7": "xso031l",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/admin.js:243"
    },
    adminAccountDisclosure: {
      "admin__adminStyles.adminAccountDisclosure": "admin__adminStyles.adminAccountDisclosure",
      "backgroundColor-kWkggS": "xbfg7vj",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/admin.js:248"
    },
    adminAccountSummary: {
      "admin__adminStyles.adminAccountSummary": "admin__adminStyles.adminAccountSummary",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "xjbqb8w",
      "borderStyle-ksu8eU": "xng3xce",
      "color-kMwMTN": "xzam3hi",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "xrvj5dj",
      "fontFamily-kMv6JI": "xjb2p0i",
      "gap-kOIVth": "x1v2ro7d",
      "gridTemplateColumns-kumcoG": "x15mkkaz",
      "outline-kI3sdo": "xtyp3i9",
      "outlineOffset-kInvED": "x2ssjo2",
      "padding-kmVPX3": "x14zi5kn",
      "textAlign-k9WMMc": "xdpxx8g",
      "width-kzqmXN": "xh8yej3",
      "@media (max-width: 760px)_gridTemplateColumns-kL9Mnl": "xe1fdw4",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/admin.js:253"
    },
    adminAccountIcon: {
      "admin__adminStyles.adminAccountIcon": "admin__adminStyles.adminAccountIcon",
      "alignItems-kGNEyG": "x6s0dn4",
      "borderColor-kVAM5u": "x1yi43by",
      "borderRadius-kaIpWk": "x1rlkpou",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "x4j61rs",
      "display-k1xSpc": "x78zum5",
      "height-kZKoxP": "x1gnnpzl",
      "justifyContent-kjj79g": "xl56j7k",
      "width-kzqmXN": "x1849jeq",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/admin.js:272"
    },
    adminAccountIdentity: {
      "admin__adminStyles.adminAccountIdentity": "admin__adminStyles.adminAccountIdentity",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "fontSize-kGuDYH": "x1cup61c",
      "gap-kOIVth": "x1jnr06f",
      "minWidth-k7Eaqz": "xeuugli",
      "overflowWrap-kHjlTd": "xj0a0fe",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/admin.js:284"
    },
    adminAccountIdentityValue: {
      "admin__adminStyles.adminAccountIdentityValue": "admin__adminStyles.adminAccountIdentityValue",
      "overflow-kVQacm": "xb3r6kr",
      "textOverflow-kg5iWk": "xlyipyv",
      "whiteSpace-khDVqt": "xuxw1ft",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/admin.js:292"
    },
    adminStatusPill: {
      "admin__adminStyles.adminStatusPill": "admin__adminStyles.adminStatusPill",
      "borderRadius-kaIpWk": "xnazypp",
      "fontSize-kGuDYH": "x18xktdw",
      "fontWeight-k63SB2": "x1xlr1w8",
      "padding-kmVPX3": "x8lhhth",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/admin.js:297"
    },
    adminStatusPillActive: {
      "admin__adminStyles.adminStatusPillActive": "admin__adminStyles.adminStatusPillActive",
      "backgroundColor-kWkggS": "xu1mr6b",
      "color-kMwMTN": "xzam3hi",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/admin.js:303"
    },
    adminStatusPillDisabled: {
      "admin__adminStyles.adminStatusPillDisabled": "admin__adminStyles.adminStatusPillDisabled",
      "backgroundColor-kWkggS": "xdknhm1",
      "color-kMwMTN": "xhlxirx",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/admin.js:307"
    },
    adminRolePill: {
      "admin__adminStyles.adminRolePill": "admin__adminStyles.adminRolePill",
      "borderColor-kVAM5u": "x1yi43by",
      "borderRadius-kaIpWk": "xnazypp",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "x18xktdw",
      "fontWeight-k63SB2": "x19s9jnd",
      "padding-kmVPX3": "xdqdrvq",
      "@media (max-width: 760px)_display-kuvUPJ": "xy0uqqd",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/admin.js:311"
    },
    adminDisclosureAction: {
      "admin__adminStyles.adminDisclosureAction": "admin__adminStyles.adminDisclosureAction",
      "alignItems-kGNEyG": "x6s0dn4",
      "color-kMwMTN": "xzam3hi",
      "display-k1xSpc": "x78zum5",
      "fontSize-kGuDYH": "xyeytgb",
      "fontWeight-k63SB2": "x19s9jnd",
      "gap-kOIVth": "x1j9xkj6",
      "justifyContent-kjj79g": "x13a6bvl",
      "@media (max-width: 760px)_display-kuvUPJ": "xy0uqqd",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/admin.js:322"
    },
    adminAccountBody: {
      "admin__adminStyles.adminAccountBody": "admin__adminStyles.adminAccountBody",
      "backgroundColor-kWkggS": "xq0kyp4",
      "borderTopColor-kLZC3w": "xxxrwdy",
      "borderTopStyle-kPef9Z": "x13fuv20",
      "borderTopWidth-kEafiO": "x178xt8z",
      "padding-kmVPX3": "xcj0zvs",
      "@media (max-width: 680px)_padding-kHPQXn": "x1d083hj",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/admin.js:332"
    },
    adminAccountControls: {
      "admin__adminStyles.adminAccountControls": "admin__adminStyles.adminAccountControls",
      "alignItems-kGNEyG": "x7a106z",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x1665zp3",
      "justifyContent-kjj79g": "x1qughib",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/admin.js:340"
    },
    adminSubheading: {
      "admin__adminStyles.adminSubheading": "admin__adminStyles.adminSubheading",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "x19d36u7",
      "fontWeight-k63SB2": "x1s688f",
      "margin-kogj98": "x1ghz6dp",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/admin.js:346"
    },
    adminProviderList: {
      "admin__adminStyles.adminProviderList": "admin__adminStyles.adminProviderList",
      "borderTopColor-kLZC3w": "xxxrwdy",
      "borderTopStyle-kPef9Z": "x13fuv20",
      "borderTopWidth-kEafiO": "x178xt8z",
      "display-k1xSpc": "xrvj5dj",
      "gridTemplateColumns-kumcoG": "x185a7wo",
      "marginTop-keoZOQ": "xw7yly9",
      "@media (max-width: 900px)_gridTemplateColumns-kjdo94": "xyw5f",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/admin.js:352"
    },
    adminProviderRow: {
      "admin__adminStyles.adminProviderRow": "admin__adminStyles.adminProviderRow",
      "borderRightColor-k26BEO": "x1sft1f",
      "borderRightStyle-kSWEuD": "x32b0ac",
      "borderRightWidth-kWqL5O": "xs1s249",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "x15gj94b",
      "minWidth-k7Eaqz": "xeuugli",
      "padding-kmVPX3": "x1gnqi22",
      "@media (max-width: 900px)_borderBottomColor-kqhG3w": "xkrfti0",
      "@media (max-width: 900px)_borderBottomStyle-kba5nD": "x5ak7fg",
      "@media (max-width: 900px)_borderBottomWidth-kCq49K": "xwd3hym",
      "@media (max-width: 900px)_borderRightWidth-kcQRZL": "x1w3mbok",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/admin.js:363"
    },
    adminProviderIdentity: {
      "admin__adminStyles.adminProviderIdentity": "admin__adminStyles.adminProviderIdentity",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "fontSize-kGuDYH": "xyeytgb",
      "gap-kOIVth": "x1jnr06f",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/admin.js:379"
    },
    adminProviderActions: {
      "admin__adminStyles.adminProviderActions": "admin__adminStyles.adminProviderActions",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "x167g77z",
      "gridTemplateColumns-kumcoG": "x1o61qjw",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/admin.js:385"
    },
    adminProviderInput: {
      "admin__adminStyles.adminProviderInput": "admin__adminStyles.adminProviderInput",
      "gridColumn-kBCFzs": "x1osaytk",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/admin.js:392"
    },
    adminSearchEmpty: {
      "admin__adminStyles.adminSearchEmpty": "admin__adminStyles.adminSearchEmpty",
      "backgroundColor-kWkggS": "xq0kyp4",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "x1cup61c",
      "margin-kogj98": "xliz465",
      "padding-kmVPX3": "x1u6inbx",
      "textAlign-k9WMMc": "x2b8uid",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/admin.js:395"
    },
    adminAccountPrimaryActions: {
      "admin__adminStyles.adminAccountPrimaryActions": "admin__adminStyles.adminAccountPrimaryActions",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x883omv",
      "@media (max-width: 680px)_alignItems-kXLlor": "xiavmr3",
      "@media (max-width: 680px)_flexDirection-kQmE7C": "x1nhm2qt",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/admin.js:403"
    },
    adminViewThreadsLink: {
      "admin__adminStyles.adminViewThreadsLink": "admin__adminStyles.adminViewThreadsLink",
      "alignItems-kGNEyG": "x6s0dn4",
      "borderColor-kVAM5u": "x1kqwip6",
      "borderRadius-kaIpWk": "x1a8t66s",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xzam3hi",
      "display-k1xSpc": "x3nfvp2",
      "fontSize-kGuDYH": "xyeytgb",
      "fontWeight-k63SB2": "x1xlr1w8",
      "gap-kOIVth": "x1j9xkj6",
      "justifyContent-kjj79g": "xl56j7k",
      "minHeight-kAzted": "x1ba4aug",
      "padding-kmVPX3": "x1csxjeb",
      "textDecoration-kybGjl": "x1hl2dhg",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/admin.js:409"
    },
    adminThreadPage: {
      "admin__adminStyles.adminThreadPage": "admin__adminStyles.adminThreadPage",
      "backgroundColor-kWkggS": "x1ttc42c",
      "color-kMwMTN": "xzam3hi",
      "display-k1xSpc": "xrvj5dj",
      "gridTemplateRows-k9llMU": "x5kzhfm",
      "height-kZKoxP": "xtdtrs8",
      "minHeight-kAzted": "x2lwn1j",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/admin.js:425"
    },
    adminThreadMasthead: {
      "admin__adminStyles.adminThreadMasthead": "admin__adminStyles.adminThreadMasthead",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "x18hvapt",
      "color-kMwMTN": "x1hwsu2i",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "x1c1vhfx",
      "gridTemplateColumns-kumcoG": "xsu31va",
      "padding-kmVPX3": "xz3mz2r",
      "@media (max-width: 680px)_gap-kabub6": "xz2f5js",
      "@media (max-width: 680px)_gridTemplateColumns-kmCKJZ": "x10x9jp5",
      "@media (max-width: 680px)_padding-kHPQXn": "x1yqgm0i",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/admin.js:433"
    },
    adminThreadBack: {
      "admin__adminStyles.adminThreadBack": "admin__adminStyles.adminThreadBack",
      "alignItems-kGNEyG": "x6s0dn4",
      "color-kMwMTN": "x1heor9g",
      "display-k1xSpc": "x78zum5",
      "fontSize-kGuDYH": "x1cup61c",
      "gap-kOIVth": "x1j9xkj6",
      "textDecoration-kybGjl": "x1hl2dhg",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/admin.js:443"
    },
    adminThreadIdentity: {
      "admin__adminStyles.adminThreadIdentity": "admin__adminStyles.adminThreadIdentity",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "fontSize-kGuDYH": "xz46xeh",
      "gap-kOIVth": "x195vfkc",
      "minWidth-k7Eaqz": "xeuugli",
      "overflow-kVQacm": "xb3r6kr",
      "textAlign-k9WMMc": "x2b8uid",
      "textOverflow-kg5iWk": "xlyipyv",
      "whiteSpace-khDVqt": "xuxw1ft",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/admin.js:451"
    },
    adminThreadEyebrow: {
      "admin__adminStyles.adminThreadEyebrow": "admin__adminStyles.adminThreadEyebrow",
      "color-kMwMTN": "x1u679cr",
      "fontSize-kGuDYH": "x9b3uko",
      "letterSpacing-kb6lSQ": "x7447wj",
      "textTransform-kP9fke": "xtvhhri",
      "@media (max-width: 680px)_display-kt7eWV": "x1mspsdk",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/admin.js:463"
    },
    adminThreadReadOnly: {
      "admin__adminStyles.adminThreadReadOnly": "admin__adminStyles.adminThreadReadOnly",
      "borderColor-kVAM5u": "x1mtpn7i",
      "borderRadius-kaIpWk": "xnazypp",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "fontSize-kGuDYH": "x9b3uko",
      "fontWeight-k63SB2": "xuv8nkb",
      "justifySelf-kFhvOy": "x1qab1bc",
      "letterSpacing-kb6lSQ": "x1dor1uw",
      "padding-kmVPX3": "x8lhhth",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/admin.js:470"
    },
    adminThreadLayout: {
      "admin__adminStyles.adminThreadLayout": "admin__adminStyles.adminThreadLayout",
      "display-k1xSpc": "xrvj5dj",
      "gridTemplateColumns-kumcoG": "x27w4e9",
      "minHeight-kAzted": "x2lwn1j",
      "overflow-kVQacm": "xb3r6kr",
      "@media (max-width: 760px)_gridTemplateColumns-kL9Mnl": "x185wt85",
      "@media (max-width: 760px)_gridTemplateRows-kc3Ucw": "x12vx4ck",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/admin.js:481"
    },
    adminThreadRail: {
      "admin__adminStyles.adminThreadRail": "admin__adminStyles.adminThreadRail",
      "backgroundColor-kWkggS": "xq0kyp4",
      "borderRightColor-k26BEO": "x1v4kr91",
      "borderRightStyle-kSWEuD": "x32b0ac",
      "borderRightWidth-kWqL5O": "xs1s249",
      "minHeight-kAzted": "x2lwn1j",
      "overflow-kVQacm": "xb3r6kr",
      "@media (max-width: 760px)_borderBottomColor-kJiufJ": "x1e9fxzj",
      "@media (max-width: 760px)_borderBottomStyle-kgP8o1": "x45zcaj",
      "@media (max-width: 760px)_borderBottomWidth-kPhhfK": "xas92a0",
      "@media (max-width: 760px)_borderRightWidth-kYdkop": "xxazgbe",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/admin.js:491"
    },
    adminThreadWorkspace: {
      "admin__adminStyles.adminThreadWorkspace": "admin__adminStyles.adminThreadWorkspace",
      "backgroundColor-kWkggS": "xbfg7vj",
      "display-k1xSpc": "xrvj5dj",
      "gridTemplateRows-k9llMU": "xxq7klm",
      "minHeight-kAzted": "x2lwn1j",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/admin.js:505"
    },
    adminThreadSheetHeader: {
      "admin__adminStyles.adminThreadSheetHeader": "admin__adminStyles.adminThreadSheetHeader",
      "alignItems-kGNEyG": "x1pha0wt",
      "borderBottomColor-kL6WhQ": "x1ws6nkb",
      "borderBottomStyle-kfdmCh": "x1q0q8m5",
      "borderBottomWidth-kt9PQ7": "xso031l",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x1af02g3",
      "justifyContent-kjj79g": "x1qughib",
      "padding-kmVPX3": "xqb5aye",
      "@media (max-width: 680px)_alignItems-kXLlor": "x1n1v5ay",
      "@media (max-width: 680px)_flexDirection-kQmE7C": "x1nhm2qt",
      "@media (max-width: 680px)_padding-kHPQXn": "x10d81ip",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/admin.js:512"
    },
    adminThreadSheetTitle: {
      "admin__adminStyles.adminThreadSheetTitle": "admin__adminStyles.adminThreadSheetTitle",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "xosj86m",
      "margin-kogj98": "x1ghz6dp",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/admin.js:523"
    },
    adminThreadSheetSubtitle: {
      "admin__adminStyles.adminThreadSheetSubtitle": "admin__adminStyles.adminThreadSheetSubtitle",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "x18xktdw",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/admin.js:528"
    },
    adminThreadConversation: {
      "admin__adminStyles.adminThreadConversation": "admin__adminStyles.adminThreadConversation",
      "display-k1xSpc": "xjp7ctv",
      "minHeight-kAzted": "x2lwn1j",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/admin.js:532"
    },
    adminThreadCentered: {
      "admin__adminStyles.adminThreadCentered": "admin__adminStyles.adminThreadCentered",
      "alignItems-kGNEyG": "x6s0dn4",
      "color-kMwMTN": "xo854b3",
      "display-k1xSpc": "x78zum5",
      "justifyContent-kjj79g": "xl56j7k",
      "minHeight-kAzted": "x2lwn1j",
      "padding-kmVPX3": "x15fnm84",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/admin.js:536"
    },
    adminThreadFooter: {
      "admin__adminStyles.adminThreadFooter": "admin__adminStyles.adminThreadFooter",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "x1ttc42c",
      "borderTopColor-kLZC3w": "xxxrwdy",
      "borderTopStyle-kPef9Z": "x13fuv20",
      "borderTopWidth-kEafiO": "x178xt8z",
      "color-kMwMTN": "xo854b3",
      "display-k1xSpc": "x78zum5",
      "fontSize-kGuDYH": "x18xktdw",
      "gap-kOIVth": "x1j9xkj6",
      "justifyContent-kjj79g": "xl56j7k",
      "padding-kmVPX3": "x1jgyy6p",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/admin.js:544"
    },
    adminThreadIndexFilters: {
      "admin__adminStyles.adminThreadIndexFilters": "admin__adminStyles.adminThreadIndexFilters",
      "backgroundColor-kWkggS": "xq0kyp4",
      "borderBottomColor-kL6WhQ": "x1ws6nkb",
      "borderBottomStyle-kfdmCh": "x1q0q8m5",
      "borderBottomWidth-kt9PQ7": "xso031l",
      "borderTopColor-kLZC3w": "xxxrwdy",
      "borderTopStyle-kPef9Z": "x13fuv20",
      "borderTopWidth-kEafiO": "x178xt8z",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "x1af02g3",
      "gridTemplateColumns-kumcoG": "xb5vrvb",
      "padding-kmVPX3": "x1yhy31z",
      "@media (max-width: 1100px)_gridTemplateColumns-kKrfhn": "x1kdochn",
      "@media (max-width: 680px)_gridTemplateColumns-kmCKJZ": "x2s4wb2",
      "@media (max-width: 680px)_padding-kHPQXn": "xl3jt3e",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/admin.js:557"
    },
    adminThreadIndexField: {
      "admin__adminStyles.adminThreadIndexField": "admin__adminStyles.adminThreadIndexField",
      "color-kMwMTN": "xo854b3",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "fontSize-kGuDYH": "x18xktdw",
      "fontWeight-k63SB2": "x1xlr1w8",
      "gap-kOIVth": "x17d4w8g",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/admin.js:572"
    },
    adminThreadIndexFilterActions: {
      "admin__adminStyles.adminThreadIndexFilterActions": "admin__adminStyles.adminThreadIndexFilterActions",
      "alignItems-kGNEyG": "xpqajaz",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x167g77z",
      "gridColumn-kBCFzs": "x1osaytk",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/admin.js:581"
    },
    adminThreadIndexState: {
      "admin__adminStyles.adminThreadIndexState": "admin__adminStyles.adminThreadIndexState",
      "alignItems-kGNEyG": "x6s0dn4",
      "color-kMwMTN": "xo854b3",
      "display-k1xSpc": "x78zum5",
      "flex-kUk6DE": "x98rzlu",
      "justifyContent-kjj79g": "xl56j7k",
      "minHeight-kAzted": "x1xaied3",
      "padding-kmVPX3": "xhdshsa",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/admin.js:587"
    },
    adminThreadIndexTableWrap: {
      "admin__adminStyles.adminThreadIndexTableWrap": "admin__adminStyles.adminThreadIndexTableWrap",
      "overflowX-kXHlph": "xw2csxc",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/admin.js:596"
    },
    adminThreadIndexTable: {
      "admin__adminStyles.adminThreadIndexTable": "admin__adminStyles.adminThreadIndexTable",
      "borderCollapse-kLvRdT": "x1mwwwfo",
      "fontSize-kGuDYH": "x1cup61c",
      "minWidth-k7Eaqz": "x1h6rjhl",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/admin.js:599"
    },
    adminThreadIndexTableHeader: {
      "admin__adminStyles.adminThreadIndexTableHeader": "admin__adminStyles.adminThreadIndexTableHeader",
      "backgroundColor-kWkggS": "x1ttc42c",
      "borderBottomColor-kL6WhQ": "xu964pa",
      "borderBottomStyle-kfdmCh": "x1q0q8m5",
      "borderBottomWidth-kt9PQ7": "xso031l",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "x18xktdw",
      "letterSpacing-kb6lSQ": "x2ujxvm",
      "padding-kmVPX3": "xi0fwqg",
      "textAlign-k9WMMc": "xdpxx8g",
      "textTransform-kP9fke": "xtvhhri",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/admin.js:605"
    },
    adminThreadIndexTableCell: {
      "admin__adminStyles.adminThreadIndexTableCell": "admin__adminStyles.adminThreadIndexTableCell",
      "borderBottomColor-kL6WhQ": "x1ws6nkb",
      "borderBottomStyle-kfdmCh": "x1q0q8m5",
      "borderBottomWidth-kt9PQ7": "xso031l",
      "padding-kmVPX3": "x1o2bzib",
      "verticalAlign-kXLuUW": "xxymvpz",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/admin.js:617"
    },
    adminThreadIndexThreadLink: {
      "admin__adminStyles.adminThreadIndexThreadLink": "admin__adminStyles.adminThreadIndexThreadLink",
      "color-kMwMTN": "xzam3hi",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "x1jnr06f",
      "maxWidth-ks0D6T": "x1lr1uin",
      "textDecoration-kybGjl": "x1hl2dhg",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/admin.js:624"
    },
    adminThreadIndexAccount: {
      "admin__adminStyles.adminThreadIndexAccount": "admin__adminStyles.adminThreadIndexAccount",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "x1jnr06f",
      "maxWidth-ks0D6T": "x16em4ew",
      "overflowWrap-kHjlTd": "xj0a0fe",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/admin.js:632"
    },
    adminThreadIndexPagination: {
      "admin__adminStyles.adminThreadIndexPagination": "admin__adminStyles.adminThreadIndexPagination",
      "alignItems-kGNEyG": "x6s0dn4",
      "color-kMwMTN": "xo854b3",
      "display-k1xSpc": "x78zum5",
      "fontSize-kGuDYH": "x18xktdw",
      "gap-kOIVth": "x1af02g3",
      "justifyContent-kjj79g": "x13a6bvl",
      "padding-kmVPX3": "x1kw0jey",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/admin.js:639"
    },
    adminThreadIndexTags: {
      "admin__adminStyles.adminThreadIndexTags": "admin__adminStyles.adminThreadIndexTags",
      "display-k1xSpc": "x78zum5",
      "flexWrap-kwnvtZ": "x1a02dak",
      "gap-kOIVth": "x1jnr06f",
      "marginTop-keoZOQ": "x1ok221b",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/admin.js:648"
    },
    adminThreadIndexTag: {
      "admin__adminStyles.adminThreadIndexTag": "admin__adminStyles.adminThreadIndexTag",
      "backgroundColor-kWkggS": "x1ttc42c",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "x9b3uko",
      "padding-kmVPX3": "x12ox6j3",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/admin.js:654"
    },
    adminThreadIndexTagFilters: {
      "admin__adminStyles.adminThreadIndexTagFilters": "admin__adminStyles.adminThreadIndexTagFilters",
      "display-k1xSpc": "x78zum5",
      "flexWrap-kwnvtZ": "x1a02dak",
      "gap-kOIVth": "x1nejdyq",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/admin.js:664"
    },
    adminThreadIndexTagFilter: {
      "admin__adminStyles.adminThreadIndexTagFilter": "admin__adminStyles.adminThreadIndexTagFilter",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xo854b3",
      "cursor-kkrTdU": "x1ypdohk",
      "fontFamily-kMv6JI": "xjb2p0i",
      "fontSize-kGuDYH": "x9b3uko",
      "padding-kmVPX3": "x10ed91l",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/admin.js:669"
    },
    adminThreadIndexTagFilterSelected: {
      "admin__adminStyles.adminThreadIndexTagFilterSelected": "admin__adminStyles.adminThreadIndexTagFilterSelected",
      "backgroundColor-kWkggS": "x1ahhr0g",
      "borderColor-kVAM5u": "x1kqwip6",
      "color-kMwMTN": "x4j61rs",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/admin.js:681"
    },
    adminThreadIndexTagOwner: {
      "admin__adminStyles.adminThreadIndexTagOwner": "admin__adminStyles.adminThreadIndexTagOwner",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "x9b3uko",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/admin.js:686"
    },
    adminLabelSection: {
      "admin__adminStyles.adminLabelSection": "admin__adminStyles.adminLabelSection",
      "alignItems-kGNEyG": "xpqajaz",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "x1665zp3",
      "gridTemplateColumns-kumcoG": "xnu81ud",
      "marginBottom-k1K539": "xieb3on",
      "@media (max-width: 680px)_alignItems-kXLlor": "xiavmr3",
      "@media (max-width: 680px)_gap-kabub6": "xtgzqqb",
      "@media (max-width: 680px)_gridTemplateColumns-kmCKJZ": "x2s4wb2",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/admin.js:690"
    },
    adminLabelActions: {
      "admin__adminStyles.adminLabelActions": "admin__adminStyles.adminLabelActions",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "x883omv",
      "gridTemplateColumns-kumcoG": "xxfwaov",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/admin.js:702"
    },
    adminAccountControlsSeparated: {
      "admin__adminStyles.adminAccountControlsSeparated": "admin__adminStyles.adminAccountControlsSeparated",
      "borderTopColor-kLZC3w": "xxxrwdy",
      "borderTopStyle-kPef9Z": "x13fuv20",
      "borderTopWidth-kEafiO": "x178xt8z",
      "paddingTop-kLKAdn": "x1cnzs8",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/admin.js:708"
    }
  };

  // components/my-agent-graphite-ui/stylex/shell.js
  var token10 = (name) => `var(--web-ui-${name})`;
  var ink10 = token10("color-text");
  var mutedInk10 = token10("color-text-muted");
  var paper10 = token10("color-surface-muted");
  var paperRaised10 = token10("color-surface");
  var paperMuted8 = token10("color-canvas");
  var surfaceSubtle4 = token10("color-surface-subtle");
  var rule10 = token10("color-border");
  var ruleStrong10 = token10("color-border-strong");
  var green10 = token10("color-accent");
  var greenHover2 = token10("color-accent-hover");
  var greenContrast6 = token10("color-accent-contrast");
  var greenWash8 = token10("color-accent-muted");
  var amber4 = token10("color-warning");
  var amberWash4 = token10("color-warning-muted");
  var red8 = token10("color-danger");
  var redWash6 = token10("color-danger-muted");
  var cloth4 = token10("color-surface-inverse");
  var inverseInk4 = token10("color-text-inverse");
  var overlay6 = token10("color-overlay");
  var blueInk4 = token10("color-info");
  var blueWash4 = token10("color-info-muted");
  var violetInk4 = token10("color-review");
  var violetWash4 = token10("color-review-muted");
  var sans8 = token10("font-family-sans");
  var display10 = token10("font-family-display");
  var mono8 = token10("font-family-mono");
  var typeMicro6 = token10("type-micro-size");
  var typeCaption8 = token10("type-caption-size");
  var typeLabel10 = token10("type-label-size");
  var typeBodySmall10 = token10("type-body-small-size");
  var typeHeadingSmall4 = token10("type-heading-small-size");
  var typeHeading6 = token10("type-heading-size");
  var radiusControl8 = token10("radius-control");
  var radiusPill8 = token10("radius-pill");
  var radiusCircle6 = token10("radius-circle");
  var elevationMenu6 = token10("elevation-menu");
  var elevationPanel2 = token10("elevation-panel");
  var elevationDialog4 = token10("elevation-dialog");
  var shellStyles2 = {
    appRoot: {
      "shell__shellStyles.appRoot": "shell__shellStyles.appRoot",
      "--agent-chat-surface": "x8upa4g",
      "--agent-chat-surface-muted": "xp4a3c0",
      "--agent-chat-surface-subtle": "x19rcizg",
      "--agent-chat-surface-inverse": "x1mqc4h8",
      "--agent-chat-text": "x11lju9d",
      "--agent-chat-text-muted": "x14b8o19",
      "--agent-chat-text-inverse": "x1fe90qi",
      "--agent-chat-bg": "x1e3db2m",
      "--agent-chat-fg": "x1cloh3g",
      "--agent-chat-muted": "xu6sdbt",
      "--agent-chat-border": "x1vezb3s",
      "--agent-chat-border-strong": "x139vtra",
      "--agent-chat-soft": "xas6jzm",
      "--agent-chat-accent": "xroimg6",
      "--agent-chat-accent-hover": "xo8tr68",
      "--agent-chat-accent-contrast": "x1ovf2xq",
      "--agent-chat-accent-muted": "xynilqd",
      "--agent-chat-danger": "xy73utq",
      "--agent-chat-danger-muted": "x15t71b1",
      "--agent-chat-success": "x1q1xnqg",
      "--agent-chat-success-muted": "x1sgit7m",
      "--agent-chat-warning": "xis01yg",
      "--agent-chat-warning-muted": "x2x7soz",
      "--agent-chat-info": "xkkzkin",
      "--agent-chat-info-muted": "x1by3rwn",
      "--agent-chat-review": "xt189mk",
      "--agent-chat-review-muted": "xxulot4",
      "--agent-chat-overlay": "xz8lner",
      "--agent-chat-elevation-menu": "xm6a9a4",
      "--agent-chat-elevation-panel": "xd14qpa",
      "--agent-chat-elevation-dialog": "xssgl9y",
      "backgroundColor-kWkggS": "x1ttc42c",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "x43irar",
      "height-kZKoxP": "xtdtrs8",
      "overflow-kVQacm": "xb3r6kr",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:46"
    },
    appRootEmbedded: {
      "shell__shellStyles.appRootEmbedded": "shell__shellStyles.appRootEmbedded",
      "height-kZKoxP": "x5yr21d",
      "minHeight-kAzted": "x2lwn1j",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:84"
    },
    frame: {
      "shell__shellStyles.frame": "shell__shellStyles.frame",
      "boxSizing-kB7OPa": "x9f619",
      "height-kZKoxP": "x5yr21d",
      "padding-kmVPX3": "x1dypa6k",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:88"
    },
    frameEmbedded: {
      "shell__shellStyles.frameEmbedded": "shell__shellStyles.frameEmbedded",
      "padding-kmVPX3": "x1717udv",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:93"
    },
    ledger: {
      "shell__shellStyles.ledger": "shell__shellStyles.ledger",
      "backgroundColor-kWkggS": "xq0kyp4",
      "borderColor-kVAM5u": "x1yi43by",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "display-k1xSpc": "xrvj5dj",
      "gridTemplateColumns-kumcoG": "x27w4e9",
      "height-kZKoxP": "x5yr21d",
      "minHeight-kAzted": "x2lwn1j",
      "overflow-kVQacm": "xb3r6kr",
      "position-kVAEAm": "x1n2onr6",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:96"
    },
    railResizeHandle: {
      "shell__shellStyles.railResizeHandle": "shell__shellStyles.railResizeHandle",
      "backgroundColor-kWkggS": "xjbqb8w xfwnd69 x6p8pi0",
      "borderStyle-ksu8eU": "xng3xce",
      "bottom-krVfgx": "x1ey2m1c",
      "cursor-kkrTdU": "xicojor",
      "left-kbCHJM": "x12045pp",
      "marginLeft-koQZXg": "x11yfylt",
      "outline-kI3sdo": "xtyp3i9",
      "outlineOffset-kInvED": "x1g40iwv",
      "padding-kmVPX3": "x1717udv",
      "position-kVAEAm": "x10l6tqk",
      "top-k87sOh": "x13vifvy",
      "touchAction-kFalU9": "x5ve5x3",
      "width-kzqmXN": "x1wc42o8",
      "zIndex-kY2c9j": "xzkaem6",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:108"
    },
    threadIndex: {
      "shell__shellStyles.threadIndex": "shell__shellStyles.threadIndex",
      "backgroundColor-kWkggS": "x1ttc42c",
      "borderRightColor-k26BEO": "x1v4kr91",
      "borderRightStyle-kSWEuD": "x32b0ac",
      "borderRightWidth-kWqL5O": "xs1s249",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "minHeight-kAzted": "x2lwn1j",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:128"
    },
    accountNav: {
      "shell__shellStyles.accountNav": "shell__shellStyles.accountNav",
      "borderTopColor-kLZC3w": "xi060kq",
      "borderTopStyle-kPef9Z": "x10xmss8",
      "borderTopWidth-kEafiO": "xmn4e3e",
      "flex-kUk6DE": "x3psx0u",
      "padding-kmVPX3": "xe8ttls",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:137"
    },
    accountNavLink: {
      "shell__shellStyles.accountNavLink": "shell__shellStyles.accountNavLink",
      "alignItems-kGNEyG": "x6s0dn4",
      "color-kMwMTN": "xzam3hi",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "xmmi0ta",
      "gridTemplateColumns-kumcoG": "xhmi0zq",
      "padding-kmVPX3": "xvooe5z",
      "textDecoration-kybGjl": "x1hl2dhg",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:144"
    },
    accountNavLinkMobile: {
      "shell__shellStyles.accountNavLinkMobile": "shell__shellStyles.accountNavLinkMobile",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "padding-kmVPX3": "x7z7khe",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:153"
    },
    accountNavMark: {
      "shell__shellStyles.accountNavMark": "shell__shellStyles.accountNavMark",
      "alignItems-kGNEyG": "x6s0dn4",
      "borderColor-kVAM5u": "x1yi43by",
      "borderRadius-kaIpWk": "x1rlkpou",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xo854b3",
      "display-k1xSpc": "x78zum5",
      "height-kZKoxP": "xd7y6wv",
      "justifyContent-kjj79g": "xl56j7k",
      "width-kzqmXN": "x23j0i4",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:161"
    },
    accountNavCopy: {
      "shell__shellStyles.accountNavCopy": "shell__shellStyles.accountNavCopy",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "fontSize-kGuDYH": "xyeytgb",
      "gap-kOIVth": "x195vfkc",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:173"
    },
    fieldLegend: {
      "shell__shellStyles.fieldLegend": "shell__shellStyles.fieldLegend",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "fontWeight-k63SB2": "x1xlr1w8",
      "letterSpacing-kb6lSQ": "x9pfba7",
      "marginBottom-k1K539": "xwoyzhm",
      "padding-kmVPX3": "x1717udv",
      "textTransform-kP9fke": "xtvhhri",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:179"
    },
    fieldHint: {
      "shell__shellStyles.fieldHint": "shell__shellStyles.fieldHint",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "x43irar",
      "fontSize-kGuDYH": "x18xktdw",
      "lineHeight-kLWn49": "xy07zmh",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:190"
    },
    effortField: {
      "shell__shellStyles.effortField": "shell__shellStyles.effortField",
      "borderStyle-ksu8eU": "xng3xce",
      "margin-kogj98": "x1ghz6dp",
      "minWidth-k7Eaqz": "xeuugli",
      "padding-kmVPX3": "x1717udv",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:196"
    },
    effortOptions: {
      "shell__shellStyles.effortOptions": "shell__shellStyles.effortOptions",
      "backgroundColor-kWkggS": "xq0kyp4",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "display-k1xSpc": "x78zum5",
      "flexWrap-kwnvtZ": "x1a02dak",
      "gap-kOIVth": "x1ed6fcf",
      "padding-kmVPX3": "x9ms5i6",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:202"
    },
    effortOption: {
      "shell__shellStyles.effortOption": "shell__shellStyles.effortOption",
      "flex-kUk6DE": "x5mp9sv",
      "whiteSpace-khDVqt": "xuxw1ft",
      "backgroundColor-kWkggS": "xjbqb8w x1xbp5r9",
      "borderColor-kVAM5u": "x9r1u3d",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xo854b3",
      "cursor-kkrTdU": "x1ypdohk",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "xyeytgb",
      "minHeight-kAzted": "x1rz828m",
      "outline-kI3sdo": "xtyp3i9",
      "outlineOffset-kInvED": "x1g40iwv",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:213"
    },
    effortOptionSelected: {
      "shell__shellStyles.effortOptionSelected": "shell__shellStyles.effortOptionSelected",
      "backgroundColor-kWkggS": "x1ahhr0g",
      "borderColor-kVAM5u": "x1kqwip6",
      "color-kMwMTN": "x4j61rs",
      "fontWeight-k63SB2": "x1xlr1w8",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:229"
    },
    iconButton: {
      "shell__shellStyles.iconButton": "shell__shellStyles.iconButton",
      "alignItems-kGNEyG": "x6s0dn4",
      "appearance-kysU6D": "xjyslct",
      "backgroundColor-kWkggS": "xjbqb8w x1ylul73",
      "borderColor-kVAM5u": "x9r1u3d x16znfdb",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xo854b3 x1f0c75h",
      "cursor-kkrTdU": "x1ypdohk x1s07b3s",
      "display-k1xSpc": "x3nfvp2",
      "height-kZKoxP": "x90ne7k",
      "justifyContent-kjj79g": "xl56j7k",
      "opacity-kSiTet": "x185tz0s",
      "outline-kI3sdo": "xfqlk9i",
      "outlineOffset-kInvED": "x1y3gkto",
      "padding-kmVPX3": "x1717udv",
      "width-kzqmXN": "x1691je0",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:235"
    },
    iconButtonHover: {
      "shell__shellStyles.iconButtonHover": "shell__shellStyles.iconButtonHover",
      "backgroundColor-kWkggS": "x1xbp5r9",
      "borderColor-kVAM5u": "x16znfdb",
      "color-kMwMTN": "x1f0c75h",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:254"
    },
    workspace: {
      "shell__shellStyles.workspace": "shell__shellStyles.workspace",
      "display-k1xSpc": "xrvj5dj",
      "gridTemplateColumns-kumcoG": "x1mkdm3x",
      "minHeight-kAzted": "x2lwn1j",
      "minWidth-k7Eaqz": "xeuugli",
      "position-kVAEAm": "x1n2onr6",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:259"
    },
    workspaceDrawerOpen: {
      "shell__shellStyles.workspaceDrawerOpen": "shell__shellStyles.workspaceDrawerOpen",
      "gridTemplateColumns-kumcoG": "x871eh",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:266"
    },
    chatSheet: {
      "shell__shellStyles.chatSheet": "shell__shellStyles.chatSheet",
      "backgroundColor-kWkggS": "xbfg7vj",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "minHeight-kAzted": "x2lwn1j",
      "minWidth-k7Eaqz": "xeuugli",
      "overflow-kVQacm": "xb3r6kr",
      "position-kVAEAm": "x1n2onr6",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:269"
    },
    sheetMasthead: {
      "shell__shellStyles.sheetMasthead": "shell__shellStyles.sheetMasthead",
      "alignItems-kGNEyG": "x1cy8zhl",
      "borderBottomColor-kL6WhQ": "xu964pa",
      "borderBottomStyle-kfdmCh": "xxdu08m",
      "borderBottomWidth-kt9PQ7": "x2x41l1",
      "display-k1xSpc": "x78zum5",
      "justifyContent-kjj79g": "x1qughib",
      "minHeight-kAzted": "xmku9ua",
      "padding-kmVPX3": "x1itair6",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:278"
    },
    learningMastheadActions: {
      "shell__shellStyles.learningMastheadActions": "shell__shellStyles.learningMastheadActions",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "flex-kUk6DE": "x3psx0u",
      "gap-kOIVth": "x883omv",
      "marginLeft-koQZXg": "xcco8mr",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:288"
    },
    chatBody: {
      "shell__shellStyles.chatBody": "shell__shellStyles.chatBody",
      "display-k1xSpc": "x78zum5",
      "flex-kUk6DE": "x98rzlu",
      "flexDirection-kXwgrk": "xdt5ytf",
      "minHeight-kAzted": "x2lwn1j",
      "overflow-kVQacm": "xb3r6kr",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:295"
    },
    chatBodyLearningWaiting: {
      "shell__shellStyles.chatBodyLearningWaiting": "shell__shellStyles.chatBodyLearningWaiting",
      "overflow-kVQacm": "xb3r6kr",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:302"
    },
    chatBodyLearningCollapsed: {
      "shell__shellStyles.chatBodyLearningCollapsed": "shell__shellStyles.chatBodyLearningCollapsed",
      "overflow-kVQacm": "xb3r6kr",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:305"
    },
    runningStatus: {
      "shell__shellStyles.runningStatus": "shell__shellStyles.runningStatus",
      "backgroundColor-kWkggS": "x1ahhr0g",
      "borderBottomColor-kL6WhQ": "x1ws6nkb",
      "borderBottomStyle-kfdmCh": "x1q0q8m5",
      "borderBottomWidth-kt9PQ7": "xso031l",
      "color-kMwMTN": "x4j61rs",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "xyeytgb",
      "fontWeight-k63SB2": "x1xlr1w8",
      "letterSpacing-kb6lSQ": "x9pfba7",
      "padding-kmVPX3": "x16lpjog",
      "textTransform-kP9fke": "xtvhhri",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:308"
    },
    runningStatusWaiting: {
      "shell__shellStyles.runningStatusWaiting": "shell__shellStyles.runningStatusWaiting",
      "backgroundColor-kWkggS": "xzur3x9",
      "color-kMwMTN": "x15u823f",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:321"
    },
    conversation: {
      "shell__shellStyles.conversation": "shell__shellStyles.conversation",
      "display-k1xSpc": "x78zum5",
      "flex-kUk6DE": "x98rzlu",
      "flexDirection-kXwgrk": "xdt5ytf",
      "minHeight-kAzted": "x2lwn1j",
      "overflow-kVQacm": "xb3r6kr",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:325"
    },
    conversationLearningWaiting: {
      "shell__shellStyles.conversationLearningWaiting": "shell__shellStyles.conversationLearningWaiting",
      "flex-kUk6DE": "x1cqoux5",
      "maxHeight-kskxy": "x7ab17h",
      "minHeight-kAzted": "x1edz59j",
      "@media (max-width: 620px)_minHeight-kYIKP1": "xx9fb44",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:332"
    },
    conversationLearningCollapsed: {
      "shell__shellStyles.conversationLearningCollapsed": "shell__shellStyles.conversationLearningCollapsed",
      "flex-kUk6DE": "x1cqoux5",
      "maxHeight-kskxy": "x7ab17h",
      "minHeight-kAzted": "x2lwn1j",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:340"
    },
    learningQuestionDock: {
      "shell__shellStyles.learningQuestionDock": "shell__shellStyles.learningQuestionDock",
      "borderTopColor-kLZC3w": "xi060kq",
      "borderTopStyle-kPef9Z": "x13fuv20",
      "borderTopWidth-kEafiO": "x178xt8z",
      "flex-kUk6DE": "xkz0k9k",
      "maxHeight-kskxy": "xlgbqdg",
      "minHeight-kAzted": "x2lwn1j",
      "overscrollBehavior-kZeWKH": "xish69e",
      "overflowX-kXHlph": "x6ikm8r",
      "overflowY-kORKVm": "x1odjw0f",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:345"
    },
    learningQuestionDockCollapsed: {
      "shell__shellStyles.learningQuestionDockCollapsed": "shell__shellStyles.learningQuestionDockCollapsed",
      "flex-kUk6DE": "x1l1gtpp",
      "maxHeight-kskxy": "xkgu5aw",
      "minHeight-kAzted": "x7ywyr2",
      "overflow-kVQacm": "xb3r6kr",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:356"
    },
    detailsTab: {
      "shell__shellStyles.detailsTab": "shell__shellStyles.detailsTab",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "x1ttc42c",
      "borderLeftColor-kaZRDh": "x1hc7a2l",
      "borderLeftStyle-k4WBpm": "x19ypqd9",
      "borderLeftWidth-kZ1KPB": "xe0pwq",
      "color-kMwMTN": "xo854b3",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "x883omv",
      "justifyContent-kjj79g": "x1nhvcw1",
      "paddingTop-kLKAdn": "xyamay9",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:362"
    },
    verticalLabel: {
      "shell__shellStyles.verticalLabel": "shell__shellStyles.verticalLabel",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "fontWeight-k63SB2": "x1xlr1w8",
      "letterSpacing-kb6lSQ": "x7447wj",
      "textOrientation-kcEaeG": "xkl006f",
      "textTransform-kP9fke": "xtvhhri",
      "writingMode-kW8zPn": "x98t3bc",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:376"
    },
    detailsDrawer: {
      "shell__shellStyles.detailsDrawer": "shell__shellStyles.detailsDrawer",
      "backgroundColor-kWkggS": "xq0kyp4",
      "borderLeftColor-kaZRDh": "x1hc7a2l",
      "borderLeftStyle-k4WBpm": "x19ypqd9",
      "borderLeftWidth-kZ1KPB": "xe0pwq",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "minHeight-kAzted": "x2lwn1j",
      "overflow-kVQacm": "xb3r6kr",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:385"
    },
    mobileAppRoot: {
      "shell__shellStyles.mobileAppRoot": "shell__shellStyles.mobileAppRoot",
      "backgroundColor-kWkggS": "x1ttc42c",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "x43irar",
      "height-kZKoxP": "xtdtrs8",
      "minHeight-kAzted": "x1ov3xa9",
      "overflow-kVQacm": "xb3r6kr",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:395"
    },
    mobileAppRootEmbedded: {
      "shell__shellStyles.mobileAppRootEmbedded": "shell__shellStyles.mobileAppRootEmbedded",
      "height-kZKoxP": "x5yr21d",
      "minHeight-kAzted": "x2lwn1j",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:403"
    },
    mobileMain: {
      "shell__shellStyles.mobileMain": "shell__shellStyles.mobileMain",
      "height-kZKoxP": "x5yr21d",
      "minHeight-kAzted": "x2lwn1j",
      "overflowY-kORKVm": "x1odjw0f",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:407"
    },
    mobileListPage: {
      "shell__shellStyles.mobileListPage": "shell__shellStyles.mobileListPage",
      "boxSizing-kB7OPa": "x9f619",
      "minHeight-kAzted": "x1us19tq",
      "padding-kmVPX3": "x1w5jbol",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:412"
    },
    mobileKicker: {
      "shell__shellStyles.mobileKicker": "shell__shellStyles.mobileKicker",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "fontWeight-k63SB2": "xuv8nkb",
      "letterSpacing-kb6lSQ": "x1labic3",
      "textTransform-kP9fke": "xtvhhri",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:417"
    },
    mobileChat: {
      "shell__shellStyles.mobileChat": "shell__shellStyles.mobileChat",
      "backgroundColor-kWkggS": "xbfg7vj",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "height-kZKoxP": "x5yr21d",
      "minHeight-kAzted": "x2lwn1j",
      "overflow-kVQacm": "xb3r6kr",
      "position-kVAEAm": "x1n2onr6",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:425"
    },
    mobileTopbar: {
      "shell__shellStyles.mobileTopbar": "shell__shellStyles.mobileTopbar",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "xq0kyp4",
      "borderBottomColor-kL6WhQ": "xu964pa",
      "borderBottomStyle-kfdmCh": "xxdu08m",
      "borderBottomWidth-kt9PQ7": "x2x41l1",
      "display-k1xSpc": "x78zum5",
      "flex-kUk6DE": "x3psx0u",
      "gap-kOIVth": "xmmi0ta",
      "padding-kmVPX3": "xff4jc2",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:434"
    },
    mobileIconButton: {
      "shell__shellStyles.mobileIconButton": "shell__shellStyles.mobileIconButton",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "xfyv0b1",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xzam3hi",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x3nfvp2",
      "flex-kUk6DE": "x3psx0u",
      "height-kZKoxP": "x90ne7k",
      "justifyContent-kjj79g": "xl56j7k",
      "opacity-kSiTet": "x1t5pwa4",
      "padding-kmVPX3": "x1717udv",
      "width-kzqmXN": "x1691je0",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:445"
    },
    mobileTopbarTitle: {
      "shell__shellStyles.mobileTopbarTitle": "shell__shellStyles.mobileTopbarTitle",
      "flex-kUk6DE": "x98rzlu",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:462"
    },
    mobileTopbarHeading: {
      "shell__shellStyles.mobileTopbarHeading": "shell__shellStyles.mobileTopbarHeading",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "x1g2vprg",
      "fontWeight-k63SB2": "x1s688f",
      "margin-kogj98": "x1cpde12",
      "overflow-kVQacm": "xb3r6kr",
      "textOverflow-kg5iWk": "xlyipyv",
      "whiteSpace-khDVqt": "xuxw1ft",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:466"
    },
    mobileChatBody: {
      "shell__shellStyles.mobileChatBody": "shell__shellStyles.mobileChatBody",
      "display-k1xSpc": "x78zum5",
      "flex-kUk6DE": "x98rzlu",
      "flexDirection-kXwgrk": "xdt5ytf",
      "minHeight-kAzted": "x2lwn1j",
      "overflow-kVQacm": "xb3r6kr",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:476"
    },
    mobileConversation: {
      "shell__shellStyles.mobileConversation": "shell__shellStyles.mobileConversation",
      "display-k1xSpc": "x78zum5",
      "flex-kUk6DE": "x98rzlu",
      "flexDirection-kXwgrk": "xdt5ytf",
      "minHeight-kAzted": "x2lwn1j",
      "overflow-kVQacm": "xb3r6kr",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:483"
    },
    mobileComposer: {
      "shell__shellStyles.mobileComposer": "shell__shellStyles.mobileComposer",
      "borderTopColor-kLZC3w": "xi060kq",
      "borderTopStyle-kPef9Z": "x13fuv20",
      "borderTopWidth-kEafiO": "x178xt8z",
      "flex-kUk6DE": "x3psx0u",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:490"
    },
    mobileDetailsLayer: {
      "shell__shellStyles.mobileDetailsLayer": "shell__shellStyles.mobileDetailsLayer",
      "inset-kpwlN0": "x10a8y8t",
      "position-kVAEAm": "xixxii4",
      "zIndex-kY2c9j": "x1i7x82i",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:496"
    },
    mobileDetailsBackdrop: {
      "shell__shellStyles.mobileDetailsBackdrop": "shell__shellStyles.mobileDetailsBackdrop",
      "backgroundColor-kWkggS": "x1ixf6sa",
      "borderStyle-ksu8eU": "xng3xce",
      "cursor-kkrTdU": "x1ypdohk",
      "inset-kpwlN0": "x10a8y8t",
      "position-kVAEAm": "x10l6tqk",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:501"
    },
    mobileDetailsDrawer: {
      "shell__shellStyles.mobileDetailsDrawer": "shell__shellStyles.mobileDetailsDrawer",
      "backgroundColor-kWkggS": "xq0kyp4",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "inset-kpwlN0": "x6212ri",
      "maxWidth-ks0D6T": "x193iq5w",
      "overflow-kVQacm": "xb3r6kr",
      "position-kVAEAm": "x10l6tqk",
      "width-kzqmXN": "x1x1bxnm",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:508"
    },
    mobileDetailsHeader: {
      "shell__shellStyles.mobileDetailsHeader": "shell__shellStyles.mobileDetailsHeader",
      "alignItems-kGNEyG": "x6s0dn4",
      "borderBottomColor-kL6WhQ": "xu964pa",
      "borderBottomStyle-kfdmCh": "xxdu08m",
      "borderBottomWidth-kt9PQ7": "x2x41l1",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x1v2ro7d",
      "justifyContent-kjj79g": "x13a6bvl",
      "padding-kmVPX3": "x1dqiyqe",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:518"
    },
    mobileDetailsBody: {
      "shell__shellStyles.mobileDetailsBody": "shell__shellStyles.mobileDetailsBody",
      "flex-kUk6DE": "x98rzlu",
      "minHeight-kAzted": "x2lwn1j",
      "overflowY-kORKVm": "x1odjw0f",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:528"
    },
    drawerHeader: {
      "shell__shellStyles.drawerHeader": "shell__shellStyles.drawerHeader",
      "alignItems-kGNEyG": "x6s0dn4",
      "borderBottomColor-kL6WhQ": "xu964pa",
      "borderBottomStyle-kfdmCh": "xxdu08m",
      "borderBottomWidth-kt9PQ7": "x2x41l1",
      "display-k1xSpc": "x78zum5",
      "justifyContent-kjj79g": "x13a6bvl",
      "padding-kmVPX3": "x100uz4",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:533"
    },
    drawerBody: {
      "shell__shellStyles.drawerBody": "shell__shellStyles.drawerBody",
      "flex-kUk6DE": "x98rzlu",
      "minHeight-kAzted": "x2lwn1j",
      "overflow-kVQacm": "xb3r6kr",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:542"
    },
    detailsPanel: {
      "shell__shellStyles.detailsPanel": "shell__shellStyles.detailsPanel",
      "backgroundColor-kWkggS": "xq0kyp4",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "height-kZKoxP": "x5yr21d",
      "minHeight-kAzted": "x2lwn1j",
      "overflow-kVQacm": "xb3r6kr",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:547"
    },
    detailsContent: {
      "shell__shellStyles.detailsContent": "shell__shellStyles.detailsContent",
      "display-k1xSpc": "x78zum5",
      "flex-kUk6DE": "x98rzlu",
      "flexDirection-kXwgrk": "xdt5ytf",
      "minHeight-kAzted": "x2lwn1j",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:555"
    },
    detailBody: {
      "shell__shellStyles.detailBody": "shell__shellStyles.detailBody",
      "flex-kUk6DE": "x98rzlu",
      "minHeight-kAzted": "x2lwn1j",
      "overflowY-kORKVm": "x1odjw0f",
      "padding-kmVPX3": "xc7ga6q",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:561"
    },
    detailSection: {
      "shell__shellStyles.detailSection": "shell__shellStyles.detailSection",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "marginBottom-k1K539": "xyorhqc",
      "overflow-kVQacm": "xb3r6kr",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:567"
    },
    detailSectionHeader: {
      "shell__shellStyles.detailSectionHeader": "shell__shellStyles.detailSectionHeader",
      "borderBottomColor-kL6WhQ": "x1ws6nkb",
      "borderBottomStyle-kfdmCh": "x1q0q8m5",
      "borderBottomWidth-kt9PQ7": "xso031l",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "fontWeight-k63SB2": "xuv8nkb",
      "letterSpacing-kb6lSQ": "x7447wj",
      "padding-kmVPX3": "xmodlgq",
      "textTransform-kP9fke": "xtvhhri",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:576"
    },
    detailSectionBody: {
      "shell__shellStyles.detailSectionBody": "shell__shellStyles.detailSectionBody",
      "padding-kmVPX3": "x7z7khe",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:588"
    },
    detailInlineList: {
      "shell__shellStyles.detailInlineList": "shell__shellStyles.detailInlineList",
      "color-kMwMTN": "xo854b3",
      "display-k1xSpc": "x78zum5",
      "flexWrap-kwnvtZ": "x1a02dak",
      "fontSize-kGuDYH": "xyeytgb",
      "gap-kOIVth": "xjo5v5k",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:591"
    },
    detailStack: {
      "shell__shellStyles.detailStack": "shell__shellStyles.detailStack",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "x167g77z",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:598"
    },
    detailForm: {
      "shell__shellStyles.detailForm": "shell__shellStyles.detailForm",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "x167g77z",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:603"
    },
    detailPath: {
      "shell__shellStyles.detailPath": "shell__shellStyles.detailPath",
      "backgroundColor-kWkggS": "x1ttc42c",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "lineHeight-kLWn49": "xfrs9s4",
      "overflowWrap-kHjlTd": "xj0a0fe",
      "padding-kmVPX3": "xup17s2",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:608"
    },
    detailCollapsible: {
      "shell__shellStyles.detailCollapsible": "shell__shellStyles.detailCollapsible",
      "backgroundColor-kWkggS": "xq0kyp4",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "overflow-kVQacm": "xb3r6kr",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:623"
    },
    detailCollapsibleTrigger: {
      "shell__shellStyles.detailCollapsibleTrigger": "shell__shellStyles.detailCollapsibleTrigger",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "xjbqb8w xfyv0b1",
      "borderStyle-ksu8eU": "xng3xce",
      "color-kMwMTN": "xzam3hi",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x78zum5",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "fontWeight-k63SB2": "x1xlr1w8",
      "gap-kOIVth": "x167g77z",
      "letterSpacing-kb6lSQ": "x1vyo3qp",
      "minHeight-kAzted": "xu97haq",
      "outline-kI3sdo": "xtyp3i9",
      "outlineOffset-kInvED": "x1bqaal",
      "padding-kmVPX3": "x1qmqqgu",
      "textAlign-k9WMMc": "xdpxx8g",
      "textTransform-kP9fke": "xtvhhri",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:631"
    },
    detailCollapsiblePanel: {
      "shell__shellStyles.detailCollapsiblePanel": "shell__shellStyles.detailCollapsiblePanel",
      "borderTopColor-kLZC3w": "xxxrwdy",
      "borderTopStyle-kPef9Z": "x13fuv20",
      "borderTopWidth-kEafiO": "x178xt8z",
      "padding-kmVPX3": "xskserf",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:651"
    },
    detailRowDisclosure: {
      "shell__shellStyles.detailRowDisclosure": "shell__shellStyles.detailRowDisclosure",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "overflow-kVQacm": "xb3r6kr",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:659"
    },
    detailRowTrigger: {
      "shell__shellStyles.detailRowTrigger": "shell__shellStyles.detailRowTrigger",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "xjbqb8w xfyv0b1",
      "borderStyle-ksu8eU": "xng3xce",
      "color-kMwMTN": "xzam3hi",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x78zum5",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "fontWeight-k63SB2": "x1xlr1w8",
      "gap-kOIVth": "x1j9xkj6",
      "outline-kI3sdo": "xtyp3i9",
      "outlineOffset-kInvED": "x1bqaal",
      "padding-kmVPX3": "x1qmqqgu",
      "textAlign-k9WMMc": "xdpxx8g",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:667"
    },
    detailRowPanel: {
      "shell__shellStyles.detailRowPanel": "shell__shellStyles.detailRowPanel",
      "borderTopColor-kLZC3w": "xxxrwdy",
      "borderTopStyle-kPef9Z": "x13fuv20",
      "borderTopWidth-kEafiO": "x178xt8z",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "xyeytgb",
      "lineHeight-kLWn49": "x1evy7pa",
      "overflowWrap-kHjlTd": "xj0a0fe",
      "padding-kmVPX3": "xw7j2vy",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:684"
    },
    detailMeta: {
      "shell__shellStyles.detailMeta": "shell__shellStyles.detailMeta",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "lineHeight-kLWn49": "x1evy7pa",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:694"
    },
    detailEmpty: {
      "shell__shellStyles.detailEmpty": "shell__shellStyles.detailEmpty",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "x1cup61c",
      "lineHeight-kLWn49": "x1evy7pa",
      "padding-kmVPX3": "xztvwtv",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:700"
    },
    detailMeter: {
      "shell__shellStyles.detailMeter": "shell__shellStyles.detailMeter",
      "padding-kmVPX3": "xlzad01",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:707"
    },
    detailMeterContent: {
      "shell__shellStyles.detailMeterContent": "shell__shellStyles.detailMeterContent",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "x1j9xkj6",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:710"
    },
    detailMeterLabel: {
      "shell__shellStyles.detailMeterLabel": "shell__shellStyles.detailMeterLabel",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "lineHeight-kLWn49": "x37zpob",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:715"
    },
    detailMeterTrack: {
      "shell__shellStyles.detailMeterTrack": "shell__shellStyles.detailMeterTrack",
      "backgroundColor-kWkggS": "x1ttc42c",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderRadius-kaIpWk": "x1nj7uno",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "height-kZKoxP": "xols6we",
      "overflow-kVQacm": "xb3r6kr",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:721"
    },
    detailMeterFill: {
      "shell__shellStyles.detailMeterFill": "shell__shellStyles.detailMeterFill",
      "height-kZKoxP": "x5yr21d",
      "minWidth-k7Eaqz": "xgc0pbm",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:730"
    },
    detailCode: {
      "shell__shellStyles.detailCode": "shell__shellStyles.detailCode",
      "backgroundColor-kWkggS": "x1ttc42c",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "xyeytgb",
      "lineHeight-kLWn49": "x1evy7pa",
      "margin-kogj98": "x1ghz6dp",
      "maxHeight-kskxy": "x9v6m0g",
      "overflowY-kORKVm": "x1odjw0f",
      "padding-kmVPX3": "xskserf",
      "whiteSpace-khDVqt": "x126k92a",
      "wordBreak-kTgw9": "x13faqbe",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:734"
    },
    modalOverlay: {
      "shell__shellStyles.modalOverlay": "shell__shellStyles.modalOverlay",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "x1ixf6sa",
      "display-k1xSpc": "x78zum5",
      "inset-kpwlN0": "x10a8y8t",
      "justifyContent-kjj79g": "xl56j7k",
      "padding-kmVPX3": "xggk2y7",
      "position-kVAEAm": "xixxii4",
      "zIndex-kY2c9j": "x1478y4x",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:750"
    },
    modal: {
      "shell__shellStyles.modal": "shell__shellStyles.modal",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x1yi43by",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "maxHeight-kskxy": "xy2oaap",
      "overflow-kVQacm": "xb3r6kr",
      "width-kzqmXN": "x1cy49o3",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:760"
    },
    modalHeader: {
      "shell__shellStyles.modalHeader": "shell__shellStyles.modalHeader",
      "alignItems-kGNEyG": "x6s0dn4",
      "borderBottomColor-kL6WhQ": "xu964pa",
      "borderBottomStyle-kfdmCh": "xxdu08m",
      "borderBottomWidth-kt9PQ7": "x2x41l1",
      "display-k1xSpc": "x78zum5",
      "justifyContent-kjj79g": "x1qughib",
      "padding-kmVPX3": "xwown0",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:772"
    },
    modalTitle: {
      "shell__shellStyles.modalTitle": "shell__shellStyles.modalTitle",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "xypbdpq",
      "margin-kogj98": "x1ghz6dp",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:781"
    },
    modalBody: {
      "shell__shellStyles.modalBody": "shell__shellStyles.modalBody",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "x1aut5rd",
      "minHeight-kAzted": "x2lwn1j",
      "overflowY-kORKVm": "x1odjw0f",
      "padding-kmVPX3": "xcaa3tu",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:786"
    },
    modalFooter: {
      "shell__shellStyles.modalFooter": "shell__shellStyles.modalFooter",
      "alignItems-kGNEyG": "x6s0dn4",
      "borderTopColor-kLZC3w": "xxxrwdy",
      "borderTopStyle-kPef9Z": "x13fuv20",
      "borderTopWidth-kEafiO": "x178xt8z",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x167g77z",
      "justifyContent-kjj79g": "x13a6bvl",
      "padding-kmVPX3": "x140b5qe",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:794"
    },
    label: {
      "shell__shellStyles.label": "shell__shellStyles.label",
      "color-kMwMTN": "xo854b3",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "fontWeight-k63SB2": "x1xlr1w8",
      "gap-kOIVth": "x17d4w8g",
      "letterSpacing-kb6lSQ": "x1dor1uw",
      "textTransform-kP9fke": "xtvhhri",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:804"
    },
    linkButton: {
      "shell__shellStyles.linkButton": "shell__shellStyles.linkButton",
      "backgroundColor-kWkggS": "xjbqb8w",
      "borderStyle-ksu8eU": "xng3xce",
      "color-kMwMTN": "x4j61rs",
      "cursor-kkrTdU": "x1ypdohk",
      "fontFamily-kMv6JI": "xjb2p0i",
      "fontSize-kGuDYH": "x1cup61c",
      "padding-kmVPX3": "x1717udv",
      "textAlign-k9WMMc": "xdpxx8g",
      "textDecoration-kybGjl": "x1bvjpef",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:815"
    },
    fieldHeaderRow: {
      "shell__shellStyles.fieldHeaderRow": "shell__shellStyles.fieldHeaderRow",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x167g77z",
      "justifyContent-kjj79g": "x1qughib",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:826"
    },
    fieldHeaderAction: {
      "shell__shellStyles.fieldHeaderAction": "shell__shellStyles.fieldHeaderAction",
      "alignItems-kGNEyG": "x6s0dn4",
      "appearance-kysU6D": "xjyslct",
      "backgroundColor-kWkggS": "xjbqb8w x1ylul73",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "xng3xce",
      "color-kMwMTN": "x4j61rs xncbdvr",
      "cursor-kkrTdU": "x1ypdohk x1s07b3s",
      "display-k1xSpc": "x3nfvp2",
      "flexShrink-kmuXW": "x2lah0s",
      "fontFamily-kMv6JI": "x43irar",
      "fontSize-kGuDYH": "xyeytgb",
      "fontWeight-k63SB2": "xk50ysn",
      "gap-kOIVth": "x1jnr06f",
      "lineHeight-kLWn49": "x1u7k74",
      "margin-kogj98": "x1acv0fa",
      "outline-kI3sdo": "xtyp3i9",
      "outlineOffset-kInvED": "x1y3gkto",
      "padding-kmVPX3": "x1dumkz1",
      "whiteSpace-khDVqt": "xuxw1ft",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:833"
    },
    folderEmptyState: {
      "shell__shellStyles.folderEmptyState": "shell__shellStyles.folderEmptyState",
      "alignItems-kGNEyG": "x1cy8zhl",
      "backgroundColor-kWkggS": "xq0kyp4",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "x883omv",
      "padding-kmVPX3": "x6yrr3s",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:854"
    },
    folderEmptyCopy: {
      "shell__shellStyles.folderEmptyCopy": "shell__shellStyles.folderEmptyCopy",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "x43irar",
      "fontSize-kGuDYH": "x1cup61c",
      "lineHeight-kLWn49": "xfrs9s4",
      "margin-kogj98": "x1ghz6dp",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:866"
    },
    workspaceDetailsAvailable: {
      "shell__shellStyles.workspaceDetailsAvailable": "shell__shellStyles.workspaceDetailsAvailable",
      "gridTemplateColumns-kumcoG": "x455il0",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:873"
    },
    detailRefreshStatus: {
      "shell__shellStyles.detailRefreshStatus": "shell__shellStyles.detailRefreshStatus",
      "backgroundColor-kWkggS": "xdhltx3",
      "borderBottomColor-kL6WhQ": "xxgfo9o",
      "borderBottomStyle-kfdmCh": "x1q0q8m5",
      "borderBottomWidth-kt9PQ7": "xso031l",
      "color-kMwMTN": "x7xlkyz",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "padding-kmVPX3": "xhrpmxf",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:876"
    },
    detailLoadError: {
      "shell__shellStyles.detailLoadError": "shell__shellStyles.detailLoadError",
      "alignItems-kGNEyG": "x1cy8zhl",
      "color-kMwMTN": "xo854b3",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "fontSize-kGuDYH": "x1cup61c",
      "gap-kOIVth": "x883omv",
      "lineHeight-kLWn49": "x1evy7pa",
      "padding-kmVPX3": "x5rnbve",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:886"
    },
    detailSkeleton: {
      "shell__shellStyles.detailSkeleton": "shell__shellStyles.detailSkeleton",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "x883omv",
      "overflow-kVQacm": "xb3r6kr",
      "padding-kmVPX3": "xc7ga6q",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:896"
    },
    detailSkeletonSection: {
      "shell__shellStyles.detailSkeletonSection": "shell__shellStyles.detailSkeletonSection",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "xmmi0ta",
      "padding-kmVPX3": "x7z7khe",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:903"
    },
    detailSkeletonLabel: {
      "shell__shellStyles.detailSkeletonLabel": "shell__shellStyles.detailSkeletonLabel",
      "backgroundColor-kWkggS": "x2g18bg",
      "borderRadius-kaIpWk": "xnazypp",
      "height-kZKoxP": "xdk7pt",
      "marginBottom-k1K539": "xahult9",
      "opacity-kSiTet": "x1ks1olk",
      "width-kzqmXN": "x1iy3nof",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:914"
    },
    detailSkeletonLine: {
      "shell__shellStyles.detailSkeletonLine": "shell__shellStyles.detailSkeletonLine",
      "backgroundColor-kWkggS": "x1ttc42c",
      "borderRadius-kaIpWk": "xnazypp",
      "height-kZKoxP": "x1kpxq89",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:922"
    },
    detailStatistics: {
      "shell__shellStyles.detailStatistics": "shell__shellStyles.detailStatistics",
      "marginBlock-kqGvvJ": "xjvwokm",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:927"
    },
    detailStatisticRow: {
      "shell__shellStyles.detailStatisticRow": "shell__shellStyles.detailStatisticRow",
      "alignItems-kGNEyG": "x1pha0wt",
      "borderTopColor-kLZC3w": "xza5tr9",
      "borderTopStyle-kPef9Z": "x13fuv20",
      "borderTopWidth-kEafiO": "x972fbf x10n88xp",
      "color-kMwMTN": "xo854b3",
      "columnGap-k1C7PZ": "x1amjocr",
      "display-k1xSpc": "xrvj5dj",
      "fontSize-kGuDYH": "xyeytgb",
      "gridTemplateColumns-kumcoG": "xju1xpo",
      "paddingBlock-k8WAf4": "xifx94n",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:930"
    },
    detailStatisticValue: {
      "shell__shellStyles.detailStatisticValue": "shell__shellStyles.detailStatisticValue",
      "color-kMwMTN": "xzam3hi",
      "fontVariantNumeric-kcqcaj": "xss6m8b",
      "fontWeight-k63SB2": "x19s9jnd",
      "marginInlineStart-keTefX": "x1lziwak",
      "textAlign-k9WMMc": "xp4054r",
      $$css: "my-agent:components/my-agent-graphite-ui/stylex/shell.js:942"
    }
  };

  // components/my-agent-minimal-ui/stylex/composer.js
  var composerStyles3 = {
    composerBand: {
      "composer__composerStyles.composerBand": "composer__composerStyles.composerBand",
      "backgroundColor-kWkggS": "xjbqb8w",
      "boxSizing-kB7OPa": "x9f619",
      "flexShrink-kmuXW": "x2lah0s",
      "paddingBlock-k8WAf4": "x17hg8zq",
      "paddingInline-kg3NbH": "x1eiabuz",
      "position-kVAEAm": "x1n2onr6",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/composer.js:6"
    },
    composerShell: {
      "composer__composerStyles.composerShell": "composer__composerStyles.composerShell",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "x168ap1u",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/composer.js:14"
    },
    composerBox: {
      "composer__composerStyles.composerBox": "composer__composerStyles.composerBox",
      "backgroundColor-kWkggS": "xq0kyp4 x5hu2ue",
      "borderRadius-kaIpWk": "x4pepcl",
      "borderStyle-ksu8eU": "xng3xce",
      "boxSizing-kB7OPa": "x9f619",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "xb9movc",
      "paddingBlock-k8WAf4": "x1cxz03x",
      "paddingInline-kg3NbH": "xh5gv1i",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/composer.js:20"
    },
    composerEditor: {
      "composer__composerStyles.composerEditor": "composer__composerStyles.composerEditor",
      "backgroundColor-kWkggS": "xjbqb8w",
      "borderStyle-ksu8eU": "xng3xce",
      "boxSizing-kB7OPa": "x9f619",
      "color-kMwMTN": "xzam3hi",
      "display-k1xSpc": "x1lliihq",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "xgpeb6w",
      "lineHeight-kLWn49": "xsm23h4",
      "maxHeight-kskxy": "x1hkcv85",
      "minHeight-kAzted": "x1wiwyrm",
      "outline-kI3sdo": "xk2swo9",
      "overflowY-kORKVm": "x1odjw0f",
      "paddingBlock-k8WAf4": "x12mau8q",
      "paddingInline-kg3NbH": "x4fbfiq",
      "resize-kHenm0": "xtt52l0",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/composer.js:34"
    },
    composerToolbar: {
      "composer__composerStyles.composerToolbar": "composer__composerStyles.composerToolbar",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x1baocgg",
      "justifyContent-kjj79g": "x1qughib",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/composer.js:52"
    },
    composerToolbarGroup: {
      "composer__composerStyles.composerToolbarGroup": "composer__composerStyles.composerToolbarGroup",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x1i5ola1",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/composer.js:59"
    },
    composerModelTrigger: {
      "composer__composerStyles.composerModelTrigger": "composer__composerStyles.composerModelTrigger",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "xjbqb8w",
      "borderStyle-ksu8eU": "xng3xce",
      "color-kMwMTN": "xo854b3 x1f0c75h",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x3nfvp2",
      "fontSize-kGuDYH": "x4z9k3i",
      "gap-kOIVth": "x1i5ola1",
      "height-kZKoxP": "x1gnnpzl",
      "maxWidth-ks0D6T": "xucsts",
      "minWidth-k7Eaqz": "xeuugli",
      "paddingInline-kg3NbH": "xzlrgxw",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/composer.js:65"
    },
    composerModelName: {
      "composer__composerStyles.composerModelName": "composer__composerStyles.composerModelName",
      "overflow-kVQacm": "xb3r6kr",
      "textOverflow-kg5iWk": "xlyipyv",
      "whiteSpace-khDVqt": "xuxw1ft",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/composer.js:79"
    },
    composerModelPopover: {
      "composer__composerStyles.composerModelPopover": "composer__composerStyles.composerModelPopover",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "bottom-krVfgx": "xdlbh9d",
      "boxShadow-kGVxlE": "xhey1pd",
      "boxSizing-kB7OPa": "x9f619",
      "color-kMwMTN": "xzam3hi",
      "fontSize-kGuDYH": "x4z9k3i",
      "left-kbCHJM": "xcmu3r9",
      "margin-kogj98": "x1ghz6dp",
      "maxHeight-kskxy": "x1u4bd8g",
      "overflowWrap-kHjlTd": "xj0a0fe",
      "padding-kmVPX3": "x1sk86g5",
      "right-kCIrl2": "xwukr4l",
      "top-k87sOh": "x80663w",
      "width-kzqmXN": "x13fw8lv",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/composer.js:84"
    },
    composerModelRow: {
      "composer__composerStyles.composerModelRow": "composer__composerStyles.composerModelRow",
      "display-k1xSpc": "x78zum5",
      "flexWrap-kwnvtZ": "x1a02dak",
      "gap-kOIVth": "x168ap1u",
      "justifyContent-kjj79g": "x1qughib",
      "marginTop-keoZOQ": "xa47gdo",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/composer.js:104"
    },
    composerIconButton: {
      "composer__composerStyles.composerIconButton": "composer__composerStyles.composerIconButton",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "xjbqb8w x1ylul73",
      "borderStyle-ksu8eU": "xng3xce",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "color-kMwMTN": "xo854b3",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x1s85apg x1fyxc0o",
      "height-kZKoxP": "x1gnnpzl",
      "justifyContent-kjj79g": "xl56j7k",
      "opacity-kSiTet": "x1t5pwa4",
      "padding-kmVPX3": "x1717udv",
      "width-kzqmXN": "x1849jeq",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/composer.js:111"
    },
    composerPrimaryButton: {
      "composer__composerStyles.composerPrimaryButton": "composer__composerStyles.composerPrimaryButton",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "xisamgg x1y2ag8f x1oqui1x",
      "borderStyle-ksu8eU": "xng3xce",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "color-kMwMTN": "xzn77dy xncbdvr",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x3nfvp2",
      "height-kZKoxP": "x1gnnpzl",
      "justifyContent-kjj79g": "xl56j7k",
      "opacity-kSiTet": "xk0mbs4",
      "padding-kmVPX3": "x1717udv",
      "width-kzqmXN": "x1849jeq",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/composer.js:128"
    },
    composerDangerButton: {
      "composer__composerStyles.composerDangerButton": "composer__composerStyles.composerDangerButton",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "xdknhm1",
      "borderStyle-ksu8eU": "xng3xce",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "color-kMwMTN": "xhlxirx",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x3nfvp2",
      "height-kZKoxP": "x1gnnpzl",
      "justifyContent-kjj79g": "xl56j7k",
      "padding-kmVPX3": "x1717udv",
      "width-kzqmXN": "x1849jeq",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/composer.js:149"
    },
    composerAttachments: {
      "composer__composerStyles.composerAttachments": "composer__composerStyles.composerAttachments",
      "borderTopColor-kLZC3w": "xxxrwdy",
      "borderTopStyle-kPef9Z": "x13fuv20",
      "borderTopWidth-kEafiO": "x178xt8z",
      "display-k1xSpc": "x1s85apg",
      "flexWrap-kwnvtZ": "x1a02dak",
      "gap-kOIVth": "x168ap1u",
      "paddingTop-kLKAdn": "x1r0yrgj",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/composer.js:162"
    },
    composerAttachmentsVisible: {
      "composer__composerStyles.composerAttachmentsVisible": "composer__composerStyles.composerAttachmentsVisible",
      "display-k1xSpc": "x78zum5",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/composer.js:171"
    },
    composerAttachment: {
      "composer__composerStyles.composerAttachment": "composer__composerStyles.composerAttachment",
      "alignItems-kGNEyG": "x1cy8zhl",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "x1i5ola1",
      "maxWidth-ks0D6T": "x1chcg4z",
      "position-kVAEAm": "x1n2onr6",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/composer.js:174"
    },
    composerAttachmentImage: {
      "composer__composerStyles.composerAttachmentImage": "composer__composerStyles.composerAttachmentImage",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x1yi43by",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "height-kZKoxP": "x14baz6b",
      "objectFit-kVIFPx": "xl1xv1r",
      "width-kzqmXN": "x1d7z9mz",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/composer.js:182"
    },
    composerAttachmentRemove: {
      "composer__composerStyles.composerAttachmentRemove": "composer__composerStyles.composerAttachmentRemove",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "x1l9ydpy",
      "borderColor-kVAM5u": "xsvwg1g",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "x8qahuj",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x78zum5",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "height-kZKoxP": "x17rw0jw",
      "justifyContent-kjj79g": "xl56j7k",
      "padding-kmVPX3": "x1717udv",
      "position-kVAEAm": "x10l6tqk",
      "right-kCIrl2": "x1pzoy33",
      "top-k87sOh": "xndqk7f",
      "width-kzqmXN": "x17z2i9w",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/composer.js:192"
    },
    composerAttachmentName: {
      "composer__composerStyles.composerAttachmentName": "composer__composerStyles.composerAttachmentName",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "overflow-kVQacm": "xb3r6kr",
      "textOverflow-kg5iWk": "xlyipyv",
      "whiteSpace-khDVqt": "xuxw1ft",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/composer.js:212"
    },
    composerError: {
      "composer__composerStyles.composerError": "composer__composerStyles.composerError",
      "backgroundColor-kWkggS": "xdknhm1",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "color-kMwMTN": "xhlxirx",
      "fontSize-kGuDYH": "x1cup61c",
      "lineHeight-kLWn49": "x1u9v6ox",
      "paddingBlock-k8WAf4": "x1i2ekh2",
      "paddingInline-kg3NbH": "xuo94py",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/composer.js:221"
    },
    composerTokenInput: {
      "composer__composerStyles.composerTokenInput": "composer__composerStyles.composerTokenInput",
      "display-k1xSpc": "x1lliihq",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/composer.js:230"
    },
    composerToken: {
      "composer__composerStyles.composerToken": "composer__composerStyles.composerToken",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "xq0kyp4",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "color-kMwMTN": "xzam3hi",
      "display-k1xSpc": "x3nfvp2",
      "fontSize-kGuDYH": "x1cup61c",
      "gap-kOIVth": "x1ed6fcf",
      "lineHeight-kLWn49": "x1dbl2gt",
      "marginInline-kUOVxO": "x1dhlr3c",
      "maxWidth-ks0D6T": "x193iq5w",
      "paddingBlock-k8WAf4": "xsplgde",
      "paddingInline-kg3NbH": "xzlrgxw",
      "verticalAlign-kXLuUW": "x11njtxf",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/composer.js:233"
    },
    composerTokenRemove: {
      "composer__composerStyles.composerTokenRemove": "composer__composerStyles.composerTokenRemove",
      "alignItems-kGNEyG": "x6s0dn4",
      "color-kMwMTN": "xo854b3",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x3nfvp2",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/composer.js:248"
    },
    composerMenu: {
      "composer__composerStyles.composerMenu": "composer__composerStyles.composerMenu",
      "zIndex-kY2c9j": "x1u8a7rm",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/composer.js:254"
    },
    composerMenuContent: {
      "composer__composerStyles.composerMenuContent": "composer__composerStyles.composerMenuContent",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderRadius-kaIpWk": "x1lpxpf2",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "boxShadow-kGVxlE": "xjdkkca",
      "fontSize-kGuDYH": "x1cup61c",
      "maxHeight-kskxy": "x1xiyphd",
      "overflow-kVQacm": "xysyzu8",
      "padding-kmVPX3": "x1qgal7",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/composer.js:257"
    },
    composerMenuItem: {
      "composer__composerStyles.composerMenuItem": "composer__composerStyles.composerMenuItem",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "cursor-kkrTdU": "x1ypdohk",
      "overflow-kVQacm": "xb3r6kr",
      "paddingBlock-k8WAf4": "x1i2ekh2",
      "paddingInline-kg3NbH": "xuo94py",
      "textOverflow-kg5iWk": "xlyipyv",
      "whiteSpace-khDVqt": "xuxw1ft",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/composer.js:269"
    },
    folioAnnotationDock: {
      "composer__composerStyles.folioAnnotationDock": "composer__composerStyles.folioAnnotationDock",
      "position-kVAEAm": "x10l6tqk",
      "bottom-krVfgx": "x10w3d4m",
      "insetInlineStart-kLqNvP": "x169f3pf",
      "maxWidth-ks0D6T": "x199l9p1",
      "zIndex-kY2c9j": "x1u8a7rm",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/composer.js:278"
    },
    folioAnnotationList: {
      "composer__composerStyles.folioAnnotationList": "composer__composerStyles.folioAnnotationList",
      "position-kVAEAm": "x10l6tqk",
      "bottom-krVfgx": "x1jvywgs",
      "insetInlineStart-kLqNvP": "x1o0tod",
      "width-kzqmXN": "x180dqbn",
      "maxHeight-kskxy": "xbe37ce",
      "overflowY-kORKVm": "x1odjw0f",
      "boxSizing-kB7OPa": "x9f619",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x1yi43by",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "boxShadow-kGVxlE": "xjdkkca",
      "padding-kmVPX3": "x9ms5i6",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/composer.js:285"
    }
  };

  // components/my-agent-minimal-ui/stylex/recipes.js
  var token11 = (name) => `var(--web-ui-${name})`;
  var ink11 = token11("color-text");
  var mutedInk11 = token11("color-text-muted");
  var paper11 = token11("color-surface-muted");
  var paperRaised11 = token11("color-surface");
  var paperMuted9 = token11("color-canvas");
  var surfaceSubtle5 = token11("color-surface-subtle");
  var rule11 = token11("color-border");
  var ruleStrong11 = token11("color-border-strong");
  var green11 = token11("color-accent");
  var greenContrast7 = token11("color-accent-contrast");
  var greenWash9 = token11("color-accent-muted");
  var amber5 = token11("color-warning");
  var amberWash5 = token11("color-warning-muted");
  var red9 = token11("color-danger");
  var redWash7 = token11("color-danger-muted");
  var overlay7 = token11("color-overlay");
  var blueInk5 = token11("color-info");
  var blueWash5 = token11("color-info-muted");
  var violetInk5 = token11("color-review");
  var violetWash5 = token11("color-review-muted");
  var sans9 = token11("font-family-sans");
  var display11 = token11("font-family-display");
  var reading = token11("font-family-reading");
  var logFamily = token11("font-family-log");
  var mono9 = token11("font-family-mono");
  var typeMicro7 = token11("type-micro-size");
  var typeCaption9 = token11("type-caption-size");
  var typeLabel11 = token11("type-label-size");
  var typeBodySmall11 = token11("type-body-small-size");
  var typeBody5 = token11("type-body-size");
  var typeBodyLarge3 = token11("type-body-large-size");
  var typeHeadingSmall5 = token11("type-heading-small-size");
  var typeHeading7 = token11("type-heading-size");
  var typeCodeSmall3 = token11("type-code-small-size");
  var typeCodeSmallLineHeight3 = token11("type-code-small-line-height");
  var typeCode3 = token11("type-code-size");
  var typeCodeLineHeight3 = token11("type-code-line-height");
  var radiusControl9 = token11("radius-control");
  var radiusDialog5 = token11("radius-dialog");
  var radiusCircle7 = token11("radius-circle");
  var elevationMenu7 = token11("elevation-menu");
  var elevationDialog5 = token11("elevation-dialog");
  var motionFast5 = token11("motion-fast");
  var folioPaperSoft3 = `color-mix(in srgb, ${paperRaised11} 36%, ${paper11} 64%)`;
  var folioPaperMuted3 = `color-mix(in srgb, ${paperMuted9} 55%, ${paper11} 45%)`;
  var folioPaperWarm3 = `color-mix(in srgb, ${paperRaised11} 72%, ${amberWash5} 28%)`;
  var folioPaperEdge3 = `color-mix(in srgb, ${paper11} 58%, ${rule11} 42%)`;
  var folioAccentRule3 = `color-mix(in srgb, ${green11} 42%, ${rule11})`;
  var workbenchSelectionEdge5 = token11("space-workbench-selection-edge");
  var styles3 = {
    threadIndexBody: {
      "recipes__styles.threadIndexBody": "recipes__styles.threadIndexBody",
      "--minimal-chat-bg": "x10wsofq",
      "--minimal-chat-fg": "x1mdxoxo",
      "display-k1xSpc": "x78zum5",
      "flex-kUk6DE": "x98rzlu",
      "flexDirection-kXwgrk": "xdt5ytf",
      "minHeight-kAzted": "x2lwn1j",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:76"
    },
    field: {
      "recipes__styles.field": "recipes__styles.field",
      "backgroundColor-kWkggS": "xq0kyp4",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "xng3xce",
      "boxSizing-kB7OPa": "x9f619",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "xjb2p0i",
      "fontSize-kGuDYH": "x1cup61c",
      "minHeight-kAzted": "xu97haq",
      "outline-kI3sdo": "xtyp3i9",
      "outlineOffset-kInvED": "x13iak60",
      "padding-kmVPX3": "x1qmqqgu",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:84"
    },
    mobileListBody: {
      "recipes__styles.mobileListBody": "recipes__styles.mobileListBody",
      "--minimal-chat-bg": "x7xfeqp",
      "--minimal-chat-fg": "x1mdxoxo",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:98"
    },
    mobileEmptyTitle: {
      "recipes__styles.mobileEmptyTitle": "recipes__styles.mobileEmptyTitle",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "x19d36u7",
      "fontWeight-k63SB2": "x1s688f",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:103"
    },
    mobileEmptyHint: {
      "recipes__styles.mobileEmptyHint": "recipes__styles.mobileEmptyHint",
      "fontSize-kGuDYH": "xyeytgb",
      "marginTop-keoZOQ": "x1ok221b",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:109"
    },
    disclosureGlyph: {
      "recipes__styles.disclosureGlyph": "recipes__styles.disclosureGlyph",
      "color-kMwMTN": "xo854b3 xgv0o94",
      "flexShrink-kmuXW": "x2lah0s",
      "height-kZKoxP": "x1kpxq89",
      "width-kzqmXN": "xsmyaan",
      "transform-k3aq6I": "x144clck",
      "transitionDuration-kIyJzY": "xgdialr",
      "transitionProperty-k1ekBW": "x11xpdln",
      "@media (prefers-reduced-motion: reduce)_transitionDuration-k6CgDc": "x12w9bfk",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:121"
    },
    empty: {
      "recipes__styles.empty": "recipes__styles.empty",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "xgpeb6w",
      "lineHeight-kLWn49": "x1evy7pa",
      "padding-kmVPX3": "x1n79iv5",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:133"
    },
    emptyTitle: {
      "recipes__styles.emptyTitle": "recipes__styles.emptyTitle",
      "color-kMwMTN": "xzam3hi",
      "fontSize-kGuDYH": "x1jvydc1",
      "fontWeight-k63SB2": "x1s688f",
      "marginBottom-k1K539": "x12nagc",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:140"
    },
    emptyHint: {
      "recipes__styles.emptyHint": "recipes__styles.emptyHint",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:146"
    },
    error: {
      "recipes__styles.error": "recipes__styles.error",
      "backgroundColor-kWkggS": "xdknhm1",
      "borderColor-kVAM5u": "x3unyxx",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xhlxirx",
      "fontSize-kGuDYH": "x1cup61c",
      "lineHeight-kLWn49": "xfrs9s4",
      "padding-kmVPX3": "x1uzaqoa",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:151"
    },
    folioTrajectoryGroup: {
      "recipes__styles.folioTrajectoryGroup": "recipes__styles.folioTrajectoryGroup",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "x1v2ro7d",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:161"
    },
    folioTrajectoryToggle: {
      "recipes__styles.folioTrajectoryToggle": "recipes__styles.folioTrajectoryToggle",
      "alignItems-kGNEyG": "x6s0dn4",
      "appearance-kysU6D": "xjyslct",
      "backgroundColor-kWkggS": "xjbqb8w x1ylul73",
      "borderStyle-ksu8eU": "xng3xce",
      "color-kMwMTN": "xo854b3",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x78zum5",
      "fontFamily-kMv6JI": "x43irar",
      "fontSize-kGuDYH": "xyeytgb",
      "fontWeight-k63SB2": "xk50ysn",
      "gap-kOIVth": "x1j9xkj6",
      "outline-kI3sdo": "xtyp3i9",
      "outlineOffset-kInvED": "x7s97pk",
      "padding-kmVPX3": "xokocfn",
      "textAlign-k9WMMc": "xdpxx8g",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:166"
    },
    folioTrajectoryChevron: {
      "recipes__styles.folioTrajectoryChevron": "recipes__styles.folioTrajectoryChevron",
      "fontSize-kGuDYH": "x1cup61c",
      "lineHeight-kLWn49": "xo5v014",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:184"
    },
    folioTrajectoryLabel: {
      "recipes__styles.folioTrajectoryLabel": "recipes__styles.folioTrajectoryLabel",
      "flex-kUk6DE": "x98rzlu",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:188"
    },
    folioTrajectoryItems: {
      "recipes__styles.folioTrajectoryItems": "recipes__styles.folioTrajectoryItems",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "x1v2ro7d",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:191"
    },
    folioTrajectoryImages: {
      "recipes__styles.folioTrajectoryImages": "recipes__styles.folioTrajectoryImages",
      "display-k1xSpc": "x78zum5",
      "flexWrap-kwnvtZ": "x1a02dak",
      "gap-kOIVth": "xmmi0ta",
      "padding-kmVPX3": "xxepmn2",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:196"
    },
    folioTrajectoryStatus: {
      "recipes__styles.folioTrajectoryStatus": "recipes__styles.folioTrajectoryStatus",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "padding-kmVPX3": "xs45064",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:202"
    },
    folioTrajectoryError: {
      "recipes__styles.folioTrajectoryError": "recipes__styles.folioTrajectoryError",
      "color-kMwMTN": "xhlxirx",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "padding-kmVPX3": "xs45064",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:208"
    },
    indexHeader: {
      "recipes__styles.indexHeader": "recipes__styles.indexHeader",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "padding-kmVPX3": "xooaqjd",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:214"
    },
    indexHeadingGroup: {
      "recipes__styles.indexHeadingGroup": "recipes__styles.indexHeadingGroup",
      "flex-kUk6DE": "x98rzlu",
      "fontSize-kGuDYH": "xz46xeh",
      "fontWeight-k63SB2": "x1s688f",
      "margin-kogj98": "x1ghz6dp",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:219"
    },
    indexCount: {
      "recipes__styles.indexCount": "recipes__styles.indexCount",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "x18xktdw",
      "margin-kogj98": "x1m7tcti",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:225"
    },
    indexAction: {
      "recipes__styles.indexAction": "recipes__styles.indexAction",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "xjbqb8w x6p8pi0 xc0eqqd",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "xng3xce",
      "color-kMwMTN": "xo854b3 x1f0c75h x1otb058",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x3nfvp2",
      "justifyContent-kjj79g": "xl56j7k",
      "height-kZKoxP": "x90ne7k",
      "width-kzqmXN": "x1691je0",
      "position-kVAEAm": "x1n2onr6",
      "padding-kmVPX3": "x1717udv",
      "@media (pointer: coarse)_height-kBFk3G": "x63sfu2",
      "@media (pointer: coarse)_width-k9LzEW": "x18s75z6",
      "outline-kI3sdo": "xtyp3i9",
      "outlineOffset-kInvED": "x2ssjo2",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:230"
    },
    filterDot: {
      "recipes__styles.filterDot": "recipes__styles.filterDot",
      "position-kVAEAm": "x10l6tqk",
      "top-k87sOh": "xndqk7f",
      "right-kCIrl2": "x1pzoy33",
      "backgroundColor-kWkggS": "xisamgg",
      "borderRadius-kaIpWk": "x16rqkct",
      "height-kZKoxP": "x1ycjhwn",
      "width-kzqmXN": "x1ftt334",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:247"
    },
    searchRow: {
      "recipes__styles.searchRow": "recipes__styles.searchRow",
      "display-k1xSpc": "xrvj5dj",
      "gridTemplateColumns-kumcoG": "x8sxmsg",
      "backgroundColor-kWkggS": "xq0kyp4",
      "borderRadius-kaIpWk": "x1xw2mtq",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:256"
    },
    searchInput: {
      "recipes__styles.searchInput": "recipes__styles.searchInput",
      "backgroundColor-kWkggS": "xjbqb8w",
      "borderStyle-ksu8eU": "xng3xce",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "xjb2p0i",
      "fontSize-kGuDYH": "x1cup61c",
      "minWidth-k7Eaqz": "xeuugli",
      "padding-kmVPX3": "x1qmqqgu",
      "outline-kI3sdo": "xtyp3i9",
      "outlineOffset-kInvED": "x2ssjo2",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:262"
    },
    filters: {
      "recipes__styles.filters": "recipes__styles.filters",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "x167g77z",
      "gridTemplateColumns-kumcoG": "x1mkdm3x",
      "padding-kmVPX3": "x1mfhw4r",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:274"
    },
    threadList: {
      "recipes__styles.threadList": "recipes__styles.threadList",
      "display-k1xSpc": "x78zum5",
      "flex-kUk6DE": "x98rzlu",
      "flexDirection-kXwgrk": "xdt5ytf",
      "minHeight-kAzted": "x2lwn1j",
      "overflowY-kORKVm": "x1odjw0f",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:280"
    },
    threadGroup: {
      "recipes__styles.threadGroup": "recipes__styles.threadGroup",
      "marginBottom-k1K539": "xngsejs",
      "flexShrink-kmuXW": "x2lah0s",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:287"
    },
    threadGroupToggle: {
      "recipes__styles.threadGroupToggle": "recipes__styles.threadGroupToggle",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "x1ttc42c x17veivm",
      "borderStyle-ksu8eU": "xng3xce",
      "color-kMwMTN": "xzam3hi",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x1j9xkj6",
      "minHeight-kAzted": "xu0aao5",
      "minWidth-k7Eaqz": "xeuugli",
      "outline-kI3sdo": "xtyp3i9",
      "outlineOffset-kInvED": "x1bqaal",
      "padding-kmVPX3": "xwln32d",
      "textAlign-k9WMMc": "xdpxx8g",
      "flex-kUk6DE": "x98rzlu",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:292"
    },
    threadGroupToggleIcon: {
      "recipes__styles.threadGroupToggleIcon": "recipes__styles.threadGroupToggleIcon",
      "color-kMwMTN": "xo854b3",
      "flexShrink-kmuXW": "x2lah0s",
      "height-kZKoxP": "x1kpxq89",
      "width-kzqmXN": "xsmyaan",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:308"
    },
    threadGroupLabel: {
      "recipes__styles.threadGroupLabel": "recipes__styles.threadGroupLabel",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "x1g2vprg",
      "fontWeight-k63SB2": "x1s688f",
      "lineHeight-kLWn49": "x132q4wb",
      "minWidth-k7Eaqz": "xeuugli",
      "overflow-kVQacm": "xb3r6kr",
      "textOverflow-kg5iWk": "xlyipyv",
      "whiteSpace-khDVqt": "xuxw1ft",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:314"
    },
    threadGroupItems: {
      "recipes__styles.threadGroupItems": "recipes__styles.threadGroupItems",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:324"
    },
    threadShell: {
      "recipes__styles.threadShell": "recipes__styles.threadShell",
      "outlineColor-kjBf7l": "x15evj1h",
      "outlineOffset-kInvED": "x6l55q4",
      "position-kVAEAm": "x1n2onr6",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:327"
    },
    threadItem: {
      "recipes__styles.threadItem": "recipes__styles.threadItem",
      "backgroundColor-kWkggS": "xjbqb8w x1tsim37 x1q6k4p7",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "xng3xce",
      "boxShadow-kGVxlE": "x1gnnqk1",
      "color-kMwMTN": "xzam3hi",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x1lliihq",
      "fontWeight-k63SB2": "xo1l8bm x4hdnl4",
      "paddingBottom-kGO01o": "xgz0lx1",
      "paddingLeft-kE3dHu": "xayvskk",
      "paddingRight-kpe85a": "x1o8a8up",
      "paddingTop-kLKAdn": "x1r0yrgj",
      "textAlign-k9WMMc": "xdpxx8g",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:332"
    },
    threadTree: {
      "recipes__styles.threadTree": "recipes__styles.threadTree",
      "display-k1xSpc": "x1lliihq",
      "marginLeft-koQZXg": "xcco8mr",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:360"
    },
    threadBranchChildren: {
      "recipes__styles.threadBranchChildren": "recipes__styles.threadBranchChildren",
      "marginLeft-koQZXg": "xcco8mr",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:365"
    },
    disclosureToggle: {
      "recipes__styles.disclosureToggle": "recipes__styles.disclosureToggle",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "xjbqb8w x13g7n6z",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "color-kMwMTN": "xo854b3",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x3nfvp2",
      "flexShrink-kmuXW": "x2lah0s",
      "height-kZKoxP": "xxk0z11",
      "justifyContent-kjj79g": "xl56j7k",
      "marginLeft-koQZXg": "x1r95c8f",
      "marginRight-km5ZXQ": "x1x862rh",
      "outline-kI3sdo": "xtyp3i9",
      "transform-k3aq6I": "xos16hz",
      "transitionDuration-kIyJzY": "xgdialr",
      "transitionProperty-k1ekBW": "x11xpdln",
      "width-kzqmXN": "xvy4d1p",
      "@media (prefers-reduced-motion: reduce)_transitionDuration-k6CgDc": "x12w9bfk",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:373"
    },
    disclosureToggleMobile: {
      "recipes__styles.disclosureToggleMobile": "recipes__styles.disclosureToggleMobile",
      "backgroundColor-kWkggS": "xjbqb8w",
      "height-kZKoxP": "xxk0z11",
      "marginLeft-koQZXg": "x8xffq6",
      "marginRight-km5ZXQ": "x1yf7rl7",
      "width-kzqmXN": "xvy4d1p",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:401"
    },
    threadBranchAttention: {
      "recipes__styles.threadBranchAttention": "recipes__styles.threadBranchAttention",
      "opacity-kSiTet": "xf9vgkq",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:410"
    },
    threadTitle: {
      "recipes__styles.threadTitle": "recipes__styles.threadTitle",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "xif65rj",
      "gap-kOIVth": "x17d4w8g",
      "lineHeight-kLWn49": "x132q4wb",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:413"
    },
    threadMeta: {
      "recipes__styles.threadMeta": "recipes__styles.threadMeta",
      "color-kMwMTN": "xo854b3",
      "display-k1xSpc": "x78zum5",
      "flexWrap-kwnvtZ": "x1a02dak",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "gap-kOIVth": "x167g77z",
      "marginTop-keoZOQ": "x1k70j0n",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:422"
    },
    threadPreview: {
      "recipes__styles.threadPreview": "recipes__styles.threadPreview",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x1yi43by",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "boxShadow-kGVxlE": "xjdkkca",
      "boxSizing-kB7OPa": "x9f619",
      "color-kMwMTN": "xzam3hi",
      "maxHeight-kskxy": "x1dmywv1",
      "maxWidth-ks0D6T": "x1ryd2o9",
      "overflowY-kORKVm": "x1odjw0f",
      "padding-kmVPX3": "xw35obg",
      "pointerEvents-kfzvcC": "x67bb7w",
      "position-kVAEAm": "xixxii4",
      "width-kzqmXN": "x1fwfoet",
      "zIndex-kY2c9j": "xf5e64p",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:431"
    },
    threadPreviewHeader: {
      "recipes__styles.threadPreviewHeader": "recipes__styles.threadPreviewHeader",
      "alignItems-kGNEyG": "x1cy8zhl",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x1af02g3",
      "justifyContent-kjj79g": "x1qughib",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:451"
    },
    threadPreviewTitle: {
      "recipes__styles.threadPreviewTitle": "recipes__styles.threadPreviewTitle",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "x1g2vprg",
      "fontWeight-k63SB2": "x1xlr1w8",
      "lineHeight-kLWn49": "xwn7fz2",
      "minWidth-k7Eaqz": "xeuugli",
      "overflowWrap-kHjlTd": "xj0a0fe",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:457"
    },
    threadPreviewState: {
      "recipes__styles.threadPreviewState": "recipes__styles.threadPreviewState",
      "backgroundColor-kWkggS": "x1ahhr0g",
      "borderColor-kVAM5u": "xvn16rh",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "x4j61rs",
      "flexShrink-kmuXW": "x2lah0s",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "padding-kmVPX3": "x18juh3m",
      "textTransform-kP9fke": "xtvhhri",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:465"
    },
    threadPreviewTiming: {
      "recipes__styles.threadPreviewTiming": "recipes__styles.threadPreviewTiming",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "lineHeight-kLWn49": "xfrs9s4",
      "margin-kogj98": "xe6w4ck",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:478"
    },
    threadPreviewDivider: {
      "recipes__styles.threadPreviewDivider": "recipes__styles.threadPreviewDivider",
      "borderTopColor-kLZC3w": "xxxrwdy",
      "borderTopStyle-kPef9Z": "x13fuv20",
      "borderTopWidth-kEafiO": "x178xt8z",
      "margin-kogj98": "x14mnh3j",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:485"
    },
    threadPreviewGrid: {
      "recipes__styles.threadPreviewGrid": "recipes__styles.threadPreviewGrid",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "x18clois",
      "gridTemplateColumns-kumcoG": "x1hxcnyl",
      "margin-kogj98": "x1ghz6dp",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:491"
    },
    threadPreviewLabel: {
      "recipes__styles.threadPreviewLabel": "recipes__styles.threadPreviewLabel",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "margin-kogj98": "x1ghz6dp",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:497"
    },
    threadPreviewValue: {
      "recipes__styles.threadPreviewValue": "recipes__styles.threadPreviewValue",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "x1cup61c",
      "margin-kogj98": "x1ghz6dp",
      "minWidth-k7Eaqz": "xeuugli",
      "overflow-kVQacm": "xb3r6kr",
      "textOverflow-kg5iWk": "xlyipyv",
      "whiteSpace-khDVqt": "xuxw1ft",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:503"
    },
    threadAttention: {
      "recipes__styles.threadAttention": "recipes__styles.threadAttention",
      "borderRadius-kaIpWk": "x1rlkpou",
      "boxSizing-kB7OPa": "x9f619",
      "flex-kUk6DE": "x3psx0u",
      "height-kZKoxP": "xdk7pt",
      "width-kzqmXN": "x1xc55vz",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:513"
    },
    threadAttentionRunning: {
      "recipes__styles.threadAttentionRunning": "recipes__styles.threadAttentionRunning",
      "animationDuration-k44tkh": "xegkacw",
      "animationIterationCount-ko0y90": "xa4qsjk",
      "animationName-kKVMdj": "x1ka1v4i",
      "animationTimingFunction-kyAemX": "x1esw782",
      "borderBottomColor-kL6WhQ": "x1ws6nkb",
      "borderLeftColor-kaZRDh": "x656nhc",
      "borderRightColor-k26BEO": "x1sft1f",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderTopColor-kLZC3w": "x1mkelun",
      "borderWidth-kMzoRj": "xvndefy",
      "@media (prefers-reduced-motion: reduce)_animationName-kjO2d4": "x1aquc0h",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:522"
    },
    threadAttentionUnread: {
      "recipes__styles.threadAttentionUnread": "recipes__styles.threadAttentionUnread",
      "backgroundColor-kWkggS": "xisamgg",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:540"
    },
    threadAttentionUnreadFailed: {
      "recipes__styles.threadAttentionUnreadFailed": "recipes__styles.threadAttentionUnreadFailed",
      "backgroundColor-kWkggS": "xfiqc0o",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:545"
    },
    threadActionButton: {
      "recipes__styles.threadActionButton": "recipes__styles.threadActionButton",
      "backgroundColor-kWkggS": "xjbqb8w x1xbp5r9",
      "borderColor-kVAM5u": "x9r1u3d x16znfdb",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xo854b3 x1f0c75h",
      "cursor-kkrTdU": "x1ypdohk",
      "fontFamily-kMv6JI": "xjb2p0i",
      "fontSize-kGuDYH": "x9b3uko",
      "minHeight-kAzted": "x7hwdi7",
      "outline-kI3sdo": "xtyp3i9",
      "padding-kmVPX3": "x1m3ybwc",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:548"
    },
    threadMenuPanel: {
      "recipes__styles.threadMenuPanel": "recipes__styles.threadMenuPanel",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x1yi43by",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "boxShadow-kGVxlE": "xjdkkca",
      "minWidth-k7Eaqz": "x1fvg1xb",
      "padding-kmVPX3": "xfawy5m",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:564"
    },
    threadTagRegionHeader: {
      "recipes__styles.threadTagRegionHeader": "recipes__styles.threadTagRegionHeader",
      "alignItems-kGNEyG": "x1pha0wt",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x167g77z",
      "justifyContent-kjj79g": "x1qughib",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:574"
    },
    threadTagRegionTitle: {
      "recipes__styles.threadTagRegionTitle": "recipes__styles.threadTagRegionTitle",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "x9b3uko",
      "fontWeight-k63SB2": "x1xlr1w8",
      "letterSpacing-kb6lSQ": "x1dgsrnt",
      "textTransform-kP9fke": "xtvhhri",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:580"
    },
    threadTagList: {
      "recipes__styles.threadTagList": "recipes__styles.threadTagList",
      "display-k1xSpc": "x78zum5",
      "flexWrap-kwnvtZ": "x1a02dak",
      "gap-kOIVth": "x1jnr06f",
      "marginTop-keoZOQ": "x7r5mf7",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:587"
    },
    threadTag: {
      "recipes__styles.threadTag": "recipes__styles.threadTag",
      "alignItems-kGNEyG": "x6s0dn4",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "xng3xce",
      "display-k1xSpc": "x3nfvp2",
      "fontFamily-kMv6JI": "xjb2p0i",
      "fontSize-kGuDYH": "x9b3uko",
      "gap-kOIVth": "x1ed6fcf",
      "lineHeight-kLWn49": "x1u7k74",
      "maxWidth-ks0D6T": "x193iq5w",
      "padding-kmVPX3": "x1dumkz1",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:593"
    },
    threadTagLabel: {
      "recipes__styles.threadTagLabel": "recipes__styles.threadTagLabel",
      "overflow-kVQacm": "xb3r6kr",
      "textOverflow-kg5iWk": "xlyipyv",
      "whiteSpace-khDVqt": "xuxw1ft",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:605"
    },
    threadTagRemove: {
      "recipes__styles.threadTagRemove": "recipes__styles.threadTagRemove",
      "backgroundColor-kWkggS": "xjbqb8w",
      "borderStyle-ksu8eU": "xng3xce",
      "color-kMwMTN": "x1heor9g",
      "cursor-kkrTdU": "x1ypdohk",
      "fontSize-kGuDYH": "x9b3uko",
      "lineHeight-kLWn49": "xo5v014",
      "padding-kmVPX3": "x1rdwyez",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:610"
    },
    threadTagOverflow: {
      "recipes__styles.threadTagOverflow": "recipes__styles.threadTagOverflow",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "x9b3uko",
      "padding-kmVPX3": "xbsehbd",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:619"
    },
    threadTagGray: {
      "recipes__styles.threadTagGray": "recipes__styles.threadTagGray",
      "backgroundColor-kWkggS": "x1ttc42c",
      "borderColor-kVAM5u": "x3m1fhv",
      "color-kMwMTN": "xo854b3",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:624"
    },
    threadTagRed: {
      "recipes__styles.threadTagRed": "recipes__styles.threadTagRed",
      "backgroundColor-kWkggS": "xdknhm1",
      "borderColor-kVAM5u": "x3unyxx",
      "color-kMwMTN": "xhlxirx",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:625"
    },
    threadTagOrange: {
      "recipes__styles.threadTagOrange": "recipes__styles.threadTagOrange",
      "backgroundColor-kWkggS": "xzur3x9",
      "borderColor-kVAM5u": "x1rnp7q2",
      "color-kMwMTN": "x15u823f",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:626"
    },
    threadTagGreen: {
      "recipes__styles.threadTagGreen": "recipes__styles.threadTagGreen",
      "backgroundColor-kWkggS": "x1ahhr0g",
      "borderColor-kVAM5u": "x1kqwip6",
      "color-kMwMTN": "x4j61rs",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:627"
    },
    threadTagBlue: {
      "recipes__styles.threadTagBlue": "recipes__styles.threadTagBlue",
      "backgroundColor-kWkggS": "xdhltx3",
      "borderColor-kVAM5u": "xkeelil",
      "color-kMwMTN": "x7xlkyz",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:628"
    },
    threadTagPurple: {
      "recipes__styles.threadTagPurple": "recipes__styles.threadTagPurple",
      "backgroundColor-kWkggS": "x1qru5d7",
      "borderColor-kVAM5u": "x15e1s9o",
      "color-kMwMTN": "x11pqodi",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:629"
    },
    threadTagEmpty: {
      "recipes__styles.threadTagEmpty": "recipes__styles.threadTagEmpty",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "x9b3uko",
      "fontStyle-kKX8nH": "x1k4tb9n",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:630"
    },
    threadTagEdit: {
      "recipes__styles.threadTagEdit": "recipes__styles.threadTagEdit",
      "backgroundColor-kWkggS": "xjbqb8w",
      "borderStyle-ksu8eU": "xng3xce",
      "color-kMwMTN": "x4j61rs",
      "cursor-kkrTdU": "x1ypdohk",
      "flexShrink-kmuXW": "x2lah0s",
      "fontFamily-kMv6JI": "xjb2p0i",
      "fontSize-kGuDYH": "x9b3uko",
      "padding-kmVPX3": "x1717udv",
      "textDecorationLine-kMnn75": "xujl8zx",
      "textUnderlineOffset-kcSHmL": "xrys4gj",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:635"
    },
    threadTagEditor: {
      "recipes__styles.threadTagEditor": "recipes__styles.threadTagEditor",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "x1j9xkj6",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:647"
    },
    threadTagEditorList: {
      "recipes__styles.threadTagEditorList": "recipes__styles.threadTagEditorList",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "x195vfkc",
      "listStyle-kB88ic": "xe8uvvx",
      "margin-kogj98": "x1ghz6dp",
      "maxHeight-kskxy": "xl5ka8d",
      "overflowY-kORKVm": "x1odjw0f",
      "padding-kmVPX3": "x1717udv",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:652"
    },
    threadTagEditorRow: {
      "recipes__styles.threadTagEditorRow": "recipes__styles.threadTagEditorRow",
      "alignItems-kGNEyG": "x6s0dn4",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "color-kMwMTN": "xzam3hi",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x17d4w8g",
      "fontSize-kGuDYH": "x9b3uko",
      "minWidth-k7Eaqz": "xeuugli",
      "padding-kmVPX3": "xbsehbd",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:662"
    },
    threadTagEditorRowSelected: {
      "recipes__styles.threadTagEditorRowSelected": "recipes__styles.threadTagEditorRowSelected",
      "backgroundColor-kWkggS": "x1ttc42c",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:672"
    },
    threadTagEditorToggle: {
      "recipes__styles.threadTagEditorToggle": "recipes__styles.threadTagEditorToggle",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "xjbqb8w",
      "borderStyle-ksu8eU": "xng3xce",
      "color-kMwMTN": "x1heor9g",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x3nfvp2",
      "flexShrink-kmuXW": "xs83m0k",
      "fontFamily-kMv6JI": "xjb2p0i",
      "gap-kOIVth": "x1nejdyq",
      "maxWidth-ks0D6T": "x193iq5w",
      "minWidth-k7Eaqz": "xeuugli",
      "padding-kmVPX3": "x1717udv",
      "textAlign-k9WMMc": "xdpxx8g",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:675"
    },
    threadTagEditorToggleBox: {
      "recipes__styles.threadTagEditorToggleBox": "recipes__styles.threadTagEditorToggleBox",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "flexShrink-kmuXW": "x2lah0s",
      "height-kZKoxP": "x18gnavp",
      "width-kzqmXN": "x1fxhmyf",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:692"
    },
    threadTagEditorToggleOff: {
      "recipes__styles.threadTagEditorToggleOff": "recipes__styles.threadTagEditorToggleOff",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x1yi43by",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:700"
    },
    threadTagEditorToggleOn: {
      "recipes__styles.threadTagEditorToggleOn": "recipes__styles.threadTagEditorToggleOn",
      "backgroundColor-kWkggS": "xisamgg",
      "borderColor-kVAM5u": "x1kqwip6",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:701"
    },
    threadTagEditorActions: {
      "recipes__styles.threadTagEditorActions": "recipes__styles.threadTagEditorActions",
      "display-k1xSpc": "x78zum5",
      "flexShrink-kmuXW": "x2lah0s",
      "gap-kOIVth": "x1nejdyq",
      "marginLeft-koQZXg": "x8x9d4c",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:702"
    },
    threadTagEditorAction: {
      "recipes__styles.threadTagEditorAction": "recipes__styles.threadTagEditorAction",
      "backgroundColor-kWkggS": "xjbqb8w",
      "borderStyle-ksu8eU": "xng3xce",
      "color-kMwMTN": "xo854b3",
      "cursor-kkrTdU": "x1ypdohk",
      "fontFamily-kMv6JI": "xjb2p0i",
      "fontSize-kGuDYH": "x9b3uko",
      "padding-kmVPX3": "x1717udv",
      "textDecorationLine-kMnn75": "xujl8zx",
      "textUnderlineOffset-kcSHmL": "xrys4gj",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:708"
    },
    threadTagEditorRename: {
      "recipes__styles.threadTagEditorRename": "recipes__styles.threadTagEditorRename",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x1nejdyq",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:719"
    },
    threadTagEditorInput: {
      "recipes__styles.threadTagEditorInput": "recipes__styles.threadTagEditorInput",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "xjb2p0i",
      "fontSize-kGuDYH": "x9b3uko",
      "minHeight-kAzted": "x50cjq",
      "minWidth-k7Eaqz": "xeuugli",
      "padding-kmVPX3": "x18juh3m",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:725"
    },
    threadTagEditorSave: {
      "recipes__styles.threadTagEditorSave": "recipes__styles.threadTagEditorSave",
      "backgroundColor-kWkggS": "xisamgg",
      "borderColor-kVAM5u": "x1kqwip6",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "x8qahuj",
      "cursor-kkrTdU": "x1ypdohk",
      "flexShrink-kmuXW": "x2lah0s",
      "fontFamily-kMv6JI": "xjb2p0i",
      "fontSize-kGuDYH": "x9b3uko",
      "padding-kmVPX3": "x10ed91l",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:739"
    },
    threadTagEditorCancel: {
      "recipes__styles.threadTagEditorCancel": "recipes__styles.threadTagEditorCancel",
      "backgroundColor-kWkggS": "xjbqb8w",
      "borderStyle-ksu8eU": "xng3xce",
      "color-kMwMTN": "xo854b3",
      "cursor-kkrTdU": "x1ypdohk",
      "flexShrink-kmuXW": "x2lah0s",
      "fontFamily-kMv6JI": "xjb2p0i",
      "fontSize-kGuDYH": "x9b3uko",
      "padding-kmVPX3": "x1717udv",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:752"
    },
    threadTagEditorConfirm: {
      "recipes__styles.threadTagEditorConfirm": "recipes__styles.threadTagEditorConfirm",
      "alignItems-kGNEyG": "x6s0dn4",
      "color-kMwMTN": "xhlxirx",
      "display-k1xSpc": "x78zum5",
      "flexWrap-kwnvtZ": "x1a02dak",
      "fontSize-kGuDYH": "x9b3uko",
      "gap-kOIVth": "x17d4w8g",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:762"
    },
    threadTagEditorConfirmDelete: {
      "recipes__styles.threadTagEditorConfirmDelete": "recipes__styles.threadTagEditorConfirmDelete",
      "backgroundColor-kWkggS": "xp2euoe",
      "borderColor-kVAM5u": "x3unyxx",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "x8qahuj",
      "cursor-kkrTdU": "x1ypdohk",
      "fontFamily-kMv6JI": "xjb2p0i",
      "fontSize-kGuDYH": "x9b3uko",
      "padding-kmVPX3": "x10ed91l",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:771"
    },
    threadTagEditorConfirmCancel: {
      "recipes__styles.threadTagEditorConfirmCancel": "recipes__styles.threadTagEditorConfirmCancel",
      "backgroundColor-kWkggS": "xjbqb8w",
      "borderStyle-ksu8eU": "xng3xce",
      "color-kMwMTN": "xo854b3",
      "cursor-kkrTdU": "x1ypdohk",
      "fontFamily-kMv6JI": "xjb2p0i",
      "fontSize-kGuDYH": "x9b3uko",
      "padding-kmVPX3": "x1717udv",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:783"
    },
    threadTagEditorEmpty: {
      "recipes__styles.threadTagEditorEmpty": "recipes__styles.threadTagEditorEmpty",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "x9b3uko",
      "margin-kogj98": "x1ghz6dp",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:792"
    },
    threadTagCreate: {
      "recipes__styles.threadTagCreate": "recipes__styles.threadTagCreate",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "x1nejdyq",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:797"
    },
    threadTagCreateRow: {
      "recipes__styles.threadTagCreateRow": "recipes__styles.threadTagCreateRow",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x1nejdyq",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:802"
    },
    threadTagCreateInput: {
      "recipes__styles.threadTagCreateInput": "recipes__styles.threadTagCreateInput",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xzam3hi",
      "flex-kUk6DE": "x1iojvbi",
      "fontFamily-kMv6JI": "xjb2p0i",
      "fontSize-kGuDYH": "x9b3uko",
      "minHeight-kAzted": "x7hwdi7",
      "minWidth-k7Eaqz": "xeuugli",
      "padding-kmVPX3": "x1whlmpv",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:807"
    },
    threadTagCreateSubmit: {
      "recipes__styles.threadTagCreateSubmit": "recipes__styles.threadTagCreateSubmit",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x1yi43by",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xzam3hi",
      "cursor-kkrTdU": "x1ypdohk",
      "fontFamily-kMv6JI": "xjb2p0i",
      "fontSize-kGuDYH": "x9b3uko",
      "padding-kmVPX3": "xdqdrvq",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:821"
    },
    threadTagColorRow: {
      "recipes__styles.threadTagColorRow": "recipes__styles.threadTagColorRow",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x17d4w8g",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:834"
    },
    threadTagColorLabel: {
      "recipes__styles.threadTagColorLabel": "recipes__styles.threadTagColorLabel",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "x9b3uko",
      "letterSpacing-kb6lSQ": "x1vyo3qp",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:839"
    },
    threadTagColors: {
      "recipes__styles.threadTagColors": "recipes__styles.threadTagColors",
      "display-k1xSpc": "x3nfvp2",
      "gap-kOIVth": "x1jnr06f",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:844"
    },
    threadTagColorSwatch: {
      "recipes__styles.threadTagColorSwatch": "recipes__styles.threadTagColorSwatch",
      "borderRadius-kaIpWk": "x16rqkct",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "cursor-kkrTdU": "x1ypdohk",
      "flexShrink-kmuXW": "x2lah0s",
      "height-kZKoxP": "x1kpxq89",
      "padding-kmVPX3": "x1717udv",
      "width-kzqmXN": "xsmyaan",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:849"
    },
    threadTagColorSwatchGray: {
      "recipes__styles.threadTagColorSwatchGray": "recipes__styles.threadTagColorSwatchGray",
      "backgroundColor-kWkggS": "x1ttc42c",
      "borderColor-kVAM5u": "x3m1fhv",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:859"
    },
    threadTagColorSwatchRed: {
      "recipes__styles.threadTagColorSwatchRed": "recipes__styles.threadTagColorSwatchRed",
      "backgroundColor-kWkggS": "xdknhm1",
      "borderColor-kVAM5u": "x3unyxx",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:860"
    },
    threadTagColorSwatchOrange: {
      "recipes__styles.threadTagColorSwatchOrange": "recipes__styles.threadTagColorSwatchOrange",
      "backgroundColor-kWkggS": "xzur3x9",
      "borderColor-kVAM5u": "x1rnp7q2",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:861"
    },
    threadTagColorSwatchGreen: {
      "recipes__styles.threadTagColorSwatchGreen": "recipes__styles.threadTagColorSwatchGreen",
      "backgroundColor-kWkggS": "x1ahhr0g",
      "borderColor-kVAM5u": "x1kqwip6",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:862"
    },
    threadTagColorSwatchBlue: {
      "recipes__styles.threadTagColorSwatchBlue": "recipes__styles.threadTagColorSwatchBlue",
      "backgroundColor-kWkggS": "xdhltx3",
      "borderColor-kVAM5u": "xkeelil",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:863"
    },
    threadTagColorSwatchPurple: {
      "recipes__styles.threadTagColorSwatchPurple": "recipes__styles.threadTagColorSwatchPurple",
      "backgroundColor-kWkggS": "x1qru5d7",
      "borderColor-kVAM5u": "x15e1s9o",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:864"
    },
    threadTagColorSwatchSelected: {
      "recipes__styles.threadTagColorSwatchSelected": "recipes__styles.threadTagColorSwatchSelected",
      "outlineColor-kjBf7l": "xitaufd",
      "outlineOffset-kInvED": "x1y3gkto",
      "outlineStyle-k3XXqK": "xaatb59",
      "outlineWidth-kMeerF": "x1qgsegg",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:866"
    },
    threadTagLimitNote: {
      "recipes__styles.threadTagLimitNote": "recipes__styles.threadTagLimitNote",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "x9b3uko",
      "margin-kogj98": "x1ghz6dp",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:872"
    },
    threadTagError: {
      "recipes__styles.threadTagError": "recipes__styles.threadTagError",
      "color-kMwMTN": "xhlxirx",
      "fontSize-kGuDYH": "x9b3uko",
      "margin-kogj98": "x1ghz6dp",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:877"
    },
    threadTagFilterSurface: {
      "recipes__styles.threadTagFilterSurface": "recipes__styles.threadTagFilterSurface",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "x17d4w8g",
      "gridColumn-kBCFzs": "x1osaytk",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:882"
    },
    threadTagFilterTrigger: {
      "recipes__styles.threadTagFilterTrigger": "recipes__styles.threadTagFilterTrigger",
      "alignItems-kGNEyG": "x6s0dn4",
      "alignSelf-kSGwAc": "xqcrz7y",
      "backgroundColor-kWkggS": "xjbqb8w x1xbp5r9",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "xng3xce",
      "color-kMwMTN": "xo854b3",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x3nfvp2",
      "fontFamily-kMv6JI": "xjb2p0i",
      "fontSize-kGuDYH": "x9b3uko",
      "gap-kOIVth": "x1nejdyq",
      "padding-kmVPX3": "x8lhhth",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:889"
    },
    threadTagFilterCount: {
      "recipes__styles.threadTagFilterCount": "recipes__styles.threadTagFilterCount",
      "backgroundColor-kWkggS": "xisamgg",
      "borderRadius-kaIpWk": "x1e6avla",
      "color-kMwMTN": "x8qahuj",
      "fontSize-kGuDYH": "x9b3uko",
      "minWidth-k7Eaqz": "x6taa2c",
      "padding-kmVPX3": "xehqz9p",
      "textAlign-k9WMMc": "x2b8uid",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:903"
    },
    threadTagFilter: {
      "recipes__styles.threadTagFilter": "recipes__styles.threadTagFilter",
      "display-k1xSpc": "x78zum5",
      "flexWrap-kwnvtZ": "x1a02dak",
      "gap-kOIVth": "x1jnr06f",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:912"
    },
    threadTagFilterChip: {
      "recipes__styles.threadTagFilterChip": "recipes__styles.threadTagFilterChip",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "cursor-kkrTdU": "x1ypdohk",
      "fontFamily-kMv6JI": "xjb2p0i",
      "fontSize-kGuDYH": "x9b3uko",
      "padding-kmVPX3": "x10ed91l",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:917"
    },
    threadTagFilterChipIdle: {
      "recipes__styles.threadTagFilterChipIdle": "recipes__styles.threadTagFilterChipIdle",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x3m1fhv",
      "color-kMwMTN": "xo854b3",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:926"
    },
    threadTagFilterChipSelected: {
      "recipes__styles.threadTagFilterChipSelected": "recipes__styles.threadTagFilterChipSelected",
      "backgroundColor-kWkggS": "x1ahhr0g",
      "borderColor-kVAM5u": "x1kqwip6",
      "color-kMwMTN": "x4j61rs",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:927"
    },
    threadTagFilterClear: {
      "recipes__styles.threadTagFilterClear": "recipes__styles.threadTagFilterClear",
      "alignSelf-kSGwAc": "xqcrz7y",
      "backgroundColor-kWkggS": "xjbqb8w",
      "borderStyle-ksu8eU": "xng3xce",
      "color-kMwMTN": "xo854b3",
      "cursor-kkrTdU": "x1ypdohk",
      "fontFamily-kMv6JI": "xjb2p0i",
      "fontSize-kGuDYH": "x9b3uko",
      "padding-kmVPX3": "x1717udv",
      "textDecorationLine-kMnn75": "xujl8zx",
      "textUnderlineOffset-kcSHmL": "xrys4gj",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:932"
    },
    threadPreviewTags: {
      "recipes__styles.threadPreviewTags": "recipes__styles.threadPreviewTags",
      "borderTopColor-kLZC3w": "xxxrwdy",
      "borderTopStyle-kPef9Z": "x13fuv20",
      "borderTopWidth-kEafiO": "x178xt8z",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "x17d4w8g",
      "paddingTop-kLKAdn": "x889kno",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:944"
    },
    threadMenuTags: {
      "recipes__styles.threadMenuTags": "recipes__styles.threadMenuTags",
      "backgroundColor-kWkggS": "xjbqb8w x1xbp5r9",
      "borderColor-kVAM5u": "x9r1u3d x16znfdb",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xo854b3 x1f0c75h",
      "cursor-kkrTdU": "x1ypdohk",
      "fontFamily-kMv6JI": "xjb2p0i",
      "fontSize-kGuDYH": "x9b3uko",
      "minHeight-kAzted": "x7hwdi7",
      "outline-kI3sdo": "xtyp3i9",
      "padding-kmVPX3": "x1m3ybwc",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:953"
    },
    mobileListHeader: {
      "recipes__styles.mobileListHeader": "recipes__styles.mobileListHeader",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x1v2ro7d",
      "justifyContent-kjj79g": "x1qughib",
      "marginBottom-k1K539": "xod5an3",
      "padding-kmVPX3": "x1i3ajwb",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:967"
    },
    mobileFilters: {
      "recipes__styles.mobileFilters": "recipes__styles.mobileFilters",
      "padding-kmVPX3": "xri99sx",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:975"
    },
    mobileField: {
      "recipes__styles.mobileField": "recipes__styles.mobileField",
      "backgroundColor-kWkggS": "xq0kyp4",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "xng3xce",
      "boxSizing-kB7OPa": "x9f619",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "xjb2p0i",
      "fontSize-kGuDYH": "x1cup61c",
      "minHeight-kAzted": "x141feeh",
      "minWidth-k7Eaqz": "xeuugli",
      "outline-kI3sdo": "xtyp3i9",
      "outlineOffset-kInvED": "x13iak60",
      "padding-kmVPX3": "xw7j2vy",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:978"
    },
    mobileThreadList: {
      "recipes__styles.mobileThreadList": "recipes__styles.mobileThreadList",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "x883omv",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:993"
    },
    mobileThreadGroup: {
      "recipes__styles.mobileThreadGroup": "recipes__styles.mobileThreadGroup",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:998"
    },
    mobileThreadGroupToggle: {
      "recipes__styles.mobileThreadGroupToggle": "recipes__styles.mobileThreadGroupToggle",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "xjbqb8w x1ylul73",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "xng3xce",
      "color-kMwMTN": "xzam3hi",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x167g77z",
      "minHeight-kAzted": "xgujvf1",
      "minWidth-k7Eaqz": "xeuugli",
      "outline-kI3sdo": "xtyp3i9",
      "outlineOffset-kInvED": "x7s97pk",
      "padding-kmVPX3": "x12s40zk",
      "textAlign-k9WMMc": "xdpxx8g",
      "flex-kUk6DE": "x98rzlu",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1001"
    },
    mobileThreadGroupLabel: {
      "recipes__styles.mobileThreadGroupLabel": "recipes__styles.mobileThreadGroupLabel",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "x1g2vprg",
      "fontWeight-k63SB2": "x1s688f",
      "lineHeight-kLWn49": "x132q4wb",
      "minWidth-k7Eaqz": "xeuugli",
      "overflow-kVQacm": "xb3r6kr",
      "textOverflow-kg5iWk": "xlyipyv",
      "whiteSpace-khDVqt": "xuxw1ft",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1018"
    },
    mobileThreadGroupItems: {
      "recipes__styles.mobileThreadGroupItems": "recipes__styles.mobileThreadGroupItems",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "x1j9xkj6",
      "marginTop-keoZOQ": "x1rhet7l",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1028"
    },
    mobileThreadCardShell: {
      "recipes__styles.mobileThreadCardShell": "recipes__styles.mobileThreadCardShell",
      "minWidth-k7Eaqz": "xeuugli",
      "position-kVAEAm": "x1n2onr6",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1034"
    },
    mobileThreadCard: {
      "recipes__styles.mobileThreadCard": "recipes__styles.mobileThreadCard",
      "backgroundColor-kWkggS": "xjbqb8w xse5a22",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "xng3xce",
      "boxSizing-kB7OPa": "x9f619",
      "color-kMwMTN": "xzam3hi",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x1lliihq",
      "fontWeight-k63SB2": "xo1l8bm x4hdnl4",
      "minWidth-k7Eaqz": "xeuugli",
      "outlineColor-kjBf7l": "x15evj1h",
      "paddingBottom-kGO01o": "xxbrewl",
      "paddingLeft-kE3dHu": "xfw1c6k",
      "paddingRight-kpe85a": "x1o8a8up",
      "paddingTop-kLKAdn": "xzi3mdb",
      "textAlign-k9WMMc": "xdpxx8g",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1038"
    },
    mobileThreadTree: {
      "recipes__styles.mobileThreadTree": "recipes__styles.mobileThreadTree",
      "display-k1xSpc": "x1lliihq",
      "marginLeft-koQZXg": "x1tpqehw",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1056"
    },
    mobileThreadBranchChildren: {
      "recipes__styles.mobileThreadBranchChildren": "recipes__styles.mobileThreadBranchChildren",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "marginLeft-koQZXg": "xcco8mr",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1061"
    },
    mobileBranchAttention: {
      "recipes__styles.mobileBranchAttention": "recipes__styles.mobileBranchAttention",
      "opacity-kSiTet": "xf9vgkq",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1066"
    },
    mobileThreadTitleRow: {
      "recipes__styles.mobileThreadTitleRow": "recipes__styles.mobileThreadTitleRow",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x1j9xkj6",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1069"
    },
    mobileThreadTitle: {
      "recipes__styles.mobileThreadTitle": "recipes__styles.mobileThreadTitle",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "x1jvydc1",
      "lineHeight-kLWn49": "x132q4wb",
      "margin-kogj98": "x1ghz6dp",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1075"
    },
    mobileThreadMeta: {
      "recipes__styles.mobileThreadMeta": "recipes__styles.mobileThreadMeta",
      "color-kMwMTN": "xo854b3",
      "display-k1xSpc": "x78zum5",
      "flexWrap-kwnvtZ": "x1a02dak",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "gap-kOIVth": "xzgdlkz",
      "lineHeight-kLWn49": "x1xfvgam",
      "marginTop-keoZOQ": "x1k70j0n",
      "overflow-kVQacm": "xb3r6kr",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1082"
    },
    mobileThreadAction: {
      "recipes__styles.mobileThreadAction": "recipes__styles.mobileThreadAction",
      "backgroundColor-kWkggS": "xjbqb8w x1ylul73",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "xng3xce",
      "color-kMwMTN": "xo854b3",
      "cursor-kkrTdU": "x1ypdohk",
      "fontFamily-kMv6JI": "xjb2p0i",
      "fontSize-kGuDYH": "x18xktdw",
      "minHeight-kAzted": "x21xpn4",
      "outline-kI3sdo": "xtyp3i9",
      "padding-kmVPX3": "x1u11clr",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1093"
    },
    mobileEmpty: {
      "recipes__styles.mobileEmpty": "recipes__styles.mobileEmpty",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x1yi43by",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "xbsl7fq",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xo854b3",
      "padding-kmVPX3": "x15wra9c",
      "textAlign-k9WMMc": "x2b8uid",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1105"
    },
    mobileFolioConversation: {
      "recipes__styles.mobileFolioConversation": "recipes__styles.mobileFolioConversation",
      "gap-kOIVth": "x1af02g3",
      "padding-kmVPX3": "x1tdhcf5",
      "scrollbarGutter-kZ7BSC": "x24f09q",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1115"
    },
    mobileFolioUserMessage: {
      "recipes__styles.mobileFolioUserMessage": "recipes__styles.mobileFolioUserMessage",
      "maxWidth-ks0D6T": "x1k5yvld",
      "padding-kmVPX3": "xg95sts",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1120"
    },
    mobileFolioText: {
      "recipes__styles.mobileFolioText": "recipes__styles.mobileFolioText",
      "fontSize-kGuDYH": "xgpeb6w",
      "lineHeight-kLWn49": "x1dbl2gt",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1124"
    },
    mobileFolioComposer: {
      "recipes__styles.mobileFolioComposer": "recipes__styles.mobileFolioComposer",
      "padding-kmVPX3": "xd35vpe",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1128"
    },
    mobileFolioComposerInput: {
      "recipes__styles.mobileFolioComposerInput": "recipes__styles.mobileFolioComposerInput",
      "fontSize-kGuDYH": "x1g2vprg",
      "minHeight-kAzted": "xvkrg5o",
      "padding-kmVPX3": "x1uzaqoa",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1131"
    },
    folioTitleRoot: {
      "recipes__styles.folioTitleRoot": "recipes__styles.folioTitleRoot",
      "backgroundColor-kWkggS": "xjbqb8w",
      "borderStyle-ksu8eU": "xng3xce",
      "flex-kUk6DE": "x98rzlu",
      "minWidth-k7Eaqz": "xeuugli",
      "padding-kmVPX3": "x1717udv",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1136"
    },
    folioTitleRow: {
      "recipes__styles.folioTitleRow": "recipes__styles.folioTitleRow",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1143"
    },
    folioTitleView: {
      "recipes__styles.folioTitleView": "recipes__styles.folioTitleView",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x167g77z",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1148"
    },
    folioTitle: {
      "recipes__styles.folioTitle": "recipes__styles.folioTitle",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "xosj86m",
      "fontWeight-k63SB2": "x1s688f",
      "lineHeight-kLWn49": "x1uo3zyz",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1154"
    },
    folioMeta: {
      "recipes__styles.folioMeta": "recipes__styles.folioMeta",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "x43irar",
      "fontSize-kGuDYH": "xyeytgb",
      "marginTop-keoZOQ": "xr9ek0c",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1161"
    },
    folioIconButton: {
      "recipes__styles.folioIconButton": "recipes__styles.folioIconButton",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "xfyv0b1",
      "borderColor-kVAM5u": "x16znfdb",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xo854b3",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x3nfvp2",
      "justifyContent-kjj79g": "xl56j7k",
      "minHeight-kAzted": "x1rz828m",
      "minWidth-k7Eaqz": "x17s4nb9",
      "padding-kmVPX3": "x14odnwx",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1167"
    },
    folioEditForm: {
      "recipes__styles.folioEditForm": "recipes__styles.folioEditForm",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x17d4w8g",
      "maxWidth-ks0D6T": "xapjn7j",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1182"
    },
    folioTitleInput: {
      "recipes__styles.folioTitleInput": "recipes__styles.folioTitleInput",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x1yi43by",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xzam3hi",
      "flex-kUk6DE": "x98rzlu",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "x1g2vprg",
      "minWidth-k7Eaqz": "xeuugli",
      "outline-kI3sdo": "xtyp3i9",
      "padding-kmVPX3": "x8lhhth",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1189"
    },
    folioBehaviorList: {
      "recipes__styles.folioBehaviorList": "recipes__styles.folioBehaviorList",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "flexWrap-kwnvtZ": "x1a02dak",
      "gap-kOIVth": "x1nejdyq",
      "marginTop-keoZOQ": "x1rhet7l",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1203"
    },
    folioBehaviorLabel: {
      "recipes__styles.folioBehaviorLabel": "recipes__styles.folioBehaviorLabel",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "letterSpacing-kb6lSQ": "x9pfba7",
      "textTransform-kP9fke": "xtvhhri",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1210"
    },
    folioBehaviorChip: {
      "recipes__styles.folioBehaviorChip": "recipes__styles.folioBehaviorChip",
      "backgroundColor-kWkggS": "x1ahhr0g",
      "borderColor-kVAM5u": "x1kqwip6",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "x4j61rs",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "padding-kmVPX3": "x1987f1p",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1217"
    },
    folioConversation: {
      "recipes__styles.folioConversation": "recipes__styles.folioConversation",
      "backgroundColor-kWkggS": "xbfg7vj",
      "display-k1xSpc": "x78zum5",
      "flex-kUk6DE": "x98rzlu",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "xou54vl",
      "height-kZKoxP": "x5yr21d",
      "minHeight-kAzted": "x2lwn1j",
      "overflowY-kORKVm": "x1odjw0f",
      "overscrollBehavior-kZeWKH": "xish69e",
      "padding-kmVPX3": "x1561fp3",
      "scrollbarGutter-kZ7BSC": "x185mbhu",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1228"
    },
    folioEmpty: {
      "recipes__styles.folioEmpty": "recipes__styles.folioEmpty",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "xosj86m",
      "margin-kogj98": "x1bpp3o7",
      "padding-kmVPX3": "x1ukjkzj",
      "textAlign-k9WMMc": "x2b8uid",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1241"
    },
    folioConversationLoading: {
      "recipes__styles.folioConversationLoading": "recipes__styles.folioConversationLoading",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "x1v2ro7d",
      "margin-kogj98": "x1bpp3o7",
      "maxWidth-ks0D6T": "x1lwm3bp",
      "padding-kmVPX3": "x1m8ls7q",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1249"
    },
    folioConversationLoadingMark: {
      "recipes__styles.folioConversationLoadingMark": "recipes__styles.folioConversationLoadingMark",
      "animationName-kKVMdj": "x1ka1v4i",
      "animationDuration-k44tkh": "xemfg65",
      "animationIterationCount-ko0y90": "xa4qsjk",
      "animationTimingFunction-kyAemX": "x1esw782",
      "borderBottomColor-kL6WhQ": "x117hk62",
      "borderLeftColor-kaZRDh": "x10yqhqv",
      "borderRadius-kaIpWk": "x16rqkct",
      "borderRightColor-k26BEO": "x1sft1f",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderTopColor-kLZC3w": "xxxrwdy",
      "borderWidth-kMzoRj": "xdh2fpr",
      "height-kZKoxP": "x17rw0jw",
      "width-kzqmXN": "x17z2i9w",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1259"
    },
    folioConversationLoadingCopy: {
      "recipes__styles.folioConversationLoadingCopy": "recipes__styles.folioConversationLoadingCopy",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "xz46xeh",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1277"
    },
    folioConversationLoadingSkeleton: {
      "recipes__styles.folioConversationLoadingSkeleton": "recipes__styles.folioConversationLoadingSkeleton",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "xmmi0ta",
      "marginTop-keoZOQ": "x1ok221b",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1282"
    },
    folioConversationLoadingLine: {
      "recipes__styles.folioConversationLoadingLine": "recipes__styles.folioConversationLoadingLine",
      "backgroundColor-kWkggS": "x2g18bg",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "height-kZKoxP": "xegnrdp",
      "opacity-kSiTet": "x1ks1olk",
      "width-kzqmXN": "xh8yej3 x1dy25vx x1e1mmkr xl9wob8",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1289"
    },
    folioConversationError: {
      "recipes__styles.folioConversationError": "recipes__styles.folioConversationError",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "xdknhm1",
      "borderColor-kVAM5u": "x3unyxx",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xhlxirx",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "x167g77z",
      "margin-kogj98": "x1bpp3o7",
      "maxWidth-ks0D6T": "xq2pcee",
      "padding-kmVPX3": "xmbxx08",
      "textAlign-k9WMMc": "x2b8uid",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1301"
    },
    folioConversationErrorRetry: {
      "recipes__styles.folioConversationErrorRetry": "recipes__styles.folioConversationErrorRetry",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x3unyxx",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xhlxirx",
      "cursor-kkrTdU": "x1ypdohk",
      "fontFamily-kMv6JI": "xmsun05",
      "marginTop-keoZOQ": "x1gslohp",
      "padding-kmVPX3": "xhrpmxf",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1317"
    },
    folioUserMessage: {
      "recipes__styles.folioUserMessage": "recipes__styles.folioUserMessage",
      "--user-actions-opacity": "xf2rqc0 x1kuaay6 x1judctb",
      "--user-actions-pointer-events": "x6p5803 x16vuwb5 x12yxbid",
      "backgroundColor-kWkggS": "xjbqb8w",
      "borderStyle-ksu8eU": "xng3xce",
      "borderRadius-kaIpWk": "x2u8bby",
      "marginLeft-koQZXg": "x8x9d4c",
      "marginTop-keoZOQ": "xjv05ge",
      "marginBottom-k1K539": "xod5an3",
      "maxWidth-ks0D6T": "xo53uia",
      "flexShrink-kmuXW": "x2lah0s",
      "overflowWrap-kHjlTd": "xj0a0fe",
      "outline-kI3sdo": "x3kuvkz",
      "outlineOffset-kInvED": "x1cm8ssg",
      "padding-kmVPX3": "xztvwtv",
      "position-kVAEAm": "x1n2onr6",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1329"
    },
    folioUserMessageActions: {
      "recipes__styles.folioUserMessageActions": "recipes__styles.folioUserMessageActions",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "marginTop-keoZOQ": "xdj266r",
      "opacity-kSiTet": "xyjje10",
      "pointerEvents-kfzvcC": "x1q1dr86",
      "position-kVAEAm": "x10l6tqk",
      "right-kCIrl2": "x1qb1y8o",
      "top-k87sOh": "x1lg0oad",
      "transitionDuration-kIyJzY": "xcfkz4t",
      "transitionProperty-k1ekBW": "x19991ni",
      "transitionTimingFunction-kAMwcw": "x9lcvmn",
      "zIndex-kY2c9j": "xzkaem6",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1354"
    },
    mobileFolioUserMessageActions: {
      "recipes__styles.mobileFolioUserMessageActions": "recipes__styles.mobileFolioUserMessageActions",
      "opacity-kSiTet": "x1hc1fzr",
      "pointerEvents-kfzvcC": "x67bb7w",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1368"
    },
    folioUserActionMenu: {
      "recipes__styles.folioUserActionMenu": "recipes__styles.folioUserActionMenu",
      "position-kVAEAm": "x1n2onr6",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1372"
    },
    folioUserActionTrigger: {
      "recipes__styles.folioUserActionTrigger": "recipes__styles.folioUserActionTrigger",
      "alignItems-kGNEyG": "x6s0dn4",
      "appearance-kysU6D": "xjyslct",
      "backgroundColor-kWkggS": "xbfg7vj xfyv0b1",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderRadius-kaIpWk": "x16rqkct",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xo854b3",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x3nfvp2",
      "height-kZKoxP": "xd7y6wv",
      "justifyContent-kjj79g": "xl56j7k",
      "listStyle-kB88ic": "xe8uvvx",
      "outline-kI3sdo": "xtyp3i9",
      "outlineOffset-kInvED": "x13iak60",
      "padding-kmVPX3": "x1717udv",
      "width-kzqmXN": "x23j0i4",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1375"
    },
    folioUserActionPanel: {
      "recipes__styles.folioUserActionPanel": "recipes__styles.folioUserActionPanel",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x1yi43by",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "boxShadow-kGVxlE": "xjdkkca",
      "minWidth-k7Eaqz": "xoifl8l",
      "padding-kmVPX3": "xfawy5m",
      "position-kVAEAm": "x10l6tqk",
      "right-kCIrl2": "x3m8u43",
      "top-k87sOh": "x6eb32v",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1394"
    },
    folioUserActionItem: {
      "recipes__styles.folioUserActionItem": "recipes__styles.folioUserActionItem",
      "backgroundColor-kWkggS": "xjbqb8w xfyv0b1",
      "borderWidth-kMzoRj": "xc342km",
      "color-kMwMTN": "xzam3hi",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x1lliihq",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "outline-kI3sdo": "xtyp3i9",
      "padding-kmVPX3": "xup17s2",
      "textAlign-k9WMMc": "xdpxx8g",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1407"
    },
    folioTruncateOverlay: {
      "recipes__styles.folioTruncateOverlay": "recipes__styles.folioTruncateOverlay",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "x1ixf6sa",
      "display-k1xSpc": "x78zum5",
      "inset-kpwlN0": "x10a8y8t",
      "justifyContent-kjj79g": "xl56j7k",
      "padding-kmVPX3": "x1qhigcl",
      "position-kVAEAm": "xixxii4",
      "zIndex-kY2c9j": "x13tdkmf",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1420"
    },
    folioTruncatePanel: {
      "recipes__styles.folioTruncatePanel": "recipes__styles.folioTruncatePanel",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x1yi43by",
      "borderRadius-kaIpWk": "x1a8t66s",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "boxShadow-kGVxlE": "x1op9wgr",
      "maxWidth-ks0D6T": "xq2pcee",
      "padding-kmVPX3": "xp9y95v",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1430"
    },
    folioTruncateTitle: {
      "recipes__styles.folioTruncateTitle": "recipes__styles.folioTruncateTitle",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "x1g2vprg",
      "margin-kogj98": "x1ghz6dp",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1441"
    },
    folioTruncateMessage: {
      "recipes__styles.folioTruncateMessage": "recipes__styles.folioTruncateMessage",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "x1cup61c",
      "lineHeight-kLWn49": "x1dbl2gt",
      "marginBottom-k1K539": "xieb3on",
      "marginTop-keoZOQ": "x1anpbxc",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1447"
    },
    folioTruncateActions: {
      "recipes__styles.folioTruncateActions": "recipes__styles.folioTruncateActions",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "xmmi0ta",
      "justifyContent-kjj79g": "x13a6bvl",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1454"
    },
    folioTruncateCancel: {
      "recipes__styles.folioTruncateCancel": "recipes__styles.folioTruncateCancel",
      "backgroundColor-kWkggS": "xbfg7vj xfyv0b1",
      "borderColor-kVAM5u": "x1yi43by",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xzam3hi",
      "cursor-kkrTdU": "x1ypdohk",
      "fontSize-kGuDYH": "x1cup61c",
      "padding-kmVPX3": "x1hq6iwc",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1459"
    },
    folioTruncateSubmit: {
      "recipes__styles.folioTruncateSubmit": "recipes__styles.folioTruncateSubmit",
      "backgroundColor-kWkggS": "xp2euoe x1bypwgs",
      "borderColor-kVAM5u": "x3unyxx",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xzn77dy",
      "cursor-kkrTdU": "x1ypdohk",
      "fontSize-kGuDYH": "x1cup61c",
      "fontWeight-k63SB2": "x1xlr1w8",
      "padding-kmVPX3": "x1hq6iwc",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1470"
    },
    folioUserImages: {
      "recipes__styles.folioUserImages": "recipes__styles.folioUserImages",
      "display-k1xSpc": "x78zum5",
      "flexWrap-kwnvtZ": "x1a02dak",
      "gap-kOIVth": "xmmi0ta",
      "marginBottom-k1K539": "xyorhqc",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1482"
    },
    folioUserImageThumb: {
      "recipes__styles.folioUserImageThumb": "recipes__styles.folioUserImageThumb",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "x1jnr06f",
      "maxWidth-ks0D6T": "x15gq3tw",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1488"
    },
    folioUserImage: {
      "recipes__styles.folioUserImage": "recipes__styles.folioUserImage",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "height-kZKoxP": "x14nwjz3",
      "objectFit-kVIFPx": "xl1xv1r",
      "width-kzqmXN": "x29ncy0",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1495"
    },
    folioUserImageFallback: {
      "recipes__styles.folioUserImageFallback": "recipes__styles.folioUserImageFallback",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xo854b3",
      "display-k1xSpc": "x78zum5",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "height-kZKoxP": "x14nwjz3",
      "justifyContent-kjj79g": "xl56j7k",
      "objectFit-kVIFPx": "xl1xv1r",
      "width-kzqmXN": "x29ncy0",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1505"
    },
    folioUserImageName: {
      "recipes__styles.folioUserImageName": "recipes__styles.folioUserImageName",
      "color-kMwMTN": "xo854b3",
      "display-k1xSpc": "x1lliihq",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "maxWidth-ks0D6T": "x15gq3tw",
      "overflow-kVQacm": "xb3r6kr",
      "textOverflow-kg5iWk": "xlyipyv",
      "whiteSpace-khDVqt": "xuxw1ft",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1521"
    },
    folioAssistantMessage: {
      "recipes__styles.folioAssistantMessage": "recipes__styles.folioAssistantMessage",
      "--message-actions-opacity": "xrfdtdt xk2ldo8 x1d8aefq",
      "--message-actions-pointer-events": "x11u0mlr xzrahgy x1yi7qqf",
      "backgroundColor-kWkggS": "xjbqb8w",
      "borderStyle-ksu8eU": "xng3xce",
      "borderRadius-kaIpWk": "x2u8bby",
      "outline-kI3sdo": "xgqna3q",
      "outlineOffset-kInvED": "x1cm8ssg",
      "padding-kmVPX3": "xztvwtv",
      "flexShrink-kmuXW": "x2lah0s",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1531"
    },
    folioMessageContent: {
      "recipes__styles.folioMessageContent": "recipes__styles.folioMessageContent",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "x43irar",
      "fontSize-kGuDYH": "x1jvydc1",
      "lineHeight-kLWn49": "xv9g4s7",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1554"
    },
    folioMessageStatus: {
      "recipes__styles.folioMessageStatus": "recipes__styles.folioMessageStatus",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "letterSpacing-kb6lSQ": "x1dgsrnt",
      "marginTop-keoZOQ": "x1xmf6yo",
      "textTransform-kP9fke": "xtvhhri",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1561"
    },
    folioInlineError: {
      "recipes__styles.folioInlineError": "recipes__styles.folioInlineError",
      "color-kMwMTN": "xhlxirx",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "xz46xeh",
      "lineHeight-kLWn49": "x1evy7pa",
      "marginTop-keoZOQ": "x1xmf6yo",
      "whiteSpace-khDVqt": "x126k92a",
      "wordBreak-kTgw9": "x13faqbe",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1569"
    },
    folioInlineErrorDetail: {
      "recipes__styles.folioInlineErrorDetail": "recipes__styles.folioInlineErrorDetail",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "lineHeight-kLWn49": "x1evy7pa",
      "marginTop-keoZOQ": "x1gslohp",
      "whiteSpace-khDVqt": "x126k92a",
      "wordBreak-kTgw9": "x13faqbe",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1578"
    },
    folioMarkdownContent: {
      "recipes__styles.folioMarkdownContent": "recipes__styles.folioMarkdownContent",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "x1064d9",
      "fontSize-kGuDYH": "xr1fafj",
      "letterSpacing-kb6lSQ": "x1d5woe5",
      "lineHeight-kLWn49": "xyi2xqc",
      "whiteSpace-khDVqt": "xeaf4i8",
      "wordBreak-kTgw9": "x13faqbe",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1587"
    },
    folioPlainText: {
      "recipes__styles.folioPlainText": "recipes__styles.folioPlainText",
      "whiteSpace-khDVqt": "x126k92a",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1597"
    },
    folioMarkdownParagraph: {
      "recipes__styles.folioMarkdownParagraph": "recipes__styles.folioMarkdownParagraph",
      "margin-kogj98": "x8o5f6s",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1600"
    },
    folioMarkdownHeading1: {
      "recipes__styles.folioMarkdownHeading1": "recipes__styles.folioMarkdownHeading1",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "x1064d9",
      "fontSize-kGuDYH": "x1pvqxga",
      "fontWeight-k63SB2": "x1xrtb89",
      "lineHeight-kLWn49": "x1u7k74",
      "margin-kogj98": "xaumwlq",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1603"
    },
    folioMarkdownHeading2: {
      "recipes__styles.folioMarkdownHeading2": "recipes__styles.folioMarkdownHeading2",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "x1064d9",
      "fontSize-kGuDYH": "xypbdpq",
      "fontWeight-k63SB2": "x1xrtb89",
      "lineHeight-kLWn49": "x132q4wb",
      "margin-kogj98": "xhn726v",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1611"
    },
    folioMarkdownHeading3: {
      "recipes__styles.folioMarkdownHeading3": "recipes__styles.folioMarkdownHeading3",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "x1064d9",
      "fontSize-kGuDYH": "x19d36u7",
      "fontWeight-k63SB2": "x1xlr1w8",
      "lineHeight-kLWn49": "xwn7fz2",
      "margin-kogj98": "xd79spw",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1619"
    },
    folioMarkdownHeading4: {
      "recipes__styles.folioMarkdownHeading4": "recipes__styles.folioMarkdownHeading4",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "x1064d9",
      "fontSize-kGuDYH": "x1j61zf2",
      "fontWeight-k63SB2": "x1s688f",
      "lineHeight-kLWn49": "x37zpob",
      "margin-kogj98": "x1a5p0yu",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1627"
    },
    folioMarkdownUnorderedList: {
      "recipes__styles.folioMarkdownUnorderedList": "recipes__styles.folioMarkdownUnorderedList",
      "listStyleType-kH6xsr": "xtaz4m5",
      "margin-kogj98": "xb0mln7",
      "paddingLeft-kE3dHu": "xd3ty66",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1635"
    },
    folioMarkdownOrderedList: {
      "recipes__styles.folioMarkdownOrderedList": "recipes__styles.folioMarkdownOrderedList",
      "listStyleType-kH6xsr": "x3yw8vx",
      "margin-kogj98": "xb0mln7",
      "paddingLeft-kE3dHu": "xd3ty66",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1640"
    },
    folioMarkdownListItem: {
      "recipes__styles.folioMarkdownListItem": "recipes__styles.folioMarkdownListItem",
      "marginBottom-k1K539": "xu06os2",
      "paddingLeft-kE3dHu": "xj9uezu",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1645"
    },
    folioMarkdownQuote: {
      "recipes__styles.folioMarkdownQuote": "recipes__styles.folioMarkdownQuote",
      "backgroundColor-kWkggS": "x1u2x198",
      "borderLeftColor-kaZRDh": "x1hc7a2l",
      "borderLeftStyle-k4WBpm": "x19ypqd9",
      "borderLeftWidth-kZ1KPB": "xe0pwq",
      "color-kMwMTN": "xo854b3",
      "fontStyle-kKX8nH": "x1k4tb9n",
      "margin-kogj98": "x1gz1zie",
      "padding-kmVPX3": "xzlze7p",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1649"
    },
    folioMarkdownLink: {
      "recipes__styles.folioMarkdownLink": "recipes__styles.folioMarkdownLink",
      "color-kMwMTN": "x4j61rs",
      "textDecorationLine-kMnn75": "xujl8zx",
      "textDecorationThickness-kNySMw": "xyi4chj",
      "textUnderlineOffset-kcSHmL": "xrys4gj",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1659"
    },
    folioMarkdownPre: {
      "recipes__styles.folioMarkdownPre": "recipes__styles.folioMarkdownPre",
      "backgroundColor-kWkggS": "xtul5aa",
      "borderColor-kVAM5u": "x1yi43by",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "margin-kogj98": "x2jticl",
      "maxWidth-ks0D6T": "x193iq5w",
      "overflowX-kXHlph": "xw2csxc",
      "padding-kmVPX3": "x1u325tb",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1665"
    },
    folioMarkdownCode: {
      "recipes__styles.folioMarkdownCode": "recipes__styles.folioMarkdownCode",
      "backgroundColor-kWkggS": "xq0kyp4",
      "borderRadius-kaIpWk": "x12oqio5",
      "borderStyle-ksu8eU": "xng3xce",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x1dc4exh",
      "padding-kmVPX3": "x1nyoefi",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1676"
    },
    folioMarkdownCodeBlock: {
      "recipes__styles.folioMarkdownCodeBlock": "recipes__styles.folioMarkdownCodeBlock",
      "backgroundColor-kWkggS": "xjbqb8w",
      "borderStyle-ksu8eU": "xng3xce",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "xew6w6r",
      "lineHeight-kLWn49": "xqbw90o",
      "padding-kmVPX3": "x1717udv",
      "whiteSpace-khDVqt": "x1sdyfia",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1685"
    },
    folioMarkdownTable: {
      "recipes__styles.folioMarkdownTable": "recipes__styles.folioMarkdownTable",
      "borderCollapse-kLvRdT": "x1mwwwfo",
      "display-k1xSpc": "x1lliihq",
      "margin-kogj98": "xlc38mo",
      "maxWidth-ks0D6T": "x193iq5w",
      "overflowX-kXHlph": "xw2csxc",
      "width-kzqmXN": "xezivpi",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1695"
    },
    folioMarkdownTableHead: {
      "recipes__styles.folioMarkdownTableHead": "recipes__styles.folioMarkdownTableHead",
      "backgroundColor-kWkggS": "x1ttc42c",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1703"
    },
    folioMarkdownTableHeader: {
      "recipes__styles.folioMarkdownTableHeader": "recipes__styles.folioMarkdownTableHeader",
      "borderColor-kVAM5u": "x1yi43by",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "fontWeight-k63SB2": "xuv8nkb",
      "padding-kmVPX3": "x1qmqqgu",
      "textAlign-k9WMMc": "xdpxx8g",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1706"
    },
    folioMarkdownTableCell: {
      "recipes__styles.folioMarkdownTableCell": "recipes__styles.folioMarkdownTableCell",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "minWidth-k7Eaqz": "x1i9suas",
      "padding-kmVPX3": "x1qmqqgu",
      "textAlign-k9WMMc": "xdpxx8g",
      "verticalAlign-kXLuUW": "x16dsc37",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1717"
    },
    folioMarkdownRule: {
      "recipes__styles.folioMarkdownRule": "recipes__styles.folioMarkdownRule",
      "borderBottomStyle-kfdmCh": "x1sy0etr",
      "borderLeftStyle-k4WBpm": "x1b16gh4",
      "borderRightStyle-kSWEuD": "x11pwa6s",
      "borderTopColor-kLZC3w": "xi060kq",
      "borderTopStyle-kPef9Z": "x13fuv20",
      "borderTopWidth-kEafiO": "x178xt8z",
      "margin-kogj98": "x18bl9w9",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1726"
    },
    folioMarkdownStrong: {
      "recipes__styles.folioMarkdownStrong": "recipes__styles.folioMarkdownStrong",
      "color-kMwMTN": "xzam3hi",
      "fontWeight-k63SB2": "x1xlr1w8",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1735"
    },
    folioMarkdownEmphasis: {
      "recipes__styles.folioMarkdownEmphasis": "recipes__styles.folioMarkdownEmphasis",
      "color-kMwMTN": "xo854b3",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1739"
    },
    folioAuxRecord: {
      "recipes__styles.folioAuxRecord": "recipes__styles.folioAuxRecord",
      "backgroundColor-kWkggS": "x1u2x198",
      "borderBottomColor-kL6WhQ": "x1ws6nkb",
      "borderBottomStyle-kfdmCh": "x1q0q8m5",
      "borderBottomWidth-kt9PQ7": "xso031l",
      "borderRadius-kaIpWk": "x2u8bby",
      "borderTopColor-kLZC3w": "xxxrwdy",
      "borderTopStyle-kPef9Z": "x13fuv20",
      "borderTopWidth-kEafiO": "x178xt8z",
      "margin-kogj98": "xuam002",
      "outline-kI3sdo": "xt0gb3i",
      "outlineOffset-kInvED": "x1cm8ssg",
      "padding-kmVPX3": "x12s40zk",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1742"
    },
    folioAuxLabel: {
      "recipes__styles.folioAuxLabel": "recipes__styles.folioAuxLabel",
      "color-kMwMTN": "x4j61rs",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "fontWeight-k63SB2": "xuv8nkb",
      "letterSpacing-kb6lSQ": "x1g5djsm",
      "marginBottom-k1K539": "xu06os2",
      "textTransform-kP9fke": "xtvhhri",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1756"
    },
    folioAuxBody: {
      "recipes__styles.folioAuxBody": "recipes__styles.folioAuxBody",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "xz46xeh",
      "lineHeight-kLWn49": "x1evy7pa",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1765"
    },
    folioAuxText: {
      "recipes__styles.folioAuxText": "recipes__styles.folioAuxText",
      "whiteSpace-khDVqt": "x126k92a",
      "wordBreak-kTgw9": "x13faqbe",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1771"
    },
    folioAuxMeta: {
      "recipes__styles.folioAuxMeta": "recipes__styles.folioAuxMeta",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "marginTop-keoZOQ": "x1ok221b",
      "wordBreak-kTgw9": "x13faqbe",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1775"
    },
    folioErrorRecord: {
      "recipes__styles.folioErrorRecord": "recipes__styles.folioErrorRecord",
      "backgroundColor-kWkggS": "xdknhm1",
      "borderColor-kVAM5u": "x3unyxx",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xhlxirx",
      "outline-kI3sdo": "x679aen",
      "outlineOffset-kInvED": "x1cm8ssg",
      "padding-kmVPX3": "x6yrr3s",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1782"
    },
    folioErrorLabel: {
      "recipes__styles.folioErrorLabel": "recipes__styles.folioErrorLabel",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "fontWeight-k63SB2": "xuv8nkb",
      "letterSpacing-kb6lSQ": "x1g5djsm",
      "marginBottom-k1K539": "xzueoph",
      "textTransform-kP9fke": "xtvhhri",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1793"
    },
    folioErrorText: {
      "recipes__styles.folioErrorText": "recipes__styles.folioErrorText",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "xz46xeh",
      "lineHeight-kLWn49": "x1evy7pa",
      "whiteSpace-khDVqt": "x126k92a",
      "wordBreak-kTgw9": "x13faqbe",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1801"
    },
    folioErrorSuggestion: {
      "recipes__styles.folioErrorSuggestion": "recipes__styles.folioErrorSuggestion",
      "borderTopColor-kLZC3w": "xel8dsn",
      "borderTopStyle-kPef9Z": "x13fuv20",
      "borderTopWidth-kEafiO": "x178xt8z",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "x1cup61c",
      "lineHeight-kLWn49": "x1evy7pa",
      "marginTop-keoZOQ": "x1xmf6yo",
      "paddingTop-kLKAdn": "xm7lytj",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1808"
    },
    folioCatalogRecord: {
      "recipes__styles.folioCatalogRecord": "recipes__styles.folioCatalogRecord",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x1yi43by",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "outline-kI3sdo": "xt0gb3i",
      "outlineOffset-kInvED": "x1cm8ssg",
      "padding-kmVPX3": "x1u325tb",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1818"
    },
    folioCatalogHeader: {
      "recipes__styles.folioCatalogHeader": "recipes__styles.folioCatalogHeader",
      "alignItems-kGNEyG": "x1pha0wt",
      "borderBottomColor-kL6WhQ": "x1ws6nkb",
      "borderBottomStyle-kfdmCh": "x1q0q8m5",
      "borderBottomWidth-kt9PQ7": "xso031l",
      "display-k1xSpc": "x78zum5",
      "flexWrap-kwnvtZ": "x1a02dak",
      "gap-kOIVth": "xbc5af1",
      "marginBottom-k1K539": "x1e56ztr",
      "paddingBottom-kGO01o": "x1ykpatu",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1828"
    },
    folioCatalogTitle: {
      "recipes__styles.folioCatalogTitle": "recipes__styles.folioCatalogTitle",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "x1jvydc1",
      "fontWeight-k63SB2": "x1xlr1w8",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1839"
    },
    folioCatalogQuery: {
      "recipes__styles.folioCatalogQuery": "recipes__styles.folioCatalogQuery",
      "color-kMwMTN": "x4j61rs",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1845"
    },
    folioCatalogList: {
      "recipes__styles.folioCatalogList": "recipes__styles.folioCatalogList",
      "display-k1xSpc": "xrvj5dj",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1850"
    },
    folioCatalogItem: {
      "recipes__styles.folioCatalogItem": "recipes__styles.folioCatalogItem",
      "borderBottomColor-kL6WhQ": "x1ws6nkb",
      "borderBottomStyle-kfdmCh": "x1q0q8m5",
      "borderBottomWidth-kt9PQ7": "xso031l",
      "padding-kmVPX3": "x1gwsi4x",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1853"
    },
    folioCatalogItemId: {
      "recipes__styles.folioCatalogItemId": "recipes__styles.folioCatalogItemId",
      "color-kMwMTN": "x4j61rs",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "fontWeight-k63SB2": "xuv8nkb",
      "wordBreak-kTgw9": "x13faqbe",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1859"
    },
    folioCatalogItemMeta: {
      "recipes__styles.folioCatalogItemMeta": "recipes__styles.folioCatalogItemMeta",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "marginTop-keoZOQ": "x7r5mf7",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1866"
    },
    folioCatalogReason: {
      "recipes__styles.folioCatalogReason": "recipes__styles.folioCatalogReason",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "x1cup61c",
      "lineHeight-kLWn49": "x1evy7pa",
      "marginTop-keoZOQ": "x1ok221b",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1872"
    },
    folioCatalogEmpty: {
      "recipes__styles.folioCatalogEmpty": "recipes__styles.folioCatalogEmpty",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "x1cup61c",
      "padding-kmVPX3": "x1gwsi4x",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1879"
    },
    folioCatalogFooter: {
      "recipes__styles.folioCatalogFooter": "recipes__styles.folioCatalogFooter",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "marginTop-keoZOQ": "x1xmf6yo",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1885"
    },
    folioThinking: {
      "recipes__styles.folioThinking": "recipes__styles.folioThinking",
      "backgroundColor-kWkggS": "xjbqb8w",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "x1r1ijdy",
      "fontSize-kGuDYH": "xz46xeh",
      "lineHeight-kLWn49": "x1dbl2gt",
      "marginBottom-k1K539": "x1sfzahb",
      "padding-kmVPX3": "x12s40zk",
      "whiteSpace-khDVqt": "x126k92a",
      "wordBreak-kTgw9": "x13faqbe",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1891"
    },
    folioTokenInfo: {
      "recipes__styles.folioTokenInfo": "recipes__styles.folioTokenInfo",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "letterSpacing-kb6lSQ": "x1yf5rgg",
      "marginTop-keoZOQ": "xzbgwbi",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1902"
    },
    folioMessageActions: {
      "recipes__styles.folioMessageActions": "recipes__styles.folioMessageActions",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x17d4w8g",
      "justifyContent-kjj79g": "x13a6bvl",
      "marginTop-keoZOQ": "x1xmf6yo",
      "opacity-kSiTet": "x1i6iqpf",
      "pointerEvents-kfzvcC": "x13o6vyb",
      "position-kVAEAm": "x1uhb9sk",
      "transitionDuration-kIyJzY": "xcfkz4t",
      "transitionProperty-k1ekBW": "x19991ni",
      "transitionTimingFunction-kAMwcw": "x9lcvmn",
      "zIndex-kY2c9j": "xhtitgo",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1909"
    },
    mobileFolioMessageActions: {
      "recipes__styles.mobileFolioMessageActions": "recipes__styles.mobileFolioMessageActions",
      "opacity-kSiTet": "x1hc1fzr",
      "pointerEvents-kfzvcC": "x67bb7w",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1923"
    },
    folioCopyIcon: {
      "recipes__styles.folioCopyIcon": "recipes__styles.folioCopyIcon",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x3nfvp2",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1927"
    },
    folioCopyConfirmationIcon: {
      "recipes__styles.folioCopyConfirmationIcon": "recipes__styles.folioCopyConfirmationIcon",
      "alignItems-kGNEyG": "x6s0dn4",
      "color-kMwMTN": "x4j61rs",
      "display-k1xSpc": "x3nfvp2",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1931"
    },
    folioActionButton: {
      "recipes__styles.folioActionButton": "recipes__styles.folioActionButton",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "xfyv0b1",
      "borderColor-kVAM5u": "x16znfdb",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xo854b3",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x3nfvp2",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "justifyContent-kjj79g": "xl56j7k",
      "minHeight-kAzted": "xe0p6wg",
      "minWidth-k7Eaqz": "x1264ykn",
      "opacity-kSiTet": "xwq05k6",
      "padding-kmVPX3": "x1whlmpv",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1936"
    },
    folioRetryButton: {
      "recipes__styles.folioRetryButton": "recipes__styles.folioRetryButton",
      "backgroundColor-kWkggS": "xisamgg",
      "borderColor-kVAM5u": "x1kqwip6",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "x8qahuj",
      "cursor-kkrTdU": "x1ypdohk",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "marginTop-keoZOQ": "xzbgwbi",
      "padding-kmVPX3": "x1jmcyos",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1954"
    },
    folioTool: {
      "recipes__styles.folioTool": "recipes__styles.folioTool",
      "backgroundColor-kWkggS": "x1ttc42c",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "outline-kI3sdo": "x1vgedyu",
      "outlineOffset-kInvED": "x1cm8ssg",
      "padding-kmVPX3": "x6yrr3s",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1967"
    },
    folioToolHeader: {
      "recipes__styles.folioToolHeader": "recipes__styles.folioToolHeader",
      "alignItems-kGNEyG": "x1pha0wt",
      "borderBottomColor-kL6WhQ": "x1ws6nkb",
      "borderBottomStyle-kfdmCh": "x1q0q8m5",
      "borderBottomWidth-kt9PQ7": "xso031l",
      "display-k1xSpc": "x78zum5",
      "marginBottom-k1K539": "x1e56ztr",
      "minWidth-k7Eaqz": "xeuugli",
      "paddingBottom-kGO01o": "x1ykpatu",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1977"
    },
    folioToolHeaderMain: {
      "recipes__styles.folioToolHeaderMain": "recipes__styles.folioToolHeaderMain",
      "alignItems-kGNEyG": "x1pha0wt",
      "display-k1xSpc": "x78zum5",
      "flexWrap-kwnvtZ": "x1a02dak",
      "gap-kOIVth": "x1j9xkj6",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1987"
    },
    folioToolTitle: {
      "recipes__styles.folioToolTitle": "recipes__styles.folioToolTitle",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "xyeytgb",
      "fontWeight-k63SB2": "xuv8nkb",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:1994"
    },
    folioToolDuration: {
      "recipes__styles.folioToolDuration": "recipes__styles.folioToolDuration",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "fontWeight-k63SB2": "x1xlr1w8",
      "padding-kmVPX3": "x1987f1p",
      "whiteSpace-khDVqt": "xuxw1ft",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:2000"
    },
    folioToolSection: {
      "recipes__styles.folioToolSection": "recipes__styles.folioToolSection",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "marginTop-keoZOQ": "x1rhet7l",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:2013"
    },
    folioToolSectionToggle: {
      "recipes__styles.folioToolSectionToggle": "recipes__styles.folioToolSectionToggle",
      "backgroundColor-kWkggS": "xfyv0b1",
      "borderStyle-ksu8eU": "xng3xce",
      "color-kMwMTN": "x4j61rs",
      "cursor-kkrTdU": "x1ypdohk",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "fontWeight-k63SB2": "xuv8nkb",
      "letterSpacing-kb6lSQ": "x9pfba7",
      "padding-kmVPX3": "x1qmqqgu",
      "textAlign-k9WMMc": "xdpxx8g",
      "textTransform-kP9fke": "xtvhhri",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:2021"
    },
    folioToolSectionContent: {
      "recipes__styles.folioToolSectionContent": "recipes__styles.folioToolSectionContent",
      "borderTopColor-kLZC3w": "xxxrwdy",
      "borderTopStyle-kPef9Z": "x13fuv20",
      "borderTopWidth-kEafiO": "x178xt8z",
      "padding-kmVPX3": "xe8ttls",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:2035"
    },
    folioToolData: {
      "recipes__styles.folioToolData": "recipes__styles.folioToolData",
      "overflow-kVQacm": "xysyzu8",
      "padding-kmVPX3": "xd8jtse",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:2041"
    },
    folioToolDataLabel: {
      "recipes__styles.folioToolDataLabel": "recipes__styles.folioToolDataLabel",
      "color-kMwMTN": "x4j61rs",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "fontWeight-k63SB2": "xuv8nkb",
      "letterSpacing-kb6lSQ": "x9pfba7",
      "marginBottom-k1K539": "xzueoph",
      "textTransform-kP9fke": "xtvhhri",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:2045"
    },
    folioToolCode: {
      "recipes__styles.folioToolCode": "recipes__styles.folioToolCode",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "xew6w6r",
      "lineHeight-kLWn49": "xqbw90o",
      "margin-kogj98": "x1ghz6dp",
      "whiteSpace-khDVqt": "x126k92a",
      "wordBreak-kTgw9": "x13faqbe",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:2054"
    },
    folioToolDiff: {
      "recipes__styles.folioToolDiff": "recipes__styles.folioToolDiff",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "x167g77z",
      "gridTemplateColumns-kumcoG": "xcrp9iq",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:2063"
    },
    folioDiffEnhancementStatus: {
      "recipes__styles.folioDiffEnhancementStatus": "recipes__styles.folioDiffEnhancementStatus",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "letterSpacing-kb6lSQ": "x1vyo3qp",
      "marginBottom-k1K539": "xzueoph",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:2068"
    },
    folioSyntaxDiff: {
      "recipes__styles.folioSyntaxDiff": "recipes__styles.folioSyntaxDiff",
      "backgroundColor-kWkggS": "xm5wyw8",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "xng3xce",
      "borderWidth-kMzoRj": "xmkeg23",
      "overflowX-kXHlph": "xw2csxc",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:2075"
    },
    folioSyntaxDiffHead: {
      "recipes__styles.folioSyntaxDiffHead": "recipes__styles.folioSyntaxDiffHead",
      "backgroundColor-kWkggS": "x1ttc42c",
      "color-kMwMTN": "xo854b3",
      "display-k1xSpc": "xrvj5dj",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "fontWeight-k63SB2": "xuv8nkb",
      "gridTemplateColumns-kumcoG": "xnby9oq",
      "letterSpacing-kb6lSQ": "x9pfba7",
      "padding-kmVPX3": "x1jmcyos",
      "textTransform-kP9fke": "xtvhhri",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:2083"
    },
    folioSyntaxDiffRow: {
      "recipes__styles.folioSyntaxDiffRow": "recipes__styles.folioSyntaxDiffRow",
      "borderTopColor-kLZC3w": "xxxrwdy",
      "borderTopStyle-kPef9Z": "x1ejq31n",
      "borderTopWidth-kEafiO": "x178xt8z",
      "display-k1xSpc": "xrvj5dj",
      "gridTemplateColumns-kumcoG": "xnby9oq",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:2095"
    },
    folioSyntaxDiffCell: {
      "recipes__styles.folioSyntaxDiffCell": "recipes__styles.folioSyntaxDiffCell",
      "borderRightColor-k26BEO": "x1sft1f",
      "borderRightStyle-kSWEuD": "x11pwa6s",
      "borderRightWidth-kWqL5O": "xs1s249",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "xew6w6r",
      "lineHeight-kLWn49": "xqbw90o",
      "margin-kogj98": "x1ghz6dp",
      "minWidth-k7Eaqz": "xeuugli",
      "overflowWrap-kHjlTd": "xj0a0fe",
      "padding-kmVPX3": "xbjd7y",
      "whiteSpace-khDVqt": "x126k92a",
      "wordBreak-kTgw9": "x13faqbe",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:2102"
    },
    folioSyntaxDiffHeader: {
      "recipes__styles.folioSyntaxDiffHeader": "recipes__styles.folioSyntaxDiffHeader",
      "backgroundColor-kWkggS": "x1ttc42c",
      "borderTopColor-kLZC3w": "xxxrwdy",
      "borderTopStyle-kPef9Z": "x1ejq31n",
      "borderTopWidth-kEafiO": "x178xt8z",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "fontWeight-k63SB2": "x1xlr1w8",
      "padding-kmVPX3": "x8h5oo0",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:2117"
    },
    folioSyntaxDiffEllipsis: {
      "recipes__styles.folioSyntaxDiffEllipsis": "recipes__styles.folioSyntaxDiffEllipsis",
      "borderTopColor-kLZC3w": "xxxrwdy",
      "borderTopStyle-kPef9Z": "x1ejq31n",
      "borderTopWidth-kEafiO": "x178xt8z",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "xyeytgb",
      "padding-kmVPX3": "xbjd7y",
      "textAlign-k9WMMc": "x2b8uid",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:2128"
    },
    folioSyntaxDiffAdd: {
      "recipes__styles.folioSyntaxDiffAdd": "recipes__styles.folioSyntaxDiffAdd",
      "backgroundColor-kWkggS": "x1ahhr0g",
      "color-kMwMTN": "x4j61rs",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:2138"
    },
    folioSyntaxDiffRemove: {
      "recipes__styles.folioSyntaxDiffRemove": "recipes__styles.folioSyntaxDiffRemove",
      "backgroundColor-kWkggS": "xdknhm1",
      "color-kMwMTN": "xhlxirx",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:2142"
    },
    folioSyntaxDiffChange: {
      "recipes__styles.folioSyntaxDiffChange": "recipes__styles.folioSyntaxDiffChange",
      "backgroundColor-kWkggS": "xzur3x9",
      "color-kMwMTN": "x15u823f",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:2146"
    },
    folioSyntaxDiffMeta: {
      "recipes__styles.folioSyntaxDiffMeta": "recipes__styles.folioSyntaxDiffMeta",
      "color-kMwMTN": "x7xlkyz",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:2150"
    },
    folioSyntaxDiffCyan: {
      "recipes__styles.folioSyntaxDiffCyan": "recipes__styles.folioSyntaxDiffCyan",
      "color-kMwMTN": "x7xlkyz",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:2153"
    },
    folioSyntaxDiffMuted: {
      "recipes__styles.folioSyntaxDiffMuted": "recipes__styles.folioSyntaxDiffMuted",
      "color-kMwMTN": "xo854b3",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:2156"
    },
    folioSyntaxDiffLineNumber: {
      "recipes__styles.folioSyntaxDiffLineNumber": "recipes__styles.folioSyntaxDiffLineNumber",
      "color-kMwMTN": "xo854b3",
      "userSelect-kfSwDN": "x87ps6o",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:2159"
    },
    folioReviewDiffToolbar: {
      "recipes__styles.folioReviewDiffToolbar": "recipes__styles.folioReviewDiffToolbar",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "x1ttc42c",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x883omv",
      "justifyContent-kjj79g": "x1qughib",
      "minHeight-kAzted": "xe0p6wg",
      "padding-kmVPX3": "x8h5oo0",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:2163"
    },
    folioReviewDiffFile: {
      "recipes__styles.folioReviewDiffFile": "recipes__styles.folioReviewDiffFile",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "xhv6frz",
      "fontWeight-k63SB2": "x1xlr1w8",
      "lineHeight-kLWn49": "x1ymj0o",
      "minWidth-k7Eaqz": "xeuugli",
      "overflow-kVQacm": "xb3r6kr",
      "textOverflow-kg5iWk": "xlyipyv",
      "whiteSpace-khDVqt": "xuxw1ft",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:2172"
    },
    folioReviewDiffToggleAll: {
      "recipes__styles.folioReviewDiffToggleAll": "recipes__styles.folioReviewDiffToggleAll",
      "backgroundColor-kWkggS": "xjbqb8w x6p8pi0",
      "borderRadius-kaIpWk": "x2u8bby",
      "borderStyle-ksu8eU": "xng3xce",
      "borderWidth-kMzoRj": "xc342km",
      "color-kMwMTN": "x4j61rs",
      "cursor-kkrTdU": "x1ypdohk",
      "flexShrink-kmuXW": "x2lah0s",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "fontWeight-k63SB2": "x1xlr1w8",
      "outline-kI3sdo": "xtyp3i9",
      "outlineOffset-kInvED": "x13iak60",
      "padding-kmVPX3": "x1jzfyzl",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:2183"
    },
    folioReviewDiffGap: {
      "recipes__styles.folioReviewDiffGap": "recipes__styles.folioReviewDiffGap",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "x1u2x198",
      "display-k1xSpc": "x78zum5",
      "justifyContent-kjj79g": "xl56j7k",
      "minHeight-kAzted": "xe0p6wg",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:2201"
    },
    folioReviewDiffGapButton: {
      "recipes__styles.folioReviewDiffGapButton": "recipes__styles.folioReviewDiffGapButton",
      "alignItems-kGNEyG": "x6s0dn4",
      "alignSelf-kSGwAc": "xkh2ocl",
      "backgroundColor-kWkggS": "xjbqb8w x6p8pi0",
      "borderRadius-kaIpWk": "x2u8bby",
      "borderStyle-ksu8eU": "xng3xce",
      "borderWidth-kMzoRj": "xc342km",
      "color-kMwMTN": "x4j61rs",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x78zum5",
      "justifyContent-kjj79g": "xl56j7k",
      "minWidth-k7Eaqz": "x17s4nb9",
      "outline-kI3sdo": "xtyp3i9",
      "outlineOffset-kInvED": "xhfxdjs",
      "padding-kmVPX3": "xdqdrvq",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:2208"
    },
    folioReviewDiffGapLabel: {
      "recipes__styles.folioReviewDiffGapLabel": "recipes__styles.folioReviewDiffGapLabel",
      "backgroundColor-kWkggS": "xjbqb8w",
      "borderRadius-kaIpWk": "x2u8bby",
      "borderStyle-ksu8eU": "xng3xce",
      "borderWidth-kMzoRj": "xc342km",
      "color-kMwMTN": "xo854b3",
      "cursor-kkrTdU": "x1ypdohk",
      "flex-kUk6DE": "x12lumcd",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "outline-kI3sdo": "xtyp3i9",
      "outlineOffset-kInvED": "xhfxdjs",
      "padding-kmVPX3": "xdqdrvq",
      "textAlign-k9WMMc": "x2b8uid",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:2227"
    },
    folioToolGroup: {
      "recipes__styles.folioToolGroup": "recipes__styles.folioToolGroup",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:2242"
    },
    folioToolGroupSummary: {
      "recipes__styles.folioToolGroupSummary": "recipes__styles.folioToolGroupSummary",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "xjbqb8w x1ylul73",
      "borderStyle-ksu8eU": "xng3xce",
      "color-kMwMTN": "xo854b3",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x78zum5",
      "fontFamily-kMv6JI": "x1r1ijdy",
      "fontSize-kGuDYH": "xyeytgb",
      "fontWeight-k63SB2": "xk50ysn",
      "gap-kOIVth": "x167g77z",
      "outline-kI3sdo": "xtyp3i9",
      "outlineOffset-kInvED": "x7s97pk",
      "padding-kmVPX3": "xokocfn",
      "textAlign-k9WMMc": "xdpxx8g",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:2247"
    },
    folioToolGroupLabel: {
      "recipes__styles.folioToolGroupLabel": "recipes__styles.folioToolGroupLabel",
      "flexShrink-kmuXW": "xs83m0k",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:2264"
    },
    folioToolGroupMeta: {
      "recipes__styles.folioToolGroupMeta": "recipes__styles.folioToolGroupMeta",
      "color-kMwMTN": "xo854b3",
      "fontWeight-k63SB2": "xk50ysn",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:2267"
    },
    folioToolGroupItems: {
      "recipes__styles.folioToolGroupItems": "recipes__styles.folioToolGroupItems",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "x167g77z",
      "padding-kmVPX3": "x1ica2du",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:2271"
    },
    folioToolLog: {
      "recipes__styles.folioToolLog": "recipes__styles.folioToolLog",
      "gap-kOIVth": "x195vfkc",
      "maxHeight-kskxy": "xn3pwtc",
      "overflowY-kORKVm": "x1odjw0f",
      "padding-kmVPX3": "x1rq0sem",
      "scrollbarWidth-k5wCbM": "x1597r2g",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:2277"
    },
    folioThinkingToggle: {
      "recipes__styles.folioThinkingToggle": "recipes__styles.folioThinkingToggle",
      "fontWeight-k63SB2": "xo1l8bm",
      "padding-kmVPX3": "xd8jtse",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:2284"
    },
    folioLogIcon: {
      "recipes__styles.folioLogIcon": "recipes__styles.folioLogIcon",
      "color-kMwMTN": "xo854b3",
      "display-k1xSpc": "x3nfvp2",
      "flexShrink-kmuXW": "x2lah0s",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:2288"
    },
    folioCompactTool: {
      "recipes__styles.folioCompactTool": "recipes__styles.folioCompactTool",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "xjbqb8w",
      "display-k1xSpc": "x78zum5",
      "flexWrap-kwnvtZ": "x1a02dak",
      "gap-kOIVth": "x1jnr06f",
      "padding-kmVPX3": "x1kwg4f2",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:2294"
    },
    folioStandaloneTool: {
      "recipes__styles.folioStandaloneTool": "recipes__styles.folioStandaloneTool",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "xjbqb8w xng4f5b",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "display-k1xSpc": "x78zum5",
      "flexWrap-kwnvtZ": "x1a02dak",
      "gap-kOIVth": "x1j9xkj6",
      "padding-kmVPX3": "x1y43x3g",
      "transitionProperty-k1ekBW": "x15406qy",
      "transitionDuration-kIyJzY": "xcfkz4t",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:2306"
    },
    folioStandaloneToolGlyph: {
      "recipes__styles.folioStandaloneToolGlyph": "recipes__styles.folioStandaloneToolGlyph",
      "alignItems-kGNEyG": "x6s0dn4",
      "color-kMwMTN": "x4j61rs",
      "display-k1xSpc": "x3nfvp2",
      "flexShrink-kmuXW": "x2lah0s",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:2317"
    },
    folioStandaloneToolVerb: {
      "recipes__styles.folioStandaloneToolVerb": "recipes__styles.folioStandaloneToolVerb",
      "color-kMwMTN": "xzam3hi",
      "flexShrink-kmuXW": "x2lah0s",
      "fontSize-kGuDYH": "xyeytgb",
      "fontWeight-k63SB2": "xujcg47",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:2323"
    },
    folioStandaloneToolObject: {
      "recipes__styles.folioStandaloneToolObject": "recipes__styles.folioStandaloneToolObject",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "xyeytgb",
      "maxWidth-ks0D6T": "x193iq5w",
      "minWidth-k7Eaqz": "xeuugli",
      "overflow-kVQacm": "xb3r6kr",
      "textOverflow-kg5iWk": "xlyipyv",
      "whiteSpace-khDVqt": "xuxw1ft",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:2332"
    },
    folioToolActions: {
      "recipes__styles.folioToolActions": "recipes__styles.folioToolActions",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "flexShrink-kmuXW": "x2lah0s",
      "gap-kOIVth": "x195vfkc",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:2343"
    },
    folioGallery: {
      "recipes__styles.folioGallery": "recipes__styles.folioGallery",
      "display-k1xSpc": "x78zum5",
      "flexWrap-kwnvtZ": "x1a02dak",
      "alignItems-kGNEyG": "x6s0dn4",
      "gap-kOIVth": "x167g77z",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:2349"
    },
    folioGalleryImage: {
      "recipes__styles.folioGalleryImage": "recipes__styles.folioGalleryImage",
      "display-k1xSpc": "x1lliihq",
      "height-kZKoxP": "xjp8j0k",
      "width-kzqmXN": "x14atkfc",
      "maxWidth-ks0D6T": "x193iq5w",
      "objectFit-kVIFPx": "x19kjcj4",
      "borderRadius-kaIpWk": "x1xw2mtq",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:2355"
    },
    folioToolImages: {
      "recipes__styles.folioToolImages": "recipes__styles.folioToolImages",
      "flexBasis-kCS8Yb": "x1l7klhg",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:2363"
    },
    folioToolSummary: {
      "recipes__styles.folioToolSummary": "recipes__styles.folioToolSummary",
      "color-kMwMTN": "xzam3hi",
      "flex-kUk6DE": "x98rzlu",
      "fontFamily-kMv6JI": "x1r1ijdy",
      "fontSize-kGuDYH": "xyeytgb",
      "minWidth-k7Eaqz": "xeuugli",
      "overflow-kVQacm": "xb3r6kr",
      "textOverflow-kg5iWk": "xlyipyv",
      "whiteSpace-khDVqt": "xuxw1ft",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:2366"
    },
    folioToolLabel: {
      "recipes__styles.folioToolLabel": "recipes__styles.folioToolLabel",
      "fontFamily-kMv6JI": "xmsun05",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:2376"
    },
    folioToolMeta: {
      "recipes__styles.folioToolMeta": "recipes__styles.folioToolMeta",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:2379"
    },
    folioToolToggle: {
      "recipes__styles.folioToolToggle": "recipes__styles.folioToolToggle",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "xjbqb8w xfyv0b1",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderWidth-kMzoRj": "xc342km",
      "color-kMwMTN": "xzam3hi",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x78zum5",
      "flex-kUk6DE": "x845mor",
      "gap-kOIVth": "x17d4w8g",
      "minHeight-kAzted": "xjwf9q1",
      "minWidth-k7Eaqz": "xeuugli",
      "outline-kI3sdo": "xtyp3i9",
      "padding-kmVPX3": "x1717udv",
      "textAlign-k9WMMc": "x1yc453h",
      "userSelect-kfSwDN": "x87ps6o",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:2384"
    },
    folioToolArgText: {
      "recipes__styles.folioToolArgText": "recipes__styles.folioToolArgText",
      "fontFamily-kMv6JI": "x43irar",
      "fontSize-kGuDYH": "x1cup61c",
      "lineHeight-kLWn49": "x1dbl2gt",
      "whiteSpace-khDVqt": "x126k92a",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:2404"
    },
    folioToolContent: {
      "recipes__styles.folioToolContent": "recipes__styles.folioToolContent",
      "borderTopWidth-kEafiO": "x972fbf",
      "flexBasis-kCS8Yb": "x1l7klhg",
      "marginTop-keoZOQ": "xdj266r",
      "padding-kmVPX3": "xv5kmyd",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:2410"
    },
    folioAnnotationTrigger: {
      "recipes__styles.folioAnnotationTrigger": "recipes__styles.folioAnnotationTrigger",
      "display-k1xSpc": "x78zum5",
      "alignItems-kGNEyG": "x6s0dn4",
      "gap-kOIVth": "x17d4w8g",
      "width-kzqmXN": "xezivpi",
      "padding-kmVPX3": "x9f0cxo",
      "backgroundColor-kWkggS": "xbfg7vj xfyv0b1",
      "borderColor-kVAM5u": "x1yi43by",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "x4j61rs",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "cursor-kkrTdU": "x1ypdohk",
      "outline-kI3sdo": "xtyp3i9",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:2416"
    },
    folioAnnotationItem: {
      "recipes__styles.folioAnnotationItem": "recipes__styles.folioAnnotationItem",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "x1ed6fcf",
      "width-kzqmXN": "xh8yej3",
      "padding-kmVPX3": "x1qmqqgu",
      "textAlign-k9WMMc": "x1yc453h",
      "backgroundColor-kWkggS": "xjbqb8w xfyv0b1",
      "borderWidth-kMzoRj": "xc342km",
      "borderRadius-kaIpWk": "x2u8bby",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "xif65rj",
      "lineHeight-kLWn49": "x37zpob",
      "overflowWrap-kHjlTd": "xj0a0fe",
      "cursor-kkrTdU": "x1ypdohk",
      "outline-kI3sdo": "xtyp3i9",
      "outlineOffset-kInvED": "x2ssjo2",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:2432"
    },
    folioAnnotationQuote: {
      "recipes__styles.folioAnnotationQuote": "recipes__styles.folioAnnotationQuote",
      "color-kMwMTN": "x4j61rs",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "whiteSpace-khDVqt": "xuxw1ft",
      "overflow-kVQacm": "xb3r6kr",
      "textOverflow-kg5iWk": "xlyipyv",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:2450"
    },
    folioConversationAnnotationDock: {
      "recipes__styles.folioConversationAnnotationDock": "recipes__styles.folioConversationAnnotationDock",
      "marginTop-keoZOQ": "x1k70j0n",
      "maxWidth-ks0D6T": "x193iq5w",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:2460"
    },
    folioConversationAnnotationList: {
      "recipes__styles.folioConversationAnnotationList": "recipes__styles.folioConversationAnnotationList",
      "marginTop-keoZOQ": "x1gslohp",
      "maxHeight-kskxy": "xbe37ce",
      "overflowY-kORKVm": "x1odjw0f",
      "overscrollBehavior-kZeWKH": "xish69e",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:2464"
    },
    folioAnnotationMarker: {
      "recipes__styles.folioAnnotationMarker": "recipes__styles.folioAnnotationMarker",
      "display-k1xSpc": "xrvj5dj",
      "placeItems-kgQiWS": "x1ku5rj1",
      "boxSizing-kB7OPa": "x9f619",
      "width-kzqmXN": "xvy4d1p",
      "height-kZKoxP": "x17rw0jw",
      "padding-kmVPX3": "x1717udv",
      "backgroundColor-kWkggS": "xjbqb8w x1xbp5r9",
      "color-kMwMTN": "x4j61rs",
      "borderColor-kVAM5u": "x9r1u3d x8yds74",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "borderRadius-kaIpWk": "x2u8bby",
      "cursor-kkrTdU": "x1ypdohk",
      "transitionProperty-k1ekBW": "xts7igz",
      "transitionDuration-kIyJzY": "xcfkz4t",
      "outline-kI3sdo": "xtyp3i9",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:2475"
    },
    folioAnnotationPopover: {
      "recipes__styles.folioAnnotationPopover": "recipes__styles.folioAnnotationPopover",
      "zIndex-kY2c9j": "x1w0boku",
      "boxSizing-kB7OPa": "x9f619",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "x883omv",
      "width-kzqmXN": "x1782fbm",
      "overflowWrap-kHjlTd": "xj0a0fe",
      "padding-kmVPX3": "xc7ga6q",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x1yi43by",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "boxShadow-kGVxlE": "xjdkkca",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "x1cup61c",
      "lineHeight-kLWn49": "x1evy7pa",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:2493"
    },
    folioAnnotationContent: {
      "recipes__styles.folioAnnotationContent": "recipes__styles.folioAnnotationContent",
      "minHeight-kAzted": "x2lwn1j",
      "overflowY-kORKVm": "x1odjw0f",
      "overscrollBehavior-kZeWKH": "xish69e",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:2512"
    },
    folioAnnotationInput: {
      "recipes__styles.folioAnnotationInput": "recipes__styles.folioAnnotationInput",
      "boxSizing-kB7OPa": "x9f619",
      "width-kzqmXN": "xh8yej3",
      "padding-kmVPX3": "x18tqr4w",
      "resize-kHenm0": "x288g5",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x1yi43by",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xzam3hi",
      "font-kVVagm": "xln7xf2",
      "outline-kI3sdo": "xtyp3i9",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:2517"
    },
    folioAnnotationActions: {
      "recipes__styles.folioAnnotationActions": "recipes__styles.folioAnnotationActions",
      "display-k1xSpc": "x78zum5",
      "flexShrink-kmuXW": "x2lah0s",
      "gap-kOIVth": "x17d4w8g",
      "flexWrap-kwnvtZ": "x1a02dak",
      "justifyContent-kjj79g": "x13a6bvl",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:2530"
    },
    folioAnnotationSave: {
      "recipes__styles.folioAnnotationSave": "recipes__styles.folioAnnotationSave",
      "borderStyle-ksu8eU": "xng3xce",
      "padding-kmVPX3": "x1hq6iwc",
      "backgroundColor-kWkggS": "xisamgg",
      "color-kMwMTN": "xzn77dy",
      "fontSize-kGuDYH": "x1cup61c",
      "cursor-kkrTdU": "x1ypdohk",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:2537"
    },
    folioEmbeddedToolTrigger: {
      "recipes__styles.folioEmbeddedToolTrigger": "recipes__styles.folioEmbeddedToolTrigger",
      "alignItems-kGNEyG": "x1pha0wt",
      "backgroundColor-kWkggS": "xjbqb8w",
      "borderStyle-ksu8eU": "xng3xce",
      "color-kMwMTN": "xzam3hi",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x167g77z",
      "minWidth-k7Eaqz": "xeuugli",
      "padding-kmVPX3": "x1717udv",
      "textAlign-k9WMMc": "xdpxx8g",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:2545"
    },
    folioEmbeddedToolPreview: {
      "recipes__styles.folioEmbeddedToolPreview": "recipes__styles.folioEmbeddedToolPreview",
      "color-kMwMTN": "xo854b3",
      "flex-kUk6DE": "x98rzlu",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "minWidth-k7Eaqz": "xeuugli",
      "overflow-kVQacm": "xb3r6kr",
      "textOverflow-kg5iWk": "xlyipyv",
      "whiteSpace-khDVqt": "xuxw1ft",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:2558"
    },
    folioEmbeddedToolOpen: {
      "recipes__styles.folioEmbeddedToolOpen": "recipes__styles.folioEmbeddedToolOpen",
      "color-kMwMTN": "x4j61rs",
      "flexShrink-kmuXW": "x2lah0s",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "xyeytgb",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:2568"
    },
    threadGroupHeader: {
      "recipes__styles.threadGroupHeader": "recipes__styles.threadGroupHeader",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "x1ttc42c",
      "display-k1xSpc": "x78zum5",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:2574"
    },
    threadGroupCreate: {
      "recipes__styles.threadGroupCreate": "recipes__styles.threadGroupCreate",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "xjbqb8w x17veivm",
      "borderStyle-ksu8eU": "xng3xce",
      "color-kMwMTN": "xo854b3",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x78zum5",
      "flexShrink-kmuXW": "x2lah0s",
      "height-kZKoxP": "x1gnnpzl",
      "justifyContent-kjj79g": "xl56j7k",
      "marginRight-km5ZXQ": "x15ku74s",
      "outline-kI3sdo": "xtyp3i9",
      "outlineOffset-kInvED": "x1bqaal",
      "padding-kmVPX3": "x1717udv",
      "width-kzqmXN": "x1849jeq",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:2582"
    },
    mobileThreadGroupHeader: {
      "recipes__styles.mobileThreadGroupHeader": "recipes__styles.mobileThreadGroupHeader",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:2598"
    },
    mobileThreadGroupCreate: {
      "recipes__styles.mobileThreadGroupCreate": "recipes__styles.mobileThreadGroupCreate",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "xjbqb8w x1ylul73",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "xng3xce",
      "color-kMwMTN": "xo854b3",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x78zum5",
      "flexShrink-kmuXW": "x2lah0s",
      "height-kZKoxP": "x5kalc8",
      "justifyContent-kjj79g": "xl56j7k",
      "marginLeft-koQZXg": "x16vho4v",
      "outline-kI3sdo": "xtyp3i9",
      "outlineOffset-kInvED": "x7s97pk",
      "padding-kmVPX3": "x1717udv",
      "width-kzqmXN": "x10h3iyq",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/recipes.js:2603"
    }
  };

  // components/my-agent-minimal-ui/stylex/controls.js
  var token12 = (name) => `var(--web-ui-${name})`;
  var ink12 = token12("color-text");
  var mutedInk12 = token12("color-text-muted");
  var paper12 = token12("color-surface-muted");
  var paperRaised12 = token12("color-surface");
  var rule12 = token12("color-border");
  var ruleStrong12 = token12("color-border-strong");
  var green12 = token12("color-accent");
  var greenContrast8 = token12("color-accent-contrast");
  var greenWash10 = token12("color-accent-muted");
  var overlay8 = token12("color-overlay");
  var sans10 = token12("font-family-sans");
  var display12 = token12("font-family-display");
  var typeLabel12 = token12("type-label-size");
  var typeBodySmall12 = token12("type-body-small-size");
  var radiusControl10 = token12("radius-control");
  var radiusPill9 = token12("radius-pill");
  var elevationMenu8 = token12("elevation-menu");
  var motionFast6 = token12("motion-fast");
  var controlsStyles3 = {
    settingsSearch: {
      "controls__controlsStyles.settingsSearch": "controls__controlsStyles.settingsSearch",
      "display-k1xSpc": "x1lliihq",
      "position-kVAEAm": "x1n2onr6",
      "maxWidth-ks0D6T": "x6ymgno",
      "marginTop-keoZOQ": "xhrpt6u",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/controls.js:25"
    },
    settingsPickerInput: {
      "controls__controlsStyles.settingsPickerInput": "controls__controlsStyles.settingsPickerInput",
      "boxSizing-kB7OPa": "x9f619",
      "width-kzqmXN": "xh8yej3",
      "minHeight-kAzted": "xgujvf1",
      "padding-kmVPX3": "x153ncpu",
      "borderStyle-ksu8eU": "xng3xce",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "backgroundColor-kWkggS": "xq0kyp4",
      "color-kMwMTN": "xzam3hi xmmk2wl",
      "font-kVVagm": "xln7xf2",
      "opacity-kSiTet": "xfqoyci",
      "outline-kI3sdo": "xtyp3i9",
      "outlineOffset-kInvED": "x1ewu8gn",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/controls.js:31"
    },
    settingsModelInput: {
      "controls__controlsStyles.settingsModelInput": "controls__controlsStyles.settingsModelInput",
      "width-kzqmXN": "xz7d24",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/controls.js:45"
    },
    filterComboboxWidth: {
      "controls__controlsStyles.filterComboboxWidth": "controls__controlsStyles.filterComboboxWidth",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/controls.js:48"
    },
    filterComboboxControl: {
      "controls__controlsStyles.filterComboboxControl": "controls__controlsStyles.filterComboboxControl",
      "minWidth-k7Eaqz": "xeuugli",
      "position-kVAEAm": "x1n2onr6",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/controls.js:51"
    },
    filterComboboxInput: {
      "controls__controlsStyles.filterComboboxInput": "controls__controlsStyles.filterComboboxInput",
      "display-k1xSpc": "x1lliihq",
      "minWidth-k7Eaqz": "xeuugli",
      "paddingInlineEnd-kwRFfy": "x5zjp28",
      "textOverflow-kg5iWk": "xlyipyv",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/controls.js:55"
    },
    filterComboboxTrigger: {
      "controls__controlsStyles.filterComboboxTrigger": "controls__controlsStyles.filterComboboxTrigger",
      "position-kVAEAm": "x10l6tqk",
      "insetBlock-kYYq5F": "xbj9g94",
      "insetInlineEnd-kt4wiu": "x1h1655f",
      "width-kzqmXN": "x1849jeq",
      "display-k1xSpc": "xrvj5dj",
      "placeItems-kgQiWS": "x1ku5rj1",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "outline-kI3sdo": "xfqlk9i",
      "outlineOffset-kInvED": "x2ssjo2",
      "padding-kmVPX3": "x1717udv",
      "backgroundColor-kWkggS": "xjbqb8w",
      "color-kMwMTN": "xzam3hi",
      "cursor-kkrTdU": "x1ypdohk",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/controls.js:61"
    },
    filterComboboxItem: {
      "controls__controlsStyles.filterComboboxItem": "controls__controlsStyles.filterComboboxItem",
      "whiteSpace-khDVqt": "xuxw1ft",
      "overflow-kVQacm": "xb3r6kr",
      "textOverflow-kg5iWk": "xlyipyv",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/controls.js:77"
    },
    filterComboboxDescription: {
      "controls__controlsStyles.filterComboboxDescription": "controls__controlsStyles.filterComboboxDescription",
      "whiteSpace-khDVqt": "xuxw1ft",
      "overflow-kVQacm": "xb3r6kr",
      "textOverflow-kg5iWk": "xlyipyv",
      "direction-ksoyAI": "xzyj77d",
      "textAlign-k9WMMc": "xdpxx8g",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/controls.js:82"
    },
    settingsPickerPopup: {
      "controls__controlsStyles.settingsPickerPopup": "controls__controlsStyles.settingsPickerPopup",
      "zIndex-kY2c9j": "x1n327nk",
      "boxSizing-kB7OPa": "x9f619",
      "padding-kmVPX3": "xfawy5m",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "backgroundColor-kWkggS": "xbfg7vj",
      "color-kMwMTN": "xzam3hi",
      "boxShadow-kGVxlE": "xjdkkca",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/controls.js:89"
    },
    settingsSearchResults: {
      "controls__controlsStyles.settingsSearchResults": "controls__controlsStyles.settingsSearchResults",
      "position-kVAEAm": "x10l6tqk",
      "inset-kpwlN0": "xzsq9en",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/controls.js:99"
    },
    settingsPickerList: {
      "controls__controlsStyles.settingsPickerList": "controls__controlsStyles.settingsPickerList",
      "maxHeight-kskxy": "xkdsgaw",
      "overflow-kVQacm": "xysyzu8",
      "overscrollBehavior-kZeWKH": "xish69e",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/controls.js:103"
    },
    settingsPickerItem: {
      "controls__controlsStyles.settingsPickerItem": "controls__controlsStyles.settingsPickerItem",
      "padding-kmVPX3": "x1160tuk",
      "borderRadius-kaIpWk": "x12oqio5",
      "overflowWrap-kHjlTd": "xj0a0fe",
      "cursor-kkrTdU": "x1ypdohk",
      "backgroundColor-kWkggS": "xf12j37",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/controls.js:108"
    },
    settingsPickerDescription: {
      "controls__controlsStyles.settingsPickerDescription": "controls__controlsStyles.settingsPickerDescription",
      "display-k1xSpc": "x1lliihq",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "xyeytgb",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/controls.js:115"
    },
    settingsSelectTrigger: {
      "controls__controlsStyles.settingsSelectTrigger": "controls__controlsStyles.settingsSelectTrigger",
      "display-k1xSpc": "x78zum5",
      "alignItems-kGNEyG": "x6s0dn4",
      "justifyContent-kjj79g": "x1qughib",
      "gap-kOIVth": "x167g77z",
      "textAlign-k9WMMc": "x1yc453h",
      "cursor-kkrTdU": "x1ypdohk xtgyt42",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/controls.js:120"
    },
    settingsLabeledSelect: {
      "controls__controlsStyles.settingsLabeledSelect": "controls__controlsStyles.settingsLabeledSelect",
      "maxWidth-ks0D6T": "xenqwtf",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/controls.js:128"
    },
    settingsSelectPopup: {
      "controls__controlsStyles.settingsSelectPopup": "controls__controlsStyles.settingsSelectPopup",
      "width-kzqmXN": "x1hhjr3y",
      "maxWidth-ks0D6T": "x7k7lee",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/controls.js:131"
    },
    settingsSelectItem: {
      "controls__controlsStyles.settingsSelectItem": "controls__controlsStyles.settingsSelectItem",
      "fontWeight-k63SB2": "xkj54ki",
      "opacity-kSiTet": "xtlgd9q",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/controls.js:135"
    },
    settingsPickerEmpty: {
      "controls__controlsStyles.settingsPickerEmpty": "controls__controlsStyles.settingsPickerEmpty",
      "display-k1xSpc": "x1lliihq",
      "padding-kmVPX3": "x1160tuk",
      "color-kMwMTN": "xo854b3",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/controls.js:139"
    },
    settingsPreferenceRow: {
      "controls__controlsStyles.settingsPreferenceRow": "controls__controlsStyles.settingsPreferenceRow",
      "alignItems-kGNEyG": "x1cy8zhl",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x1665zp3",
      "justifyContent-kjj79g": "x1qughib",
      "padding-kmVPX3": "xrbbaph",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/controls.js:144"
    },
    settingsPreferenceCopy: {
      "controls__controlsStyles.settingsPreferenceCopy": "controls__controlsStyles.settingsPreferenceCopy",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "x1nejdyq",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/controls.js:152"
    },
    settingsPreferenceTitle: {
      "controls__controlsStyles.settingsPreferenceTitle": "controls__controlsStyles.settingsPreferenceTitle",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "x1jvydc1",
      "fontWeight-k63SB2": "x1s688f",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/controls.js:157"
    },
    settingsPreferenceDescription: {
      "controls__controlsStyles.settingsPreferenceDescription": "controls__controlsStyles.settingsPreferenceDescription",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "x1cup61c",
      "lineHeight-kLWn49": "x1evy7pa",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/controls.js:162"
    },
    appearanceSelectRow: {
      "controls__controlsStyles.appearanceSelectRow": "controls__controlsStyles.appearanceSelectRow",
      "@media (max-width: 560px)_flexDirection-k7RFa4": "x1oouwu2",
      "@media (max-width: 560px)_gap-kzuudu": "x1ovtwlx",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/controls.js:167"
    },
    settingsSwitchTrack: {
      "controls__controlsStyles.settingsSwitchTrack": "controls__controlsStyles.settingsSwitchTrack",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "xq0kyp4 xavwgc3",
      "borderColor-kVAM5u": "x3m1fhv x42b5cn",
      "borderRadius-kaIpWk": "xnazypp",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "boxSizing-kB7OPa": "x9f619",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x3nfvp2",
      "flexShrink-kmuXW": "x2lah0s",
      "height-kZKoxP": "x1qx5ct2",
      "marginTop-keoZOQ": "xr9ek0c",
      "outline-kI3sdo": "xtyp3i9",
      "outlineOffset-kInvED": "x1hl8ikr",
      "padding-kmVPX3": "x1i3ajwb",
      "transitionDuration-kIyJzY": "xcfkz4t",
      "transitionProperty-k1ekBW": "xts7igz",
      "width-kzqmXN": "x14qfxbe",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/controls.js:173"
    },
    settingsSwitchThumb: {
      "controls__controlsStyles.settingsSwitchThumb": "controls__controlsStyles.settingsSwitchThumb",
      "backgroundColor-kWkggS": "xnahnr7 xgcc42q",
      "borderRadius-kaIpWk": "xnazypp",
      "display-k1xSpc": "x1lliihq",
      "height-kZKoxP": "x1v9usgg",
      "marginInlineStart-keTefX": "x1lziwak x15craib",
      "transitionDuration-kIyJzY": "xcfkz4t",
      "transitionProperty-k1ekBW": "x1v5o1qf",
      "width-kzqmXN": "x6jxa94",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/controls.js:193"
    },
    settingsHeaderActions: {
      "controls__controlsStyles.settingsHeaderActions": "controls__controlsStyles.settingsHeaderActions",
      "alignItems-kGNEyG": "xuk3077",
      "display-k1xSpc": "x78zum5",
      "flexShrink-kmuXW": "x2lah0s",
      "flexWrap-kwnvtZ": "x1a02dak",
      "gap-kOIVth": "x1af02g3",
      "justifyContent-kjj79g": "x13a6bvl",
      "@media (max-width: 680px)_alignItems-kXLlor": "xiavmr3",
      "@media (max-width: 680px)_flexDirection-kQmE7C": "x1nhm2qt",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/controls.js:203"
    },
    fieldGroup: {
      "controls__controlsStyles.fieldGroup": "controls__controlsStyles.fieldGroup",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "x1baocgg",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/controls.js:215"
    },
    fieldLabel: {
      "controls__controlsStyles.fieldLabel": "controls__controlsStyles.fieldLabel",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "x43irar",
      "fontSize-kGuDYH": "xyeytgb",
      "fontWeight-k63SB2": "xujcg47",
      "lineHeight-kLWn49": "x1e6ixt1",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/controls.js:220"
    },
    fieldControl: {
      "controls__controlsStyles.fieldControl": "controls__controlsStyles.fieldControl",
      "appearance-kysU6D": "xjyslct",
      "backgroundColor-kWkggS": "xq0kyp4",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "xng3xce",
      "boxSizing-kB7OPa": "x9f619",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "x43irar",
      "fontSize-kGuDYH": "x1cup61c",
      "lineHeight-kLWn49": "x1u9v6ox",
      "minHeight-kAzted": "xu97haq",
      "minWidth-k7Eaqz": "xeuugli",
      "outline-kI3sdo": "xfqlk9i",
      "outlineOffset-kInvED": "x1y3gkto",
      "padding-kmVPX3": "xo9ii7c",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/controls.js:227"
    },
    nativeSelect: {
      "controls__controlsStyles.nativeSelect": "controls__controlsStyles.nativeSelect",
      "appearance-kysU6D": "x1xb5t5o",
      "paddingRight-kpe85a": "x18qnlg7",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/controls.js:244"
    },
    dialogOverlay: {
      "controls__controlsStyles.dialogOverlay": "controls__controlsStyles.dialogOverlay",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "x1ixf6sa",
      "display-k1xSpc": "x78zum5",
      "inset-kpwlN0": "x10a8y8t",
      "justifyContent-kjj79g": "xl56j7k",
      "padding-kmVPX3": "x11etush",
      "position-kVAEAm": "xixxii4",
      "zIndex-kY2c9j": "x1478y4x",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/controls.js:248"
    },
    dialogPanel: {
      "controls__controlsStyles.dialogPanel": "controls__controlsStyles.dialogPanel",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderRadius-kaIpWk": "x1a8t66s",
      "borderStyle-ksu8eU": "xng3xce",
      "boxShadow-kGVxlE": "x1op9wgr",
      "color-kMwMTN": "xzam3hi",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "maxHeight-kskxy": "xy2oaap",
      "overflow-kVQacm": "xb3r6kr",
      "width-kzqmXN": "x1cy49o3",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/controls.js:258"
    },
    dialogBody: {
      "controls__controlsStyles.dialogBody": "controls__controlsStyles.dialogBody",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "xcu8gk1",
      "minHeight-kAzted": "x2lwn1j",
      "overflowY-kORKVm": "x1odjw0f",
      "padding-kmVPX3": "x1vx3so4",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/controls.js:270"
    }
  };

  // components/my-agent-minimal-ui/stylex/settings.js
  var token13 = (name) => `var(--web-ui-${name})`;
  var ink13 = token13("color-text");
  var mutedInk13 = token13("color-text-muted");
  var paper13 = token13("color-surface-muted");
  var paperRaised13 = token13("color-surface");
  var green13 = token13("color-accent");
  var red10 = token13("color-danger");
  var display13 = token13("font-family-display");
  var mono10 = token13("font-family-mono");
  var typeCaption10 = token13("type-caption-size");
  var typeLabel13 = token13("type-label-size");
  var typeBodySmall13 = token13("type-body-small-size");
  var typeHeading8 = token13("type-heading-size");
  var radiusPanel3 = token13("radius-panel");
  var settingsStyles3 = {
    settingsBody: {
      "settings__settingsStyles.settingsBody": "settings__settingsStyles.settingsBody",
      "--my-agent-settings-heading-family": "xwd7p4d",
      "--my-agent-settings-title-weight": "x7akohu",
      "backgroundColor-kWkggS": "xbfg7vj",
      "boxSizing-kB7OPa": "x9f619",
      "height-kZKoxP": "x5yr21d",
      "minHeight-kAzted": "x2lwn1j",
      "overflowY-kORKVm": "x1odjw0f",
      "padding-kmVPX3": "xvk6vvq",
      "width-kzqmXN": "xh8yej3",
      "@media (max-width: 680px)_padding-kHPQXn": "xisu1pu",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/settings.js:19"
    },
    settingsHeader: {
      "settings__settingsStyles.settingsHeader": "settings__settingsStyles.settingsHeader",
      "margin-kogj98": "x19bbpc0",
      "maxWidth-ks0D6T": "x10xiq2s",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/settings.js:33"
    },
    settingsWorkspace: {
      "settings__settingsStyles.settingsWorkspace": "settings__settingsStyles.settingsWorkspace",
      "alignItems-kGNEyG": "x7a106z",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "x1y9zxd1",
      "gridTemplateColumns-kumcoG": "x1nceu0g",
      "margin-kogj98": "x19bbpc0",
      "maxWidth-ks0D6T": "x10xiq2s",
      "paddingTop-kLKAdn": "xm77wn2",
      "@media (max-width: 780px)_gap-kD9SO0": "xy8qhry",
      "@media (max-width: 780px)_gridTemplateColumns-kyhfbP": "x1l0jvs",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/settings.js:37"
    },
    settingsNav: {
      "settings__settingsStyles.settingsNav": "settings__settingsStyles.settingsNav",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "x1jnr06f",
      "position-kVAEAm": "x7wzq59",
      "top-k87sOh": "x8l1umf",
      "@media (max-width: 780px)_position-k281wk": "x1qkatac",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/settings.js:50"
    },
    settingsNavLink: {
      "settings__settingsStyles.settingsNavLink": "settings__settingsStyles.settingsNavLink",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "x1ylul73",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "color-kMwMTN": "xzam3hi",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "x883omv",
      "gridTemplateColumns-kumcoG": "xbq0b9i",
      "padding-kmVPX3": "x6yrr3s",
      "textDecoration-kybGjl": "x1hl2dhg",
      "outline-kI3sdo": "xtyp3i9",
      "outlineOffset-kInvED": "x1hl8ikr",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/settings.js:60"
    },
    settingsNavHeading: {
      "settings__settingsStyles.settingsNavHeading": "settings__settingsStyles.settingsNavHeading",
      "margin-kogj98": "xjji5on",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "xyeytgb",
      "fontWeight-k63SB2": "x1s688f",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/settings.js:73"
    },
    settingsJumpTarget: {
      "settings__settingsStyles.settingsJumpTarget": "settings__settingsStyles.settingsJumpTarget",
      "outline-kI3sdo": "xt0gb3i",
      "outlineOffset-kInvED": "x1ewu8gn",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/settings.js:79"
    },
    settingsNavLinkSelected: {
      "settings__settingsStyles.settingsNavLinkSelected": "settings__settingsStyles.settingsNavLinkSelected",
      "backgroundColor-kWkggS": "x1ahhr0g",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/settings.js:83"
    },
    settingsNavCopy: {
      "settings__settingsStyles.settingsNavCopy": "settings__settingsStyles.settingsNavCopy",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "x1ed6fcf",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/settings.js:86"
    },
    settingsNavDescription: {
      "settings__settingsStyles.settingsNavDescription": "settings__settingsStyles.settingsNavDescription",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "xyeytgb",
      "lineHeight-kLWn49": "x1xfvgam",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/settings.js:92"
    },
    settingsContent: {
      "settings__settingsStyles.settingsContent": "settings__settingsStyles.settingsContent",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/settings.js:97"
    },
    settingsSectionHeader: {
      "settings__settingsStyles.settingsSectionHeader": "settings__settingsStyles.settingsSectionHeader",
      "paddingBottom-kGO01o": "xjkvuk6",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/settings.js:100"
    },
    settingsTitle: {
      "settings__settingsStyles.settingsTitle": "settings__settingsStyles.settingsTitle",
      "fontFamily-kMv6JI": "x1s0bipz",
      "fontSize-kGuDYH": "xneq65o",
      "fontWeight-k63SB2": "xmqi5p1",
      "lineHeight-kLWn49": "x1f41ap9",
      "margin-kogj98": "x177ocmq",
      "overflowWrap-kHjlTd": "xj0a0fe",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/settings.js:103"
    },
    settingsIntro: {
      "settings__settingsStyles.settingsIntro": "settings__settingsStyles.settingsIntro",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "x1jvydc1",
      "lineHeight-kLWn49": "x1jjo3f5",
      "margin-kogj98": "x1ghz6dp",
      "maxWidth-ks0D6T": "xrlsmeg",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/settings.js:111"
    },
    settingsSection: {
      "settings__settingsStyles.settingsSection": "settings__settingsStyles.settingsSection",
      "marginTop-keoZOQ": "xjv05ge",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/settings.js:119"
    },
    settingsTitleRow: {
      "settings__settingsStyles.settingsTitleRow": "settings__settingsStyles.settingsTitleRow",
      "alignItems-kGNEyG": "x7a106z",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x1665zp3",
      "justifyContent-kjj79g": "x1qughib",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/settings.js:122"
    },
    settingsConnectionMark: {
      "settings__settingsStyles.settingsConnectionMark": "settings__settingsStyles.settingsConnectionMark",
      "color-kMwMTN": "xo854b3",
      "flexShrink-kmuXW": "x2lah0s",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "padding-kmVPX3": "x1jmcyos",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/settings.js:128"
    },
    settingsSectionHeading: {
      "settings__settingsStyles.settingsSectionHeading": "settings__settingsStyles.settingsSectionHeading",
      "paddingBottom-kGO01o": "x10b6aqq",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/settings.js:135"
    },
    settingsSectionTitle: {
      "settings__settingsStyles.settingsSectionTitle": "settings__settingsStyles.settingsSectionTitle",
      "fontFamily-kMv6JI": "x1s0bipz",
      "fontSize-kGuDYH": "xypbdpq",
      "fontWeight-k63SB2": "x1s688f",
      "margin-kogj98": "x1ghz6dp",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/settings.js:138"
    },
    settingsSectionDescription: {
      "settings__settingsStyles.settingsSectionDescription": "settings__settingsStyles.settingsSectionDescription",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "x1cup61c",
      "lineHeight-kLWn49": "x1evy7pa",
      "margin-kogj98": "x1pz56wa",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/settings.js:144"
    },
    machineSectionTrigger: {
      "settings__settingsStyles.machineSectionTrigger": "settings__settingsStyles.machineSectionTrigger",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "xjbqb8w x1ylul73",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "xng3xce",
      "color-kMwMTN": "xzam3hi",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x78zum5",
      "fontFamily-kMv6JI": "xjb2p0i",
      "gap-kOIVth": "x1v2ro7d",
      "justifyContent-kjj79g": "x1qughib",
      "minHeight-kAzted": "x1ba4aug",
      "outline-kI3sdo": "xtyp3i9",
      "outlineOffset-kInvED": "x1ewu8gn",
      "padding-kmVPX3": "xwrwnrf",
      "textAlign-k9WMMc": "xdpxx8g",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/settings.js:150"
    },
    machineSectionCopy: {
      "settings__settingsStyles.machineSectionCopy": "settings__settingsStyles.machineSectionCopy",
      "minWidth-k7Eaqz": "xeuugli",
      "overflowWrap-kHjlTd": "xj0a0fe",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/settings.js:168"
    },
    machineSectionCount: {
      "settings__settingsStyles.machineSectionCount": "settings__settingsStyles.machineSectionCount",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "xyeytgb",
      "marginLeft-koQZXg": "x16ydxro",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/settings.js:172"
    },
    machineSectionPanel: {
      "settings__settingsStyles.machineSectionPanel": "settings__settingsStyles.machineSectionPanel",
      "paddingLeft-kE3dHu": "x5tiur9",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/settings.js:177"
    },
    appearanceSample: {
      "settings__settingsStyles.appearanceSample": "settings__settingsStyles.appearanceSample",
      "minWidth-k7Eaqz": "xeuugli",
      "maxWidth-ks0D6T": "x193iq5w",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/settings.js:180"
    },
    appearanceControl: {
      "settings__settingsStyles.appearanceControl": "settings__settingsStyles.appearanceControl",
      "flexShrink-kmuXW": "x2lah0s",
      "minWidth-k7Eaqz": "xeuugli",
      "width-kzqmXN": "xjcl05r",
      "@media (max-width: 560px)_width-kniXjL": "xc1fze",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/settings.js:184"
    },
    accountSessionRow: {
      "settings__settingsStyles.accountSessionRow": "settings__settingsStyles.accountSessionRow",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x1665zp3",
      "justifyContent-kjj79g": "x1qughib",
      "padding-kmVPX3": "xrbbaph",
      "@media (max-width: 560px)_alignItems-kBGVVP": "xpgjd4n",
      "@media (max-width: 560px)_flexDirection-k7RFa4": "x1oouwu2",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/settings.js:190"
    },
    machineAccountRow: {
      "settings__settingsStyles.machineAccountRow": "settings__settingsStyles.machineAccountRow",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "x1v2ro7d",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/settings.js:201"
    },
    machineHelpHeading: {
      "settings__settingsStyles.machineHelpHeading": "settings__settingsStyles.machineHelpHeading",
      "display-k1xSpc": "xrvj5dj",
      "gridTemplateColumns-kumcoG": "x1pmbctz",
      "columnGap-k1C7PZ": "xfex06f",
      "alignItems-kGNEyG": "x6s0dn4",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/settings.js:206"
    },
    machineHelpTrigger: {
      "settings__settingsStyles.machineHelpTrigger": "settings__settingsStyles.machineHelpTrigger",
      "gridColumn-kBCFzs": "x1npkx4u",
      "gridRow-kbNqZ1": "x1ms6mhf",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/settings.js:212"
    },
    machineHelp: {
      "settings__settingsStyles.machineHelp": "settings__settingsStyles.machineHelp",
      "backgroundColor-kWkggS": "xq0kyp4 x6p8pi0",
      "borderRadius-kaIpWk": "x16rqkct",
      "borderStyle-ksu8eU": "xng3xce",
      "color-kMwMTN": "xo854b3",
      "cursor-kkrTdU": "x1ypdohk",
      "height-kZKoxP": "xxk0z11",
      "width-kzqmXN": "xvy4d1p",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/settings.js:216"
    },
    machineHelpPanel: {
      "settings__settingsStyles.machineHelpPanel": "settings__settingsStyles.machineHelpPanel",
      "gridColumn-kBCFzs": "x1osaytk",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/settings.js:225"
    },
    machineFolderActions: {
      "settings__settingsStyles.machineFolderActions": "settings__settingsStyles.machineFolderActions",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x1v2ro7d",
      "justifyContent-kjj79g": "x1qughib",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/settings.js:228"
    },
    machineAddFolder: {
      "settings__settingsStyles.machineAddFolder": "settings__settingsStyles.machineAddFolder",
      "color-kMwMTN": "xzam3hi",
      "flexShrink-kmuXW": "x2lah0s",
      "whiteSpace-khDVqt": "xuxw1ft",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/settings.js:234"
    },
    machinePickerArrow: {
      "settings__settingsStyles.machinePickerArrow": "settings__settingsStyles.machinePickerArrow",
      "flexShrink-kmuXW": "x2lah0s",
      "width-kzqmXN": "xsmyaan",
      "height-kZKoxP": "x1kpxq89",
      "transform-k3aq6I": "x1iffjtl xo3w6fm",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/settings.js:239"
    },
    machineAccountOption: {
      "settings__settingsStyles.machineAccountOption": "settings__settingsStyles.machineAccountOption",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "xjbqb8w x1ylul73 x3wh7u5",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "xng3xce",
      "color-kMwMTN": "xzam3hi",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "xrvj5dj",
      "font-kVVagm": "xln7xf2",
      "gap-kOIVth": "x167g77z",
      "gridTemplateColumns-kumcoG": "x1qpdrs7",
      "outlineOffset-kInvED": "x2ssjo2",
      "padding-kmVPX3": "x7z7khe",
      "textAlign-k9WMMc": "xdpxx8g",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/settings.js:245"
    },
    machineIdentityActions: {
      "settings__settingsStyles.machineIdentityActions": "settings__settingsStyles.machineIdentityActions",
      "justifyContent-kjj79g": "x1nhvcw1",
      "gap-kOIVth": "xou54vl",
      "marginTop-keoZOQ": "x1k70j0n",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/settings.js:261"
    },
    machineAccountLink: {
      "settings__settingsStyles.machineAccountLink": "settings__settingsStyles.machineAccountLink",
      "backgroundColor-kWkggS": "xjbqb8w",
      "borderStyle-ksu8eU": "xng3xce",
      "color-kMwMTN": "xo854b3",
      "cursor-kkrTdU": "x1ypdohk xtgyt42",
      "fontSize-kGuDYH": "xyeytgb",
      "minHeight-kAzted": "x21xpn4",
      "opacity-kSiTet": "xfqoyci",
      "padding-kmVPX3": "x1717udv",
      "textDecorationLine-kMnn75": "x1sur9pj",
      "textUnderlineOffset-kcSHmL": "xda060z",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/settings.js:266"
    },
    machineAccountActions: {
      "settings__settingsStyles.machineAccountActions": "settings__settingsStyles.machineAccountActions",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "flexWrap-kwnvtZ": "x1a02dak",
      "gap-kOIVth": "xmmi0ta",
      "justifyContent-kjj79g": "x13a6bvl",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/settings.js:278"
    },
    machineAccountConfirmation: {
      "settings__settingsStyles.machineAccountConfirmation": "settings__settingsStyles.machineAccountConfirmation",
      "color-kMwMTN": "xo854b3",
      "flexBasis-kCS8Yb": "x1l7klhg",
      "fontSize-kGuDYH": "xyeytgb",
      "lineHeight-kLWn49": "x1evy7pa",
      "maxWidth-ks0D6T": "x1dq269h",
      "textAlign-k9WMMc": "xdpxx8g",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/settings.js:285"
    },
    machineAccountButton: {
      "settings__settingsStyles.machineAccountButton": "settings__settingsStyles.machineAccountButton",
      "marginTop-keoZOQ": "xdj266r",
      "minHeight-kAzted": "x141feeh",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/settings.js:293"
    },
    machineAccountDangerButton: {
      "settings__settingsStyles.machineAccountDangerButton": "settings__settingsStyles.machineAccountDangerButton",
      "color-kMwMTN": "xhlxirx",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/settings.js:297"
    },
    settingsStatus: {
      "settings__settingsStyles.settingsStatus": "settings__settingsStyles.settingsStatus",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "minHeight-kAzted": "x1o1nzlu",
      "paddingTop-kLKAdn": "x889kno",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/settings.js:300"
    },
    settingsStatusError: {
      "settings__settingsStyles.settingsStatusError": "settings__settingsStyles.settingsStatusError",
      "color-kMwMTN": "xhlxirx",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/settings.js:307"
    },
    settingsDirectoryList: {
      "settings__settingsStyles.settingsDirectoryList": "settings__settingsStyles.settingsDirectoryList",
      "listStyle-kB88ic": "xe8uvvx",
      "margin-kogj98": "x1ghz6dp",
      "padding-kmVPX3": "x1717udv",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/settings.js:310"
    },
    settingsDirectoryRow: {
      "settings__settingsStyles.settingsDirectoryRow": "settings__settingsStyles.settingsDirectoryRow",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x1c1vhfx",
      "justifyContent-kjj79g": "x1qughib",
      "padding-kmVPX3": "x1b4vry6",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/settings.js:315"
    },
    settingsDirectoryCopy: {
      "settings__settingsStyles.settingsDirectoryCopy": "settings__settingsStyles.settingsDirectoryCopy",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "fontSize-kGuDYH": "x1cup61c",
      "gap-kOIVth": "x1jnr06f",
      "minWidth-k7Eaqz": "xeuugli",
      "overflowWrap-kHjlTd": "xj0a0fe",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/settings.js:322"
    },
    settingsEmptyState: {
      "settings__settingsStyles.settingsEmptyState": "settings__settingsStyles.settingsEmptyState",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "x1cup61c",
      "margin-kogj98": "xhv1u6h",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/settings.js:330"
    },
    settingsAction: {
      "settings__settingsStyles.settingsAction": "settings__settingsStyles.settingsAction",
      "backgroundColor-kWkggS": "x1l9ydpy",
      "borderRadius-kaIpWk": "x1lpxpf2",
      "borderStyle-ksu8eU": "xng3xce",
      "color-kMwMTN": "x8qahuj",
      "cursor-kkrTdU": "x1ypdohk",
      "fontSize-kGuDYH": "x1cup61c",
      "marginTop-keoZOQ": "xw7yly9",
      "padding-kmVPX3": "x153ncpu",
      "outline-kI3sdo": "xtyp3i9",
      "outlineOffset-kInvED": "x1hl8ikr",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/settings.js:335"
    },
    settingsQuietAction: {
      "settings__settingsStyles.settingsQuietAction": "settings__settingsStyles.settingsQuietAction",
      "backgroundColor-kWkggS": "xq0kyp4 x6p8pi0",
      "borderRadius-kaIpWk": "x1lpxpf2",
      "borderStyle-ksu8eU": "xng3xce",
      "color-kMwMTN": "xzam3hi",
      "cursor-kkrTdU": "x1ypdohk",
      "fontSize-kGuDYH": "xyeytgb",
      "marginTop-keoZOQ": "xw7yly9",
      "padding-kmVPX3": "x2lkgqm",
      "outline-kI3sdo": "xtyp3i9",
      "outlineOffset-kInvED": "x1hl8ikr",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/settings.js:347"
    },
    settingsServerForm: {
      "settings__settingsStyles.settingsServerForm": "settings__settingsStyles.settingsServerForm",
      "alignItems-kGNEyG": "x1qjc9v5",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "x883omv",
      "gridTemplateColumns-kumcoG": "xxfwaov",
      "marginTop-keoZOQ": "xw7yly9",
      "@media (max-width: 680px)_gridTemplateColumns-kmCKJZ": "x2s4wb2",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/settings.js:359"
    },
    settingsServerInput: {
      "settings__settingsStyles.settingsServerInput": "settings__settingsStyles.settingsServerInput",
      "backgroundColor-kWkggS": "xq0kyp4",
      "borderRadius-kaIpWk": "x1lpxpf2",
      "borderStyle-ksu8eU": "xng3xce",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "xyeytgb",
      "minWidth-k7Eaqz": "xeuugli",
      "padding-kmVPX3": "x1uzaqoa",
      "outline-kI3sdo": "xtyp3i9",
      "outlineOffset-kInvED": "x1y3gkto",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/settings.js:369"
    },
    settingsTitleRowResponsive: {
      "settings__settingsStyles.settingsTitleRowResponsive": "settings__settingsStyles.settingsTitleRowResponsive",
      "@media (max-width: 680px)_alignItems-kXLlor": "xiavmr3",
      "@media (max-width: 680px)_flexDirection-kQmE7C": "x1nhm2qt",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/settings.js:381"
    },
    settingsClose: {
      "settings__settingsStyles.settingsClose": "settings__settingsStyles.settingsClose",
      "backgroundColor-kWkggS": "x1ylul73",
      "borderStyle-ksu8eU": "xng3xce",
      "color-kMwMTN": "xzam3hi x1uf8kzk",
      "outline-kI3sdo": "xfqlk9i",
      "outlineOffset-kInvED": "x1hl8ikr",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/settings.js:387"
    }
  };

  // components/my-agent-minimal-ui/stylex/admin.js
  var token14 = (name) => `var(--web-ui-${name})`;
  var ink14 = token14("color-text");
  var mutedInk14 = token14("color-text-muted");
  var paper14 = token14("color-surface-muted");
  var paperRaised14 = token14("color-surface");
  var paperMuted10 = token14("color-canvas");
  var rule13 = token14("color-border");
  var ruleStrong13 = token14("color-border-strong");
  var green14 = token14("color-accent");
  var greenWash11 = token14("color-accent-muted");
  var successWash3 = token14("color-success-muted");
  var red11 = token14("color-danger");
  var redWash8 = token14("color-danger-muted");
  var sans11 = token14("font-family-sans");
  var display14 = token14("font-family-display");
  var mono11 = token14("font-family-mono");
  var typeMicro8 = token14("type-micro-size");
  var typeCaption11 = token14("type-caption-size");
  var typeLabel14 = token14("type-label-size");
  var typeBodySmall14 = token14("type-body-small-size");
  var typeBody6 = token14("type-body-size");
  var radiusControl11 = token14("radius-control");
  var radiusDialog6 = token14("radius-dialog");
  var radiusPill10 = token14("radius-pill");
  var adminStyles3 = {
    accountPage: {
      "admin__adminStyles.accountPage": "admin__adminStyles.accountPage",
      "backgroundColor-kWkggS": "xbfg7vj",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "x43irar",
      "minHeight-kAzted": "x1ov3xa9",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/admin.js:31"
    },
    accountMasthead: {
      "admin__adminStyles.accountMasthead": "admin__adminStyles.accountMasthead",
      "alignItems-kGNEyG": "x6s0dn4",
      "color-kMwMTN": "xzam3hi",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "x1c1vhfx",
      "gridTemplateColumns-kumcoG": "xfu4s1e",
      "minHeight-kAzted": "xt55aet",
      "padding-kmVPX3": "xxsrz4m",
      "@media (max-width: 680px)_gap-kabub6": "xz2f5js",
      "@media (max-width: 680px)_gridTemplateColumns-kmCKJZ": "x12d4l24",
      "@media (max-width: 680px)_padding-kHPQXn": "x1wxyd7s",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/admin.js:37"
    },
    accountBrand: {
      "admin__adminStyles.accountBrand": "admin__adminStyles.accountBrand",
      "alignItems-kGNEyG": "x1pha0wt",
      "color-kMwMTN": "x1heor9g",
      "display-k1xSpc": "x78zum5",
      "fontFamily-kMv6JI": "xt26sga",
      "gap-kOIVth": "x1j9xkj6",
      "textDecoration-kybGjl": "x1hl2dhg",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/admin.js:51"
    },
    accountStatusMark: {
      "admin__adminStyles.accountStatusMark": "admin__adminStyles.accountStatusMark",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "xyeytgb",
      "@media (max-width: 680px)_display-kt7eWV": "x1mspsdk",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/admin.js:59"
    },
    accountBackLink: {
      "admin__adminStyles.accountBackLink": "admin__adminStyles.accountBackLink",
      "alignItems-kGNEyG": "x6s0dn4",
      "color-kMwMTN": "x1heor9g",
      "display-k1xSpc": "x78zum5",
      "fontSize-kGuDYH": "xyeytgb",
      "gap-kOIVth": "x17d4w8g",
      "justifySelf-kFhvOy": "x1qab1bc",
      "textDecoration-kybGjl": "x1hl2dhg",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/admin.js:64"
    },
    accountCanvas: {
      "admin__adminStyles.accountCanvas": "admin__adminStyles.accountCanvas",
      "boxSizing-kB7OPa": "x9f619",
      "display-k1xSpc": "x78zum5",
      "justifyContent-kjj79g": "xl56j7k",
      "minHeight-kAzted": "x1fzvg6p",
      "padding-kmVPX3": "x1rqijio",
      "@media (max-width: 680px)_padding-kHPQXn": "x1a9o904",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/admin.js:73"
    },
    accountLedger: {
      "admin__adminStyles.accountLedger": "admin__adminStyles.accountLedger",
      "alignSelf-kSGwAc": "xqcrz7y",
      "boxSizing-kB7OPa": "x9f619",
      "maxWidth-ks0D6T": "xapjn7j",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/admin.js:81"
    },
    accountHeading: {
      "admin__adminStyles.accountHeading": "admin__adminStyles.accountHeading",
      "padding-kmVPX3": "x162fzfw",
      "@media (max-width: 680px)_padding-kHPQXn": "x1sjyxqk",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/admin.js:87"
    },
    accountTitle: {
      "admin__adminStyles.accountTitle": "admin__adminStyles.accountTitle",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "x1lgkstg",
      "fontWeight-k63SB2": "x1s688f",
      "letterSpacing-kb6lSQ": "x1w69ole",
      "lineHeight-kLWn49": "x1f41ap9",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/admin.js:91"
    },
    accountIntro: {
      "admin__adminStyles.accountIntro": "admin__adminStyles.accountIntro",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "xz46xeh",
      "lineHeight-kLWn49": "x1jjo3f5",
      "marginTop-keoZOQ": "x1anpbxc",
      "maxWidth-ks0D6T": "xiky8lt",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/admin.js:98"
    },
    adminLedger: {
      "admin__adminStyles.adminLedger": "admin__adminStyles.adminLedger",
      "maxWidth-ks0D6T": "x4gyc16",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/admin.js:105"
    },
    adminCanvas: {
      "admin__adminStyles.adminCanvas": "admin__adminStyles.adminCanvas",
      "paddingBottom-kGO01o": "x1m7pmia",
      "paddingTop-kLKAdn": "x9orja2",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/admin.js:108"
    },
    adminHeading: {
      "admin__adminStyles.adminHeading": "admin__adminStyles.adminHeading",
      "paddingBottom-kGO01o": "x1hhzuzn",
      "paddingTop-kLKAdn": "x1cnzs8",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/admin.js:112"
    },
    adminHeadingRow: {
      "admin__adminStyles.adminHeadingRow": "admin__adminStyles.adminHeadingRow",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "xaobbuh",
      "justifyContent-kjj79g": "x1qughib",
      "@media (max-width: 680px)_alignItems-kXLlor": "x1n1v5ay",
      "@media (max-width: 680px)_flexDirection-kQmE7C": "x1nhm2qt",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/admin.js:116"
    },
    adminTitle: {
      "admin__adminStyles.adminTitle": "admin__adminStyles.adminTitle",
      "fontSize-kGuDYH": "xneq65o",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/admin.js:123"
    },
    adminSection: {
      "admin__adminStyles.adminSection": "admin__adminStyles.adminSection",
      "padding-kmVPX3": "xixf7gu",
      "@media (max-width: 680px)_padding-kHPQXn": "x13ryfj5",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/admin.js:126"
    },
    adminCreateLayout: {
      "admin__adminStyles.adminCreateLayout": "admin__adminStyles.adminCreateLayout",
      "alignItems-kGNEyG": "xpqajaz",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "x1rzw5jd",
      "gridTemplateColumns-kumcoG": "xr9o1b1",
      "@media (max-width: 760px)_alignItems-kbBer0": "x1yiwvkq",
      "@media (max-width: 760px)_gap-k1n0Kt": "x7x7q8u",
      "@media (max-width: 760px)_gridTemplateColumns-kL9Mnl": "x1guth9d",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/admin.js:130"
    },
    adminSectionLead: {
      "admin__adminStyles.adminSectionLead": "admin__adminStyles.adminSectionLead",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/admin.js:141"
    },
    adminCreateForm: {
      "admin__adminStyles.adminCreateForm": "admin__adminStyles.adminCreateForm",
      "alignItems-kGNEyG": "x1qjc9v5",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "x883omv",
      "gridTemplateColumns-kumcoG": "x1aa9btg",
      "minWidth-k7Eaqz": "xeuugli",
      "@media (max-width: 760px)_gridTemplateColumns-kL9Mnl": "x1guth9d",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/admin.js:144"
    },
    adminAccountsHeading: {
      "admin__adminStyles.adminAccountsHeading": "admin__adminStyles.adminAccountsHeading",
      "alignItems-kGNEyG": "xpqajaz",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x33pbmt",
      "justifyContent-kjj79g": "x1qughib",
      "@media (max-width: 680px)_alignItems-kXLlor": "xiavmr3",
      "@media (max-width: 680px)_flexDirection-kQmE7C": "x1nhm2qt",
      "@media (max-width: 680px)_gap-kabub6": "x1ofba9l",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/admin.js:154"
    },
    adminSearch: {
      "admin__adminStyles.adminSearch": "admin__adminStyles.adminSearch",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "flexShrink-kmuXW": "x2lah0s",
      "gap-kOIVth": "x1j9xkj6",
      "maxWidth-ks0D6T": "xxc7z9f",
      "width-kzqmXN": "xz84dc7",
      "@media (max-width: 680px)_maxWidth-kjKFuQ": "x6yqyv9",
      "@media (max-width: 680px)_width-kdU6so": "xosipr3",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/admin.js:165"
    },
    adminSearchLabel: {
      "admin__adminStyles.adminSearchLabel": "admin__adminStyles.adminSearchLabel",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "xyeytgb",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/admin.js:177"
    },
    adminSearchField: {
      "admin__adminStyles.adminSearchField": "admin__adminStyles.adminSearchField",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "position-kVAEAm": "x1n2onr6",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/admin.js:181"
    },
    adminSearchInput: {
      "admin__adminStyles.adminSearchInput": "admin__adminStyles.adminSearchInput",
      "paddingLeft-kE3dHu": "x17v3rxn",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/admin.js:186"
    },
    adminSearchIcon: {
      "admin__adminStyles.adminSearchIcon": "admin__adminStyles.adminSearchIcon",
      "color-kMwMTN": "xo854b3",
      "left-kbCHJM": "x1c5ba64",
      "pointerEvents-kfzvcC": "x47corl",
      "position-kVAEAm": "x10l6tqk",
      "zIndex-kY2c9j": "x1vjfegm",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/admin.js:190"
    },
    adminResultsMeta: {
      "admin__adminStyles.adminResultsMeta": "admin__adminStyles.adminResultsMeta",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "marginTop-keoZOQ": "xhrpt6u",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/admin.js:197"
    },
    adminAccountList: {
      "admin__adminStyles.adminAccountList": "admin__adminStyles.adminAccountList",
      "listStyle-kB88ic": "xe8uvvx",
      "margin-kogj98": "xliz465",
      "padding-kmVPX3": "x1717udv",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/admin.js:203"
    },
    adminAccountItem: {
      "admin__adminStyles.adminAccountItem": "admin__adminStyles.adminAccountItem",
      "marginBottom-k1K539": "x12nagc",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/admin.js:208"
    },
    adminAccountDisclosure: {
      "admin__adminStyles.adminAccountDisclosure": "admin__adminStyles.adminAccountDisclosure",
      "backgroundColor-kWkggS": "xbfg7vj",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/admin.js:211"
    },
    adminAccountSummary: {
      "admin__adminStyles.adminAccountSummary": "admin__adminStyles.adminAccountSummary",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "xjbqb8w x1ylul73 x1483jx0",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "xng3xce",
      "color-kMwMTN": "xzam3hi",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "xrvj5dj",
      "fontFamily-kMv6JI": "xjb2p0i",
      "gap-kOIVth": "x1v2ro7d",
      "gridTemplateColumns-kumcoG": "x15mkkaz",
      "outline-kI3sdo": "xtyp3i9",
      "outlineOffset-kInvED": "x2ssjo2",
      "padding-kmVPX3": "x14zi5kn",
      "textAlign-k9WMMc": "xdpxx8g",
      "width-kzqmXN": "xh8yej3",
      "@media (max-width: 760px)_gridTemplateColumns-kL9Mnl": "xe1fdw4",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/admin.js:216"
    },
    adminAccountIcon: {
      "admin__adminStyles.adminAccountIcon": "admin__adminStyles.adminAccountIcon",
      "alignItems-kGNEyG": "x6s0dn4",
      "color-kMwMTN": "xo854b3",
      "display-k1xSpc": "x78zum5",
      "height-kZKoxP": "x1gnnpzl",
      "justifyContent-kjj79g": "xl56j7k",
      "width-kzqmXN": "x1849jeq",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/admin.js:236"
    },
    adminAccountIdentity: {
      "admin__adminStyles.adminAccountIdentity": "admin__adminStyles.adminAccountIdentity",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "fontSize-kGuDYH": "x1cup61c",
      "gap-kOIVth": "x1jnr06f",
      "minWidth-k7Eaqz": "xeuugli",
      "overflowWrap-kHjlTd": "xj0a0fe",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/admin.js:244"
    },
    adminAccountIdentityValue: {
      "admin__adminStyles.adminAccountIdentityValue": "admin__adminStyles.adminAccountIdentityValue",
      "overflow-kVQacm": "xb3r6kr",
      "textOverflow-kg5iWk": "xlyipyv",
      "whiteSpace-khDVqt": "xuxw1ft",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/admin.js:252"
    },
    adminStatusPill: {
      "admin__adminStyles.adminStatusPill": "admin__adminStyles.adminStatusPill",
      "borderRadius-kaIpWk": "xnazypp",
      "fontSize-kGuDYH": "x18xktdw",
      "fontWeight-k63SB2": "x1xlr1w8",
      "padding-kmVPX3": "x8lhhth",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/admin.js:257"
    },
    adminStatusPillActive: {
      "admin__adminStyles.adminStatusPillActive": "admin__adminStyles.adminStatusPillActive",
      "backgroundColor-kWkggS": "xu1mr6b",
      "color-kMwMTN": "xzam3hi",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/admin.js:263"
    },
    adminStatusPillDisabled: {
      "admin__adminStyles.adminStatusPillDisabled": "admin__adminStyles.adminStatusPillDisabled",
      "backgroundColor-kWkggS": "xdknhm1",
      "color-kMwMTN": "xhlxirx",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/admin.js:267"
    },
    adminRolePill: {
      "admin__adminStyles.adminRolePill": "admin__adminStyles.adminRolePill",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "x18xktdw",
      "fontWeight-k63SB2": "x19s9jnd",
      "padding-kmVPX3": "xdqdrvq",
      "@media (max-width: 760px)_display-kuvUPJ": "xy0uqqd",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/admin.js:271"
    },
    adminDisclosureAction: {
      "admin__adminStyles.adminDisclosureAction": "admin__adminStyles.adminDisclosureAction",
      "alignItems-kGNEyG": "x6s0dn4",
      "color-kMwMTN": "xzam3hi",
      "display-k1xSpc": "x78zum5",
      "fontSize-kGuDYH": "xyeytgb",
      "fontWeight-k63SB2": "x19s9jnd",
      "gap-kOIVth": "x1j9xkj6",
      "justifyContent-kjj79g": "x13a6bvl",
      "@media (max-width: 760px)_display-kuvUPJ": "xy0uqqd",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/admin.js:278"
    },
    adminAccountBody: {
      "admin__adminStyles.adminAccountBody": "admin__adminStyles.adminAccountBody",
      "padding-kmVPX3": "xhv8sl5",
      "@media (max-width: 680px)_padding-kHPQXn": "x1d083hj",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/admin.js:288"
    },
    adminAccountControls: {
      "admin__adminStyles.adminAccountControls": "admin__adminStyles.adminAccountControls",
      "alignItems-kGNEyG": "x7a106z",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x1665zp3",
      "justifyContent-kjj79g": "x1qughib",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/admin.js:292"
    },
    adminSubheading: {
      "admin__adminStyles.adminSubheading": "admin__adminStyles.adminSubheading",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "x19d36u7",
      "fontWeight-k63SB2": "x1s688f",
      "margin-kogj98": "x1ghz6dp",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/admin.js:298"
    },
    adminProviderList: {
      "admin__adminStyles.adminProviderList": "admin__adminStyles.adminProviderList",
      "gap-kOIVth": "x1665zp3",
      "display-k1xSpc": "xrvj5dj",
      "gridTemplateColumns-kumcoG": "x185a7wo",
      "marginTop-keoZOQ": "xw7yly9",
      "@media (max-width: 900px)_gridTemplateColumns-kjdo94": "xyw5f",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/admin.js:304"
    },
    adminProviderRow: {
      "admin__adminStyles.adminProviderRow": "admin__adminStyles.adminProviderRow",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "x15gj94b",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/admin.js:313"
    },
    adminProviderIdentity: {
      "admin__adminStyles.adminProviderIdentity": "admin__adminStyles.adminProviderIdentity",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "fontSize-kGuDYH": "xyeytgb",
      "gap-kOIVth": "x1jnr06f",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/admin.js:319"
    },
    adminProviderActions: {
      "admin__adminStyles.adminProviderActions": "admin__adminStyles.adminProviderActions",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "x167g77z",
      "gridTemplateColumns-kumcoG": "x1o61qjw",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/admin.js:325"
    },
    adminProviderInput: {
      "admin__adminStyles.adminProviderInput": "admin__adminStyles.adminProviderInput",
      "gridColumn-kBCFzs": "x1osaytk",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/admin.js:332"
    },
    adminSearchEmpty: {
      "admin__adminStyles.adminSearchEmpty": "admin__adminStyles.adminSearchEmpty",
      "backgroundColor-kWkggS": "xq0kyp4",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "x1cup61c",
      "margin-kogj98": "xliz465",
      "padding-kmVPX3": "x1u6inbx",
      "textAlign-k9WMMc": "x2b8uid",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/admin.js:335"
    },
    adminAccountPrimaryActions: {
      "admin__adminStyles.adminAccountPrimaryActions": "admin__adminStyles.adminAccountPrimaryActions",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x883omv",
      "@media (max-width: 680px)_alignItems-kXLlor": "xiavmr3",
      "@media (max-width: 680px)_flexDirection-kQmE7C": "x1nhm2qt",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/admin.js:343"
    },
    adminViewThreadsLink: {
      "admin__adminStyles.adminViewThreadsLink": "admin__adminStyles.adminViewThreadsLink",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "xq0kyp4 x6p8pi0",
      "borderRadius-kaIpWk": "x1a8t66s",
      "color-kMwMTN": "xzam3hi",
      "display-k1xSpc": "x3nfvp2",
      "fontSize-kGuDYH": "xyeytgb",
      "fontWeight-k63SB2": "x1xlr1w8",
      "gap-kOIVth": "x1j9xkj6",
      "justifyContent-kjj79g": "xl56j7k",
      "minHeight-kAzted": "x1ba4aug",
      "padding-kmVPX3": "x1csxjeb",
      "textDecoration-kybGjl": "x1hl2dhg",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/admin.js:349"
    },
    adminThreadPage: {
      "admin__adminStyles.adminThreadPage": "admin__adminStyles.adminThreadPage",
      "backgroundColor-kWkggS": "x1ttc42c",
      "color-kMwMTN": "xzam3hi",
      "display-k1xSpc": "xrvj5dj",
      "gridTemplateRows-k9llMU": "x5kzhfm",
      "height-kZKoxP": "xtdtrs8",
      "minHeight-kAzted": "x2lwn1j",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/admin.js:363"
    },
    adminThreadMasthead: {
      "admin__adminStyles.adminThreadMasthead": "admin__adminStyles.adminThreadMasthead",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "xbfg7vj",
      "color-kMwMTN": "xzam3hi",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "x1c1vhfx",
      "gridTemplateColumns-kumcoG": "xsu31va",
      "padding-kmVPX3": "xz3mz2r",
      "@media (max-width: 680px)_gap-kabub6": "xz2f5js",
      "@media (max-width: 680px)_gridTemplateColumns-kmCKJZ": "x10x9jp5",
      "@media (max-width: 680px)_padding-kHPQXn": "x1yqgm0i",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/admin.js:371"
    },
    adminThreadBack: {
      "admin__adminStyles.adminThreadBack": "admin__adminStyles.adminThreadBack",
      "alignItems-kGNEyG": "x6s0dn4",
      "color-kMwMTN": "x1heor9g",
      "display-k1xSpc": "x78zum5",
      "fontSize-kGuDYH": "x1cup61c",
      "gap-kOIVth": "x1j9xkj6",
      "textDecoration-kybGjl": "x1hl2dhg",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/admin.js:381"
    },
    adminThreadIdentity: {
      "admin__adminStyles.adminThreadIdentity": "admin__adminStyles.adminThreadIdentity",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "fontSize-kGuDYH": "xz46xeh",
      "gap-kOIVth": "x195vfkc",
      "minWidth-k7Eaqz": "xeuugli",
      "overflow-kVQacm": "xb3r6kr",
      "textAlign-k9WMMc": "x2b8uid",
      "textOverflow-kg5iWk": "xlyipyv",
      "whiteSpace-khDVqt": "xuxw1ft",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/admin.js:389"
    },
    adminThreadEyebrow: {
      "admin__adminStyles.adminThreadEyebrow": "admin__adminStyles.adminThreadEyebrow",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "x18xktdw",
      "@media (max-width: 680px)_display-kt7eWV": "x1mspsdk",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/admin.js:401"
    },
    adminThreadReadOnly: {
      "admin__adminStyles.adminThreadReadOnly": "admin__adminStyles.adminThreadReadOnly",
      "backgroundColor-kWkggS": "xq0kyp4",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "fontSize-kGuDYH": "xyeytgb",
      "fontWeight-k63SB2": "x1s688f",
      "justifySelf-kFhvOy": "x1qab1bc",
      "padding-kmVPX3": "x8lhhth",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/admin.js:406"
    },
    adminThreadLayout: {
      "admin__adminStyles.adminThreadLayout": "admin__adminStyles.adminThreadLayout",
      "display-k1xSpc": "xrvj5dj",
      "gridTemplateColumns-kumcoG": "x27w4e9",
      "minHeight-kAzted": "x2lwn1j",
      "overflow-kVQacm": "xb3r6kr",
      "@media (max-width: 760px)_gridTemplateColumns-kL9Mnl": "x185wt85",
      "@media (max-width: 760px)_gridTemplateRows-kc3Ucw": "x12vx4ck",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/admin.js:414"
    },
    adminThreadRail: {
      "admin__adminStyles.adminThreadRail": "admin__adminStyles.adminThreadRail",
      "backgroundColor-kWkggS": "x1ttc42c",
      "minHeight-kAzted": "x2lwn1j",
      "overflow-kVQacm": "xb3r6kr",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/admin.js:424"
    },
    adminThreadWorkspace: {
      "admin__adminStyles.adminThreadWorkspace": "admin__adminStyles.adminThreadWorkspace",
      "backgroundColor-kWkggS": "xbfg7vj",
      "display-k1xSpc": "xrvj5dj",
      "gridTemplateRows-k9llMU": "xxq7klm",
      "minHeight-kAzted": "x2lwn1j",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/admin.js:429"
    },
    adminThreadSheetHeader: {
      "admin__adminStyles.adminThreadSheetHeader": "admin__adminStyles.adminThreadSheetHeader",
      "alignItems-kGNEyG": "x1pha0wt",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x1af02g3",
      "justifyContent-kjj79g": "x1qughib",
      "padding-kmVPX3": "xqb5aye",
      "@media (max-width: 680px)_alignItems-kXLlor": "x1n1v5ay",
      "@media (max-width: 680px)_flexDirection-kQmE7C": "x1nhm2qt",
      "@media (max-width: 680px)_padding-kHPQXn": "x10d81ip",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/admin.js:436"
    },
    adminThreadSheetTitle: {
      "admin__adminStyles.adminThreadSheetTitle": "admin__adminStyles.adminThreadSheetTitle",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "xosj86m",
      "margin-kogj98": "x1ghz6dp",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/admin.js:444"
    },
    adminThreadSheetSubtitle: {
      "admin__adminStyles.adminThreadSheetSubtitle": "admin__adminStyles.adminThreadSheetSubtitle",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "x18xktdw",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/admin.js:449"
    },
    adminThreadConversation: {
      "admin__adminStyles.adminThreadConversation": "admin__adminStyles.adminThreadConversation",
      "display-k1xSpc": "xjp7ctv",
      "minHeight-kAzted": "x2lwn1j",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/admin.js:453"
    },
    adminThreadCentered: {
      "admin__adminStyles.adminThreadCentered": "admin__adminStyles.adminThreadCentered",
      "alignItems-kGNEyG": "x6s0dn4",
      "color-kMwMTN": "xo854b3",
      "display-k1xSpc": "x78zum5",
      "justifyContent-kjj79g": "xl56j7k",
      "minHeight-kAzted": "x2lwn1j",
      "padding-kmVPX3": "x15fnm84",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/admin.js:457"
    },
    adminThreadFooter: {
      "admin__adminStyles.adminThreadFooter": "admin__adminStyles.adminThreadFooter",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "x1ttc42c",
      "color-kMwMTN": "xo854b3",
      "display-k1xSpc": "x78zum5",
      "fontSize-kGuDYH": "x18xktdw",
      "gap-kOIVth": "x1j9xkj6",
      "justifyContent-kjj79g": "xl56j7k",
      "padding-kmVPX3": "x1jgyy6p",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/admin.js:465"
    },
    adminThreadIndexFilters: {
      "admin__adminStyles.adminThreadIndexFilters": "admin__adminStyles.adminThreadIndexFilters",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "x1v2ro7d",
      "gridTemplateColumns-kumcoG": "xh34lmo",
      "padding-kmVPX3": "x1yhy31z",
      "@media (max-width: 680px)_padding-kHPQXn": "xl3jt3e",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/admin.js:475"
    },
    adminThreadIndexField: {
      "admin__adminStyles.adminThreadIndexField": "admin__adminStyles.adminThreadIndexField",
      "color-kMwMTN": "xo854b3",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "fontSize-kGuDYH": "x18xktdw",
      "fontWeight-k63SB2": "x1xlr1w8",
      "gap-kOIVth": "x17d4w8g",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/admin.js:482"
    },
    adminThreadIndexFilterActions: {
      "admin__adminStyles.adminThreadIndexFilterActions": "admin__adminStyles.adminThreadIndexFilterActions",
      "alignItems-kGNEyG": "xpqajaz",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x167g77z",
      "gridColumn-kBCFzs": "x1osaytk",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/admin.js:491"
    },
    adminThreadIndexState: {
      "admin__adminStyles.adminThreadIndexState": "admin__adminStyles.adminThreadIndexState",
      "alignItems-kGNEyG": "x6s0dn4",
      "color-kMwMTN": "xo854b3",
      "display-k1xSpc": "x78zum5",
      "flex-kUk6DE": "x98rzlu",
      "justifyContent-kjj79g": "xl56j7k",
      "minHeight-kAzted": "x1xaied3",
      "padding-kmVPX3": "xhdshsa",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/admin.js:497"
    },
    adminThreadIndexTableWrap: {
      "admin__adminStyles.adminThreadIndexTableWrap": "admin__adminStyles.adminThreadIndexTableWrap",
      "overflowX-kXHlph": "xw2csxc",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/admin.js:506"
    },
    adminThreadIndexTable: {
      "admin__adminStyles.adminThreadIndexTable": "admin__adminStyles.adminThreadIndexTable",
      "borderCollapse-kLvRdT": "x1mwwwfo",
      "fontSize-kGuDYH": "x1cup61c",
      "minWidth-k7Eaqz": "x1h6rjhl",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/admin.js:509"
    },
    adminThreadIndexTableHeader: {
      "admin__adminStyles.adminThreadIndexTableHeader": "admin__adminStyles.adminThreadIndexTableHeader",
      "backgroundColor-kWkggS": "x1ttc42c",
      "borderBottomColor-kL6WhQ": "xu964pa",
      "borderBottomStyle-kfdmCh": "x1q0q8m5",
      "borderBottomWidth-kt9PQ7": "xso031l",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "x18xktdw",
      "letterSpacing-kb6lSQ": "x2ujxvm",
      "padding-kmVPX3": "xi0fwqg",
      "textAlign-k9WMMc": "xdpxx8g",
      "textTransform-kP9fke": "xtvhhri",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/admin.js:515"
    },
    adminThreadIndexTableCell: {
      "admin__adminStyles.adminThreadIndexTableCell": "admin__adminStyles.adminThreadIndexTableCell",
      "borderBottomColor-kL6WhQ": "x1ws6nkb",
      "borderBottomStyle-kfdmCh": "x1q0q8m5",
      "borderBottomWidth-kt9PQ7": "xso031l",
      "padding-kmVPX3": "x1o2bzib",
      "verticalAlign-kXLuUW": "xxymvpz",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/admin.js:527"
    },
    adminThreadIndexThreadLink: {
      "admin__adminStyles.adminThreadIndexThreadLink": "admin__adminStyles.adminThreadIndexThreadLink",
      "color-kMwMTN": "xzam3hi",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "x1jnr06f",
      "maxWidth-ks0D6T": "x1lr1uin",
      "textDecoration-kybGjl": "x1hl2dhg",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/admin.js:534"
    },
    adminThreadIndexAccount: {
      "admin__adminStyles.adminThreadIndexAccount": "admin__adminStyles.adminThreadIndexAccount",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "x1jnr06f",
      "maxWidth-ks0D6T": "x16em4ew",
      "overflowWrap-kHjlTd": "xj0a0fe",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/admin.js:542"
    },
    adminThreadIndexPagination: {
      "admin__adminStyles.adminThreadIndexPagination": "admin__adminStyles.adminThreadIndexPagination",
      "alignItems-kGNEyG": "x6s0dn4",
      "color-kMwMTN": "xo854b3",
      "display-k1xSpc": "x78zum5",
      "fontSize-kGuDYH": "x18xktdw",
      "gap-kOIVth": "x1af02g3",
      "justifyContent-kjj79g": "x13a6bvl",
      "padding-kmVPX3": "x1kw0jey",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/admin.js:549"
    },
    adminThreadIndexTags: {
      "admin__adminStyles.adminThreadIndexTags": "admin__adminStyles.adminThreadIndexTags",
      "display-k1xSpc": "x78zum5",
      "flexWrap-kwnvtZ": "x1a02dak",
      "gap-kOIVth": "x1jnr06f",
      "marginTop-keoZOQ": "x1ok221b",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/admin.js:558"
    },
    adminThreadIndexTag: {
      "admin__adminStyles.adminThreadIndexTag": "admin__adminStyles.adminThreadIndexTag",
      "backgroundColor-kWkggS": "xq0kyp4",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "x9b3uko",
      "padding-kmVPX3": "x12ox6j3",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/admin.js:564"
    },
    adminThreadIndexTagFilters: {
      "admin__adminStyles.adminThreadIndexTagFilters": "admin__adminStyles.adminThreadIndexTagFilters",
      "display-k1xSpc": "x78zum5",
      "flexWrap-kwnvtZ": "x1a02dak",
      "gap-kOIVth": "x1nejdyq",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/admin.js:571"
    },
    adminThreadIndexTagFilter: {
      "admin__adminStyles.adminThreadIndexTagFilter": "admin__adminStyles.adminThreadIndexTagFilter",
      "backgroundColor-kWkggS": "xq0kyp4",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "xng3xce",
      "color-kMwMTN": "xo854b3",
      "cursor-kkrTdU": "x1ypdohk",
      "fontFamily-kMv6JI": "xjb2p0i",
      "fontSize-kGuDYH": "x9b3uko",
      "padding-kmVPX3": "x10ed91l",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/admin.js:576"
    },
    adminThreadIndexTagFilterSelected: {
      "admin__adminStyles.adminThreadIndexTagFilterSelected": "admin__adminStyles.adminThreadIndexTagFilterSelected",
      "backgroundColor-kWkggS": "x1ahhr0g",
      "color-kMwMTN": "x4j61rs",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/admin.js:586"
    },
    adminThreadIndexTagOwner: {
      "admin__adminStyles.adminThreadIndexTagOwner": "admin__adminStyles.adminThreadIndexTagOwner",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "x9b3uko",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/admin.js:590"
    },
    adminLabelSection: {
      "admin__adminStyles.adminLabelSection": "admin__adminStyles.adminLabelSection",
      "alignItems-kGNEyG": "xpqajaz",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "x1665zp3",
      "gridTemplateColumns-kumcoG": "xnu81ud",
      "marginBottom-k1K539": "xieb3on",
      "@media (max-width: 680px)_alignItems-kXLlor": "xiavmr3",
      "@media (max-width: 680px)_gap-kabub6": "xtgzqqb",
      "@media (max-width: 680px)_gridTemplateColumns-kmCKJZ": "x2s4wb2",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/admin.js:594"
    },
    adminLabelActions: {
      "admin__adminStyles.adminLabelActions": "admin__adminStyles.adminLabelActions",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "x883omv",
      "gridTemplateColumns-kumcoG": "xxfwaov",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/admin.js:606"
    },
    adminAccountControlsSeparated: {
      "admin__adminStyles.adminAccountControlsSeparated": "admin__adminStyles.adminAccountControlsSeparated",
      "paddingTop-kLKAdn": "x1cnzs8",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/admin.js:612"
    }
  };

  // components/my-agent-minimal-ui/stylex/shell.js
  var token15 = (name) => `var(--web-ui-${name})`;
  var ink15 = token15("color-text");
  var mutedInk15 = token15("color-text-muted");
  var paper15 = token15("color-surface-muted");
  var paperRaised15 = token15("color-surface");
  var paperMuted11 = token15("color-canvas");
  var surfaceSubtle6 = token15("color-surface-subtle");
  var rule14 = token15("color-border");
  var ruleStrong14 = token15("color-border-strong");
  var green15 = token15("color-accent");
  var greenHover3 = token15("color-accent-hover");
  var greenContrast9 = token15("color-accent-contrast");
  var greenWash12 = token15("color-accent-muted");
  var amber6 = token15("color-warning");
  var amberWash6 = token15("color-warning-muted");
  var red12 = token15("color-danger");
  var redWash9 = token15("color-danger-muted");
  var cloth5 = token15("color-surface-inverse");
  var inverseInk5 = token15("color-text-inverse");
  var overlay9 = token15("color-overlay");
  var blueInk6 = token15("color-info");
  var blueWash6 = token15("color-info-muted");
  var violetInk6 = token15("color-review");
  var violetWash6 = token15("color-review-muted");
  var sans12 = token15("font-family-sans");
  var display15 = token15("font-family-display");
  var mono12 = token15("font-family-mono");
  var typeMicro9 = token15("type-micro-size");
  var typeCaption12 = token15("type-caption-size");
  var typeLabel15 = token15("type-label-size");
  var typeBodySmall15 = token15("type-body-small-size");
  var typeHeadingSmall6 = token15("type-heading-small-size");
  var typeHeading9 = token15("type-heading-size");
  var radiusControl12 = token15("radius-control");
  var radiusPill11 = token15("radius-pill");
  var radiusCircle8 = token15("radius-circle");
  var elevationMenu9 = token15("elevation-menu");
  var elevationPanel3 = token15("elevation-panel");
  var elevationDialog6 = token15("elevation-dialog");
  var shellStyles3 = {
    appRoot: {
      "shell__shellStyles.appRoot": "shell__shellStyles.appRoot",
      "--minimal-chat-surface": "x4zdsc1",
      "--minimal-chat-surface-muted": "xyxc482",
      "--minimal-chat-surface-subtle": "xyh73x7",
      "--minimal-chat-surface-inverse": "xbadpoy",
      "--minimal-chat-text": "xsmkp7j",
      "--minimal-chat-text-muted": "xgxcejf",
      "--minimal-chat-text-inverse": "x7hsucs",
      "--minimal-chat-bg": "x7xfeqp",
      "--minimal-chat-fg": "x1mdxoxo",
      "--minimal-chat-muted": "xplesnp",
      "--minimal-chat-border": "x1yneq56",
      "--minimal-chat-border-strong": "x88jpy4",
      "--minimal-chat-soft": "x15c9vtb",
      "--minimal-chat-accent": "x4j2g84",
      "--minimal-chat-accent-hover": "x19e0mwu",
      "--minimal-chat-accent-contrast": "x1w8r33n",
      "--minimal-chat-accent-muted": "xg21se5",
      "--minimal-chat-danger": "x1v593nq",
      "--minimal-chat-danger-muted": "x1f08cp7",
      "--minimal-chat-success": "x1r4db5w",
      "--minimal-chat-success-muted": "x1knfe7h",
      "--minimal-chat-warning": "xpsapm2",
      "--minimal-chat-warning-muted": "xt3miw2",
      "--minimal-chat-info": "x187jswh",
      "--minimal-chat-info-muted": "x10gwghl",
      "--minimal-chat-review": "xsr1vqa",
      "--minimal-chat-review-muted": "xxej62x",
      "--minimal-chat-overlay": "x1titsyt",
      "--minimal-chat-elevation-menu": "x1iy0srg",
      "--minimal-chat-elevation-panel": "xasq6ns",
      "--minimal-chat-elevation-dialog": "x1mrsp6d",
      "backgroundColor-kWkggS": "x1ttc42c",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "x43irar",
      "height-kZKoxP": "xtdtrs8",
      "overflow-kVQacm": "xb3r6kr",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:46"
    },
    appRootEmbedded: {
      "shell__shellStyles.appRootEmbedded": "shell__shellStyles.appRootEmbedded",
      "height-kZKoxP": "x5yr21d",
      "minHeight-kAzted": "x2lwn1j",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:84"
    },
    frame: {
      "shell__shellStyles.frame": "shell__shellStyles.frame",
      "boxSizing-kB7OPa": "x9f619",
      "height-kZKoxP": "x5yr21d",
      "padding-kmVPX3": "x1717udv",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:88"
    },
    frameEmbedded: {
      "shell__shellStyles.frameEmbedded": "shell__shellStyles.frameEmbedded",
      "padding-kmVPX3": "x1717udv",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:93"
    },
    ledger: {
      "shell__shellStyles.ledger": "shell__shellStyles.ledger",
      "backgroundColor-kWkggS": "xq0kyp4",
      "borderStyle-ksu8eU": "xng3xce",
      "display-k1xSpc": "xrvj5dj",
      "gridTemplateColumns-kumcoG": "x27w4e9",
      "height-kZKoxP": "x5yr21d",
      "minHeight-kAzted": "x2lwn1j",
      "overflow-kVQacm": "xb3r6kr",
      "position-kVAEAm": "x1n2onr6",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:96"
    },
    railResizeHandle: {
      "shell__shellStyles.railResizeHandle": "shell__shellStyles.railResizeHandle",
      "backgroundColor-kWkggS": "xjbqb8w xfwnd69 x6p8pi0",
      "borderStyle-ksu8eU": "xng3xce",
      "bottom-krVfgx": "x1ey2m1c",
      "cursor-kkrTdU": "xicojor",
      "left-kbCHJM": "x12045pp",
      "marginLeft-koQZXg": "x11yfylt",
      "outline-kI3sdo": "xtyp3i9",
      "outlineOffset-kInvED": "x1g40iwv",
      "padding-kmVPX3": "x1717udv",
      "position-kVAEAm": "x10l6tqk",
      "top-k87sOh": "x13vifvy",
      "touchAction-kFalU9": "x5ve5x3",
      "width-kzqmXN": "x1wc42o8",
      "zIndex-kY2c9j": "xzkaem6",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:106"
    },
    threadIndex: {
      "shell__shellStyles.threadIndex": "shell__shellStyles.threadIndex",
      "backgroundColor-kWkggS": "x1ttc42c",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "minHeight-kAzted": "x2lwn1j",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:126"
    },
    accountNav: {
      "shell__shellStyles.accountNav": "shell__shellStyles.accountNav",
      "flex-kUk6DE": "x3psx0u",
      "padding-kmVPX3": "xbtf3qr",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:132"
    },
    accountNavDisclosure: {
      "shell__shellStyles.accountNavDisclosure": "shell__shellStyles.accountNavDisclosure",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "x3ieub6",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:136"
    },
    accountNavToggle: {
      "shell__shellStyles.accountNavToggle": "shell__shellStyles.accountNavToggle",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "xjbqb8w x1ylul73",
      "borderStyle-ksu8eU": "xng3xce",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "color-kMwMTN": "xo854b3",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x78zum5",
      "fontFamily-kMv6JI": "x43irar",
      "fontSize-kGuDYH": "x4z9k3i",
      "gap-kOIVth": "x883omv",
      "minHeight-kAzted": "x1ba4aug",
      "outline-kI3sdo": "xtyp3i9",
      "padding-kmVPX3": "x153ncpu",
      "textAlign-k9WMMc": "xdpxx8g",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:140"
    },
    accountNavItems: {
      "shell__shellStyles.accountNavItems": "shell__shellStyles.accountNavItems",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "x195vfkc",
      "paddingBottom-kGO01o": "xwib8y2",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:157"
    },
    accountNavLink: {
      "shell__shellStyles.accountNavLink": "shell__shellStyles.accountNavLink",
      "alignItems-kGNEyG": "x6s0dn4",
      "color-kMwMTN": "xzam3hi",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "x883omv",
      "gridTemplateColumns-kumcoG": "x1qpdrs7",
      "padding-kmVPX3": "x6yrr3s",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "backgroundColor-kWkggS": "x1ylul73",
      "outline-kI3sdo": "xtyp3i9",
      "fontSize-kGuDYH": "x4z9k3i",
      "textDecoration-kybGjl": "x1hl2dhg",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:162"
    },
    fieldLegend: {
      "shell__shellStyles.fieldLegend": "shell__shellStyles.fieldLegend",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "x43irar",
      "fontSize-kGuDYH": "x1cup61c",
      "fontWeight-k63SB2": "x1s688f",
      "marginBottom-k1K539": "xwoyzhm",
      "padding-kmVPX3": "x1717udv",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:175"
    },
    fieldHint: {
      "shell__shellStyles.fieldHint": "shell__shellStyles.fieldHint",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "x43irar",
      "fontSize-kGuDYH": "x18xktdw",
      "lineHeight-kLWn49": "xy07zmh",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:184"
    },
    effortField: {
      "shell__shellStyles.effortField": "shell__shellStyles.effortField",
      "borderStyle-ksu8eU": "xng3xce",
      "margin-kogj98": "x1ghz6dp",
      "minWidth-k7Eaqz": "xeuugli",
      "padding-kmVPX3": "x1717udv",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:190"
    },
    effortOptions: {
      "shell__shellStyles.effortOptions": "shell__shellStyles.effortOptions",
      "backgroundColor-kWkggS": "xq0kyp4",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "display-k1xSpc": "x78zum5",
      "flexWrap-kwnvtZ": "x1a02dak",
      "gap-kOIVth": "x1ed6fcf",
      "padding-kmVPX3": "x9ms5i6",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:196"
    },
    effortOption: {
      "shell__shellStyles.effortOption": "shell__shellStyles.effortOption",
      "flex-kUk6DE": "x5mp9sv",
      "whiteSpace-khDVqt": "xuxw1ft",
      "backgroundColor-kWkggS": "xjbqb8w x1xbp5r9",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "xng3xce",
      "color-kMwMTN": "xo854b3",
      "cursor-kkrTdU": "x1ypdohk",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "xyeytgb",
      "minHeight-kAzted": "x1rz828m",
      "outline-kI3sdo": "xtyp3i9",
      "outlineOffset-kInvED": "x1g40iwv",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:204"
    },
    effortOptionSelected: {
      "shell__shellStyles.effortOptionSelected": "shell__shellStyles.effortOptionSelected",
      "backgroundColor-kWkggS": "x1ahhr0g",
      "color-kMwMTN": "x4j61rs",
      "fontWeight-k63SB2": "x1xlr1w8",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:218"
    },
    iconButton: {
      "shell__shellStyles.iconButton": "shell__shellStyles.iconButton",
      "alignItems-kGNEyG": "x6s0dn4",
      "appearance-kysU6D": "xjyslct",
      "backgroundColor-kWkggS": "xjbqb8w x1ylul73",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "xng3xce",
      "color-kMwMTN": "xo854b3 x1f0c75h",
      "cursor-kkrTdU": "x1ypdohk x1s07b3s",
      "display-k1xSpc": "x3nfvp2",
      "height-kZKoxP": "x90ne7k",
      "justifyContent-kjj79g": "xl56j7k",
      "opacity-kSiTet": "x185tz0s",
      "outline-kI3sdo": "xfqlk9i",
      "outlineOffset-kInvED": "x1y3gkto",
      "padding-kmVPX3": "x1717udv",
      "width-kzqmXN": "x1691je0",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:223"
    },
    iconButtonHover: {
      "shell__shellStyles.iconButtonHover": "shell__shellStyles.iconButtonHover",
      "backgroundColor-kWkggS": "x1xbp5r9",
      "color-kMwMTN": "x1f0c75h",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:240"
    },
    workspace: {
      "shell__shellStyles.workspace": "shell__shellStyles.workspace",
      "display-k1xSpc": "xrvj5dj",
      "gridTemplateColumns-kumcoG": "x1mkdm3x",
      "minHeight-kAzted": "x2lwn1j",
      "minWidth-k7Eaqz": "xeuugli",
      "position-kVAEAm": "x1n2onr6",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:244"
    },
    workspaceDrawerOpen: {
      "shell__shellStyles.workspaceDrawerOpen": "shell__shellStyles.workspaceDrawerOpen",
      "gridTemplateColumns-kumcoG": "x871eh",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:251"
    },
    chatSheet: {
      "shell__shellStyles.chatSheet": "shell__shellStyles.chatSheet",
      "backgroundColor-kWkggS": "xbfg7vj",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "minHeight-kAzted": "x2lwn1j",
      "minWidth-k7Eaqz": "xeuugli",
      "overflow-kVQacm": "xb3r6kr",
      "position-kVAEAm": "x1n2onr6",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:254"
    },
    sheetMasthead: {
      "shell__shellStyles.sheetMasthead": "shell__shellStyles.sheetMasthead",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "justifyContent-kjj79g": "x1qughib",
      "minHeight-kAzted": "x8nclml",
      "padding-kmVPX3": "x1ypint1",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:263"
    },
    learningMastheadActions: {
      "shell__shellStyles.learningMastheadActions": "shell__shellStyles.learningMastheadActions",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "flex-kUk6DE": "x3psx0u",
      "gap-kOIVth": "x883omv",
      "marginLeft-koQZXg": "xcco8mr",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:270"
    },
    chatBody: {
      "shell__shellStyles.chatBody": "shell__shellStyles.chatBody",
      "display-k1xSpc": "x78zum5",
      "flex-kUk6DE": "x98rzlu",
      "flexDirection-kXwgrk": "xdt5ytf",
      "minHeight-kAzted": "x2lwn1j",
      "overflow-kVQacm": "xb3r6kr",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:277"
    },
    chatBodyLearningWaiting: {
      "shell__shellStyles.chatBodyLearningWaiting": "shell__shellStyles.chatBodyLearningWaiting",
      "overflow-kVQacm": "xb3r6kr",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:284"
    },
    chatBodyLearningCollapsed: {
      "shell__shellStyles.chatBodyLearningCollapsed": "shell__shellStyles.chatBodyLearningCollapsed",
      "overflow-kVQacm": "xb3r6kr",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:287"
    },
    runningStatus: {
      "shell__shellStyles.runningStatus": "shell__shellStyles.runningStatus",
      "backgroundColor-kWkggS": "xjbqb8w",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "x43irar",
      "fontSize-kGuDYH": "xyeytgb",
      "fontWeight-k63SB2": "xk50ysn",
      "padding-kmVPX3": "x328et1",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:290"
    },
    runningStatusWaiting: {
      "shell__shellStyles.runningStatusWaiting": "shell__shellStyles.runningStatusWaiting",
      "backgroundColor-kWkggS": "xzur3x9",
      "color-kMwMTN": "x15u823f",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:298"
    },
    conversation: {
      "shell__shellStyles.conversation": "shell__shellStyles.conversation",
      "display-k1xSpc": "x78zum5",
      "flex-kUk6DE": "x98rzlu",
      "flexDirection-kXwgrk": "xdt5ytf",
      "minHeight-kAzted": "x2lwn1j",
      "overflow-kVQacm": "xb3r6kr",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:302"
    },
    conversationLearningWaiting: {
      "shell__shellStyles.conversationLearningWaiting": "shell__shellStyles.conversationLearningWaiting",
      "flex-kUk6DE": "x1cqoux5",
      "maxHeight-kskxy": "x7ab17h",
      "minHeight-kAzted": "x1edz59j",
      "@media (max-width: 620px)_minHeight-kYIKP1": "xx9fb44",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:309"
    },
    conversationLearningCollapsed: {
      "shell__shellStyles.conversationLearningCollapsed": "shell__shellStyles.conversationLearningCollapsed",
      "flex-kUk6DE": "x1cqoux5",
      "maxHeight-kskxy": "x7ab17h",
      "minHeight-kAzted": "x2lwn1j",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:317"
    },
    learningQuestionDock: {
      "shell__shellStyles.learningQuestionDock": "shell__shellStyles.learningQuestionDock",
      "borderTopColor-kLZC3w": "xi060kq",
      "borderTopStyle-kPef9Z": "x13fuv20",
      "borderTopWidth-kEafiO": "x178xt8z",
      "flex-kUk6DE": "xkz0k9k",
      "maxHeight-kskxy": "xlgbqdg",
      "minHeight-kAzted": "x2lwn1j",
      "overscrollBehavior-kZeWKH": "xish69e",
      "overflowX-kXHlph": "x6ikm8r",
      "overflowY-kORKVm": "x1odjw0f",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:322"
    },
    learningQuestionDockCollapsed: {
      "shell__shellStyles.learningQuestionDockCollapsed": "shell__shellStyles.learningQuestionDockCollapsed",
      "flex-kUk6DE": "x1l1gtpp",
      "maxHeight-kskxy": "xkgu5aw",
      "minHeight-kAzted": "x7ywyr2",
      "overflow-kVQacm": "xb3r6kr",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:333"
    },
    detailsDrawer: {
      "shell__shellStyles.detailsDrawer": "shell__shellStyles.detailsDrawer",
      "backgroundColor-kWkggS": "xq0kyp4",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "minHeight-kAzted": "x2lwn1j",
      "overflow-kVQacm": "xb3r6kr",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:339"
    },
    mobileAppRoot: {
      "shell__shellStyles.mobileAppRoot": "shell__shellStyles.mobileAppRoot",
      "backgroundColor-kWkggS": "x1ttc42c",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "x43irar",
      "height-kZKoxP": "xtdtrs8",
      "minHeight-kAzted": "x1ov3xa9",
      "overflow-kVQacm": "xb3r6kr",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:346"
    },
    mobileAppRootEmbedded: {
      "shell__shellStyles.mobileAppRootEmbedded": "shell__shellStyles.mobileAppRootEmbedded",
      "height-kZKoxP": "x5yr21d",
      "minHeight-kAzted": "x2lwn1j",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:354"
    },
    mobileMain: {
      "shell__shellStyles.mobileMain": "shell__shellStyles.mobileMain",
      "height-kZKoxP": "x5yr21d",
      "minHeight-kAzted": "x2lwn1j",
      "overflowY-kORKVm": "x1odjw0f",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:358"
    },
    mobileListPage: {
      "shell__shellStyles.mobileListPage": "shell__shellStyles.mobileListPage",
      "boxSizing-kB7OPa": "x9f619",
      "minHeight-kAzted": "x1us19tq",
      "padding-kmVPX3": "x1w5jbol",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:363"
    },
    mobileKicker: {
      "shell__shellStyles.mobileKicker": "shell__shellStyles.mobileKicker",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "fontWeight-k63SB2": "xuv8nkb",
      "letterSpacing-kb6lSQ": "x1labic3",
      "textTransform-kP9fke": "xtvhhri",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:368"
    },
    mobileChat: {
      "shell__shellStyles.mobileChat": "shell__shellStyles.mobileChat",
      "backgroundColor-kWkggS": "xbfg7vj",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "height-kZKoxP": "x5yr21d",
      "minHeight-kAzted": "x2lwn1j",
      "overflow-kVQacm": "xb3r6kr",
      "position-kVAEAm": "x1n2onr6",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:376"
    },
    mobileTopbar: {
      "shell__shellStyles.mobileTopbar": "shell__shellStyles.mobileTopbar",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "xq0kyp4",
      "display-k1xSpc": "x78zum5",
      "flex-kUk6DE": "x3psx0u",
      "gap-kOIVth": "xmmi0ta",
      "padding-kmVPX3": "xff4jc2",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:385"
    },
    mobileIconButton: {
      "shell__shellStyles.mobileIconButton": "shell__shellStyles.mobileIconButton",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "xjbqb8w xfyv0b1",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "xng3xce",
      "color-kMwMTN": "xzam3hi",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x3nfvp2",
      "flex-kUk6DE": "x3psx0u",
      "height-kZKoxP": "x90ne7k",
      "justifyContent-kjj79g": "xl56j7k",
      "opacity-kSiTet": "x1t5pwa4",
      "padding-kmVPX3": "x1717udv",
      "width-kzqmXN": "x1691je0",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:393"
    },
    mobileTopbarTitle: {
      "shell__shellStyles.mobileTopbarTitle": "shell__shellStyles.mobileTopbarTitle",
      "flex-kUk6DE": "x98rzlu",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:408"
    },
    mobileTopbarHeading: {
      "shell__shellStyles.mobileTopbarHeading": "shell__shellStyles.mobileTopbarHeading",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "x1g2vprg",
      "fontWeight-k63SB2": "x1s688f",
      "margin-kogj98": "x1cpde12",
      "overflow-kVQacm": "xb3r6kr",
      "textOverflow-kg5iWk": "xlyipyv",
      "whiteSpace-khDVqt": "xuxw1ft",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:412"
    },
    mobileChatBody: {
      "shell__shellStyles.mobileChatBody": "shell__shellStyles.mobileChatBody",
      "display-k1xSpc": "x78zum5",
      "flex-kUk6DE": "x98rzlu",
      "flexDirection-kXwgrk": "xdt5ytf",
      "minHeight-kAzted": "x2lwn1j",
      "overflow-kVQacm": "xb3r6kr",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:422"
    },
    mobileConversation: {
      "shell__shellStyles.mobileConversation": "shell__shellStyles.mobileConversation",
      "display-k1xSpc": "x78zum5",
      "flex-kUk6DE": "x98rzlu",
      "flexDirection-kXwgrk": "xdt5ytf",
      "minHeight-kAzted": "x2lwn1j",
      "overflow-kVQacm": "xb3r6kr",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:429"
    },
    mobileComposer: {
      "shell__shellStyles.mobileComposer": "shell__shellStyles.mobileComposer",
      "flex-kUk6DE": "x3psx0u",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:436"
    },
    mobileDetailsLayer: {
      "shell__shellStyles.mobileDetailsLayer": "shell__shellStyles.mobileDetailsLayer",
      "inset-kpwlN0": "x10a8y8t",
      "position-kVAEAm": "xixxii4",
      "zIndex-kY2c9j": "x1i7x82i",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:439"
    },
    mobileDetailsBackdrop: {
      "shell__shellStyles.mobileDetailsBackdrop": "shell__shellStyles.mobileDetailsBackdrop",
      "backgroundColor-kWkggS": "x1ixf6sa",
      "borderStyle-ksu8eU": "xng3xce",
      "cursor-kkrTdU": "x1ypdohk",
      "inset-kpwlN0": "x10a8y8t",
      "position-kVAEAm": "x10l6tqk",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:444"
    },
    mobileDetailsDrawer: {
      "shell__shellStyles.mobileDetailsDrawer": "shell__shellStyles.mobileDetailsDrawer",
      "backgroundColor-kWkggS": "xq0kyp4",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "inset-kpwlN0": "x6212ri",
      "maxWidth-ks0D6T": "x193iq5w",
      "overflow-kVQacm": "xb3r6kr",
      "position-kVAEAm": "x10l6tqk",
      "width-kzqmXN": "x1x1bxnm",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:451"
    },
    mobileDetailsHeader: {
      "shell__shellStyles.mobileDetailsHeader": "shell__shellStyles.mobileDetailsHeader",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x1v2ro7d",
      "justifyContent-kjj79g": "x13a6bvl",
      "padding-kmVPX3": "x1dqiyqe",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:461"
    },
    mobileDetailsBody: {
      "shell__shellStyles.mobileDetailsBody": "shell__shellStyles.mobileDetailsBody",
      "flex-kUk6DE": "x98rzlu",
      "minHeight-kAzted": "x2lwn1j",
      "overflowY-kORKVm": "x1odjw0f",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:468"
    },
    drawerHeader: {
      "shell__shellStyles.drawerHeader": "shell__shellStyles.drawerHeader",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "justifyContent-kjj79g": "x13a6bvl",
      "padding-kmVPX3": "x100uz4",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:473"
    },
    drawerBody: {
      "shell__shellStyles.drawerBody": "shell__shellStyles.drawerBody",
      "flex-kUk6DE": "x98rzlu",
      "minHeight-kAzted": "x2lwn1j",
      "overflow-kVQacm": "xb3r6kr",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:479"
    },
    detailsPanel: {
      "shell__shellStyles.detailsPanel": "shell__shellStyles.detailsPanel",
      "backgroundColor-kWkggS": "xq0kyp4",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "height-kZKoxP": "x5yr21d",
      "minHeight-kAzted": "x2lwn1j",
      "overflow-kVQacm": "xb3r6kr",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:484"
    },
    detailsContent: {
      "shell__shellStyles.detailsContent": "shell__shellStyles.detailsContent",
      "display-k1xSpc": "x78zum5",
      "flex-kUk6DE": "x98rzlu",
      "flexDirection-kXwgrk": "xdt5ytf",
      "minHeight-kAzted": "x2lwn1j",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:492"
    },
    detailBody: {
      "shell__shellStyles.detailBody": "shell__shellStyles.detailBody",
      "flex-kUk6DE": "x98rzlu",
      "minHeight-kAzted": "x2lwn1j",
      "overflowY-kORKVm": "x1odjw0f",
      "padding-kmVPX3": "x1ifpib",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:498"
    },
    detailSection: {
      "shell__shellStyles.detailSection": "shell__shellStyles.detailSection",
      "marginBottom-k1K539": "x1hq5gj4",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:504"
    },
    detailSectionHeader: {
      "shell__shellStyles.detailSectionHeader": "shell__shellStyles.detailSectionHeader",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "xgpeb6w",
      "fontWeight-k63SB2": "x1s688f",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:507"
    },
    detailSectionBody: {
      "shell__shellStyles.detailSectionBody": "shell__shellStyles.detailSectionBody",
      "paddingTop-kLKAdn": "x1y1aw1k",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:513"
    },
    detailInlineList: {
      "shell__shellStyles.detailInlineList": "shell__shellStyles.detailInlineList",
      "color-kMwMTN": "xo854b3",
      "display-k1xSpc": "x78zum5",
      "flexWrap-kwnvtZ": "x1a02dak",
      "fontSize-kGuDYH": "xyeytgb",
      "gap-kOIVth": "xjo5v5k",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:516"
    },
    detailStack: {
      "shell__shellStyles.detailStack": "shell__shellStyles.detailStack",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "x167g77z",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:523"
    },
    detailForm: {
      "shell__shellStyles.detailForm": "shell__shellStyles.detailForm",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "x167g77z",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:528"
    },
    detailPath: {
      "shell__shellStyles.detailPath": "shell__shellStyles.detailPath",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "lineHeight-kLWn49": "xfrs9s4",
      "overflowWrap-kHjlTd": "xj0a0fe",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:533"
    },
    detailCollapsible: {
      "shell__shellStyles.detailCollapsible": "shell__shellStyles.detailCollapsible",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:542"
    },
    detailCollapsibleTrigger: {
      "shell__shellStyles.detailCollapsibleTrigger": "shell__shellStyles.detailCollapsibleTrigger",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "xjbqb8w xfyv0b1",
      "borderStyle-ksu8eU": "xng3xce",
      "color-kMwMTN": "xzam3hi",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x78zum5",
      "fontFamily-kMv6JI": "x43irar",
      "fontSize-kGuDYH": "x1cup61c",
      "fontWeight-k63SB2": "x1s688f",
      "gap-kOIVth": "x167g77z",
      "minHeight-kAzted": "xu97haq",
      "outline-kI3sdo": "xtyp3i9",
      "outlineOffset-kInvED": "x1bqaal",
      "padding-kmVPX3": "x10j55lm",
      "textAlign-k9WMMc": "xdpxx8g",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:545"
    },
    detailCollapsiblePanel: {
      "shell__shellStyles.detailCollapsiblePanel": "shell__shellStyles.detailCollapsiblePanel",
      "paddingLeft-kE3dHu": "x5tiur9",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:563"
    },
    detailRowDisclosure: {
      "shell__shellStyles.detailRowDisclosure": "shell__shellStyles.detailRowDisclosure",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:568"
    },
    detailRowTrigger: {
      "shell__shellStyles.detailRowTrigger": "shell__shellStyles.detailRowTrigger",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "xjbqb8w xfyv0b1",
      "borderStyle-ksu8eU": "xng3xce",
      "color-kMwMTN": "xzam3hi",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x78zum5",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "fontWeight-k63SB2": "xo1l8bm",
      "gap-kOIVth": "x1j9xkj6",
      "outline-kI3sdo": "xtyp3i9",
      "outlineOffset-kInvED": "x1bqaal",
      "padding-kmVPX3": "xokocfn",
      "textAlign-k9WMMc": "xdpxx8g",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:571"
    },
    detailRowPanel: {
      "shell__shellStyles.detailRowPanel": "shell__shellStyles.detailRowPanel",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "xyeytgb",
      "lineHeight-kLWn49": "x1evy7pa",
      "overflowWrap-kHjlTd": "xj0a0fe",
      "padding-kmVPX3": "xtspeb",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:588"
    },
    detailMeta: {
      "shell__shellStyles.detailMeta": "shell__shellStyles.detailMeta",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "lineHeight-kLWn49": "x1evy7pa",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:595"
    },
    detailEmpty: {
      "shell__shellStyles.detailEmpty": "shell__shellStyles.detailEmpty",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "x1cup61c",
      "lineHeight-kLWn49": "x1evy7pa",
      "padding-kmVPX3": "xztvwtv",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:601"
    },
    detailMeter: {
      "shell__shellStyles.detailMeter": "shell__shellStyles.detailMeter",
      "padding-kmVPX3": "xlzad01",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:608"
    },
    detailMeterContent: {
      "shell__shellStyles.detailMeterContent": "shell__shellStyles.detailMeterContent",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "x1j9xkj6",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:611"
    },
    detailMeterLabel: {
      "shell__shellStyles.detailMeterLabel": "shell__shellStyles.detailMeterLabel",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "lineHeight-kLWn49": "x37zpob",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:616"
    },
    detailMeterTrack: {
      "shell__shellStyles.detailMeterTrack": "shell__shellStyles.detailMeterTrack",
      "backgroundColor-kWkggS": "x1ttc42c",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderRadius-kaIpWk": "x1nj7uno",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "height-kZKoxP": "xols6we",
      "overflow-kVQacm": "xb3r6kr",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:622"
    },
    detailMeterFill: {
      "shell__shellStyles.detailMeterFill": "shell__shellStyles.detailMeterFill",
      "height-kZKoxP": "x5yr21d",
      "minWidth-k7Eaqz": "xgc0pbm",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:631"
    },
    detailCode: {
      "shell__shellStyles.detailCode": "shell__shellStyles.detailCode",
      "backgroundColor-kWkggS": "x1ttc42c",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "xyeytgb",
      "lineHeight-kLWn49": "x1evy7pa",
      "margin-kogj98": "x1ghz6dp",
      "maxHeight-kskxy": "x9v6m0g",
      "overflowY-kORKVm": "x1odjw0f",
      "padding-kmVPX3": "xskserf",
      "whiteSpace-khDVqt": "x126k92a",
      "wordBreak-kTgw9": "x13faqbe",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:635"
    },
    modalOverlay: {
      "shell__shellStyles.modalOverlay": "shell__shellStyles.modalOverlay",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "x1ixf6sa",
      "display-k1xSpc": "x78zum5",
      "inset-kpwlN0": "x10a8y8t",
      "justifyContent-kjj79g": "xl56j7k",
      "padding-kmVPX3": "xggk2y7",
      "position-kVAEAm": "xixxii4",
      "zIndex-kY2c9j": "x1478y4x",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:651"
    },
    modal: {
      "shell__shellStyles.modal": "shell__shellStyles.modal",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "xng3xce",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "maxHeight-kskxy": "xy2oaap",
      "overflow-kVQacm": "xb3r6kr",
      "width-kzqmXN": "x1cy49o3",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:661"
    },
    modalHeader: {
      "shell__shellStyles.modalHeader": "shell__shellStyles.modalHeader",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "justifyContent-kjj79g": "x1qughib",
      "padding-kmVPX3": "xwown0",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:671"
    },
    modalTitle: {
      "shell__shellStyles.modalTitle": "shell__shellStyles.modalTitle",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "xypbdpq",
      "margin-kogj98": "x1ghz6dp",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:677"
    },
    modalBody: {
      "shell__shellStyles.modalBody": "shell__shellStyles.modalBody",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "x1aut5rd",
      "minHeight-kAzted": "x2lwn1j",
      "overflowY-kORKVm": "x1odjw0f",
      "padding-kmVPX3": "xcaa3tu",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:682"
    },
    modalFooter: {
      "shell__shellStyles.modalFooter": "shell__shellStyles.modalFooter",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x167g77z",
      "justifyContent-kjj79g": "x13a6bvl",
      "padding-kmVPX3": "x140b5qe",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:690"
    },
    label: {
      "shell__shellStyles.label": "shell__shellStyles.label",
      "color-kMwMTN": "xo854b3",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "fontFamily-kMv6JI": "x43irar",
      "fontSize-kGuDYH": "xyeytgb",
      "fontWeight-k63SB2": "xo1l8bm",
      "gap-kOIVth": "x17d4w8g",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:697"
    },
    linkButton: {
      "shell__shellStyles.linkButton": "shell__shellStyles.linkButton",
      "backgroundColor-kWkggS": "xjbqb8w",
      "borderStyle-ksu8eU": "xng3xce",
      "color-kMwMTN": "x4j61rs",
      "cursor-kkrTdU": "x1ypdohk",
      "fontFamily-kMv6JI": "xjb2p0i",
      "fontSize-kGuDYH": "x1cup61c",
      "padding-kmVPX3": "x1717udv",
      "textAlign-k9WMMc": "xdpxx8g",
      "textDecoration-kybGjl": "x1bvjpef",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:706"
    },
    fieldHeaderRow: {
      "shell__shellStyles.fieldHeaderRow": "shell__shellStyles.fieldHeaderRow",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x167g77z",
      "justifyContent-kjj79g": "x1qughib",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:717"
    },
    fieldHeaderAction: {
      "shell__shellStyles.fieldHeaderAction": "shell__shellStyles.fieldHeaderAction",
      "alignItems-kGNEyG": "x6s0dn4",
      "appearance-kysU6D": "xjyslct",
      "backgroundColor-kWkggS": "xjbqb8w x1ylul73",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "xng3xce",
      "color-kMwMTN": "xzam3hi xncbdvr",
      "cursor-kkrTdU": "x1ypdohk x1s07b3s",
      "display-k1xSpc": "x3nfvp2",
      "flexShrink-kmuXW": "x2lah0s",
      "fontFamily-kMv6JI": "x43irar",
      "fontSize-kGuDYH": "xyeytgb",
      "fontWeight-k63SB2": "xk50ysn",
      "gap-kOIVth": "x1jnr06f",
      "lineHeight-kLWn49": "x1u7k74",
      "margin-kogj98": "x1acv0fa",
      "outline-kI3sdo": "xtyp3i9",
      "outlineOffset-kInvED": "x1y3gkto",
      "padding-kmVPX3": "x1dumkz1",
      "whiteSpace-khDVqt": "xuxw1ft",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:724"
    },
    folderEmptyState: {
      "shell__shellStyles.folderEmptyState": "shell__shellStyles.folderEmptyState",
      "alignItems-kGNEyG": "x1cy8zhl",
      "backgroundColor-kWkggS": "xq0kyp4",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "x883omv",
      "padding-kmVPX3": "x6yrr3s",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:745"
    },
    folderEmptyCopy: {
      "shell__shellStyles.folderEmptyCopy": "shell__shellStyles.folderEmptyCopy",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "x43irar",
      "fontSize-kGuDYH": "x1cup61c",
      "lineHeight-kLWn49": "xfrs9s4",
      "margin-kogj98": "x1ghz6dp",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:754"
    },
    detailRefreshStatus: {
      "shell__shellStyles.detailRefreshStatus": "shell__shellStyles.detailRefreshStatus",
      "backgroundColor-kWkggS": "xdhltx3",
      "borderBottomColor-kL6WhQ": "xxgfo9o",
      "borderBottomStyle-kfdmCh": "x1q0q8m5",
      "borderBottomWidth-kt9PQ7": "xso031l",
      "color-kMwMTN": "x7xlkyz",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "padding-kmVPX3": "xhrpmxf",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:761"
    },
    detailLoadError: {
      "shell__shellStyles.detailLoadError": "shell__shellStyles.detailLoadError",
      "alignItems-kGNEyG": "x1cy8zhl",
      "color-kMwMTN": "xo854b3",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "fontSize-kGuDYH": "x1cup61c",
      "gap-kOIVth": "x883omv",
      "lineHeight-kLWn49": "x1evy7pa",
      "padding-kmVPX3": "x5rnbve",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:771"
    },
    detailSkeleton: {
      "shell__shellStyles.detailSkeleton": "shell__shellStyles.detailSkeleton",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "x883omv",
      "overflow-kVQacm": "xb3r6kr",
      "padding-kmVPX3": "xc7ga6q",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:781"
    },
    detailSkeletonSection: {
      "shell__shellStyles.detailSkeletonSection": "shell__shellStyles.detailSkeletonSection",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "xmmi0ta",
      "padding-kmVPX3": "x7z7khe",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:788"
    },
    detailSkeletonLabel: {
      "shell__shellStyles.detailSkeletonLabel": "shell__shellStyles.detailSkeletonLabel",
      "backgroundColor-kWkggS": "x2g18bg",
      "borderRadius-kaIpWk": "xnazypp",
      "height-kZKoxP": "xdk7pt",
      "marginBottom-k1K539": "xahult9",
      "opacity-kSiTet": "x1ks1olk",
      "width-kzqmXN": "x1iy3nof",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:799"
    },
    detailSkeletonLine: {
      "shell__shellStyles.detailSkeletonLine": "shell__shellStyles.detailSkeletonLine",
      "backgroundColor-kWkggS": "x1ttc42c",
      "borderRadius-kaIpWk": "xnazypp",
      "height-kZKoxP": "x1kpxq89",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:807"
    },
    detailStatistics: {
      "shell__shellStyles.detailStatistics": "shell__shellStyles.detailStatistics",
      "marginBlock-kqGvvJ": "xjvwokm",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:812"
    },
    detailStatisticRow: {
      "shell__shellStyles.detailStatisticRow": "shell__shellStyles.detailStatisticRow",
      "alignItems-kGNEyG": "x1pha0wt",
      "color-kMwMTN": "xo854b3",
      "columnGap-k1C7PZ": "x1amjocr",
      "display-k1xSpc": "xrvj5dj",
      "fontSize-kGuDYH": "xyeytgb",
      "gridTemplateColumns-kumcoG": "xju1xpo",
      "paddingBlock-k8WAf4": "xifx94n",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:815"
    },
    detailStatisticValue: {
      "shell__shellStyles.detailStatisticValue": "shell__shellStyles.detailStatisticValue",
      "color-kMwMTN": "xzam3hi",
      "fontVariantNumeric-kcqcaj": "xss6m8b",
      "fontWeight-k63SB2": "x19s9jnd",
      "marginInlineStart-keTefX": "x1lziwak",
      "textAlign-k9WMMc": "xp4054r",
      $$css: "my-agent:components/my-agent-minimal-ui/stylex/shell.js:824"
    }
  };

  // bases/my-agent-web/stylex/base.js
  var token16 = (name) => `var(--web-ui-${name})`;
  var ink16 = token16("color-text");
  var mutedInk16 = token16("color-text-muted");
  var paper16 = token16("color-surface-muted");
  var paperRaised16 = token16("color-surface");
  var paperMuted12 = token16("color-canvas");
  var rule15 = token16("color-border");
  var ruleStrong15 = token16("color-border-strong");
  var green16 = token16("color-accent");
  var greenHover4 = token16("color-accent-hover");
  var greenContrast10 = token16("color-accent-contrast");
  var greenWash13 = token16("color-accent-muted");
  var successWash4 = token16("color-success-muted");
  var amber7 = token16("color-warning");
  var amberWash7 = token16("color-warning-muted");
  var red13 = token16("color-danger");
  var redWash10 = token16("color-danger-muted");
  var cloth6 = token16("color-surface-inverse");
  var clothDark3 = token16("color-surface-inverse-strong");
  var inverseInk6 = token16("color-text-inverse");
  var inverseMutedInk3 = token16("color-text-inverse-muted");
  var inverseRule3 = token16("color-border-inverse");
  var overlay10 = token16("color-overlay");
  var overlayStrong = token16("color-overlay-strong");
  var blueInk7 = token16("color-info");
  var blueWash7 = token16("color-info-muted");
  var violetInk7 = token16("color-review");
  var violetWash7 = token16("color-review-muted");
  var sans13 = token16("font-family-sans");
  var display16 = token16("font-family-display");
  var mono13 = token16("font-family-mono");
  var typeMicro10 = token16("type-micro-size");
  var typeCaption13 = token16("type-caption-size");
  var typeLabel16 = token16("type-label-size");
  var typeBodySmall16 = token16("type-body-small-size");
  var typeBody7 = token16("type-body-size");
  var typeBodyLarge4 = token16("type-body-large-size");
  var typeHeadingSmall7 = token16("type-heading-small-size");
  var typeHeading10 = token16("type-heading-size");
  var radiusControl13 = token16("radius-control");
  var radiusPanel4 = token16("radius-panel");
  var radiusDialog7 = token16("radius-dialog");
  var radiusPill12 = token16("radius-pill");
  var radiusCircle9 = token16("radius-circle");
  var elevationMenu10 = token16("elevation-menu");
  var elevationPanel4 = token16("elevation-panel");
  var elevationDialog7 = token16("elevation-dialog");
  var elevationFocus = token16("elevation-focus");
  var motionFast7 = token16("motion-fast");
  var workbenchDividerWidth5 = token16("space-workbench-divider-width");
  var workbenchDividerLine5 = token16("style-workbench-divider-line");
  var workbenchSelectionEdge6 = token16("space-workbench-selection-edge");
  var styles4 = {
    frame: {
      "base__styles.frame": "base__styles.frame",
      "boxSizing-kB7OPa": "x9f619",
      "height-kZKoxP": "x5yr21d",
      "padding-kmVPX3": "x1dypa6k",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:79"
    },
    ledger: {
      "base__styles.ledger": "base__styles.ledger",
      "backgroundColor-kWkggS": "xq0kyp4",
      "borderColor-kVAM5u": "x1yi43by",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "display-k1xSpc": "xrvj5dj",
      "gridTemplateColumns-kumcoG": "x27w4e9",
      "height-kZKoxP": "x5yr21d",
      "minHeight-kAzted": "x2lwn1j",
      "overflow-kVQacm": "xb3r6kr",
      "position-kVAEAm": "x1n2onr6",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:84"
    },
    accountPage: {
      "base__styles.accountPage": "base__styles.accountPage",
      "backgroundColor-kWkggS": "x1ttc42c",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "x43irar",
      "minHeight-kAzted": "x1ov3xa9",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:96"
    },
    accountMasthead: {
      "base__styles.accountMasthead": "base__styles.accountMasthead",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "x1e6nu8z",
      "borderBottomColor-kL6WhQ": "x262o2k",
      "borderBottomStyle-kfdmCh": "x1q0q8m5",
      "borderBottomWidth-kt9PQ7": "xso031l",
      "color-kMwMTN": "x1hwsu2i",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "x1c1vhfx",
      "gridTemplateColumns-kumcoG": "xfu4s1e",
      "minHeight-kAzted": "xt55aet",
      "padding-kmVPX3": "xxsrz4m",
      "@media (max-width: 680px)_gap-kabub6": "xz2f5js",
      "@media (max-width: 680px)_gridTemplateColumns-kmCKJZ": "x12d4l24",
      "@media (max-width: 680px)_padding-kHPQXn": "x1wxyd7s",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:102"
    },
    accountBrand: {
      "base__styles.accountBrand": "base__styles.accountBrand",
      "alignItems-kGNEyG": "x1pha0wt",
      "color-kMwMTN": "x1heor9g",
      "display-k1xSpc": "x78zum5",
      "fontFamily-kMv6JI": "xt26sga",
      "gap-kOIVth": "x1j9xkj6",
      "textDecoration-kybGjl": "x1hl2dhg",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:120"
    },
    accountStatusMark: {
      "base__styles.accountStatusMark": "base__styles.accountStatusMark",
      "borderColor-kVAM5u": "x85o8vo",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "x1heor9g",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "fontWeight-k63SB2": "x1xlr1w8",
      "letterSpacing-kb6lSQ": "x9pfba7",
      "padding-kmVPX3": "x8lhhth",
      "textTransform-kP9fke": "xtvhhri",
      "@media (max-width: 680px)_display-kt7eWV": "x1mspsdk",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:128"
    },
    accountBackLink: {
      "base__styles.accountBackLink": "base__styles.accountBackLink",
      "alignItems-kGNEyG": "x6s0dn4",
      "color-kMwMTN": "x1heor9g",
      "display-k1xSpc": "x78zum5",
      "fontSize-kGuDYH": "xyeytgb",
      "gap-kOIVth": "x17d4w8g",
      "justifySelf-kFhvOy": "x1qab1bc",
      "textDecoration-kybGjl": "x1hl2dhg",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:142"
    },
    accountCanvas: {
      "base__styles.accountCanvas": "base__styles.accountCanvas",
      "boxSizing-kB7OPa": "x9f619",
      "display-k1xSpc": "x78zum5",
      "justifyContent-kjj79g": "xl56j7k",
      "minHeight-kAzted": "x1fzvg6p",
      "padding-kmVPX3": "x1rqijio",
      "@media (max-width: 680px)_padding-kHPQXn": "x1a9o904",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:151"
    },
    accountLedger: {
      "base__styles.accountLedger": "base__styles.accountLedger",
      "alignSelf-kSGwAc": "xqcrz7y",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x1yi43by",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "boxSizing-kB7OPa": "x9f619",
      "maxWidth-ks0D6T": "xapjn7j",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:159"
    },
    accountHeading: {
      "base__styles.accountHeading": "base__styles.accountHeading",
      "borderBottomColor-kL6WhQ": "xu964pa",
      "borderBottomStyle-kfdmCh": "xxdu08m",
      "borderBottomWidth-kt9PQ7": "x2x41l1",
      "padding-kmVPX3": "x162fzfw",
      "@media (max-width: 680px)_padding-kHPQXn": "x1sjyxqk",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:169"
    },
    providersHeading: {
      "base__styles.providersHeading": "base__styles.providersHeading",
      "alignItems-kGNEyG": "xuk3077",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x1665zp3",
      "justifyContent-kjj79g": "x1qughib",
      "@media (max-width: 560px)_alignItems-kBGVVP": "xpgjd4n",
      "@media (max-width: 560px)_flexDirection-k7RFa4": "x1oouwu2",
      "@media (max-width: 560px)_gap-kzuudu": "xy5otgm",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:176"
    },
    providersWorkspace: {
      "base__styles.providersWorkspace": "base__styles.providersWorkspace",
      "display-k1xSpc": "xrvj5dj",
      "gridTemplateColumns-kumcoG": "x164b3mw",
      "minHeight-kAzted": "xf0wgct",
      "@media (max-width: 680px)_gridTemplateColumns-kmCKJZ": "x2s4wb2",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:187"
    },
    providersList: {
      "base__styles.providersList": "base__styles.providersList",
      "backgroundColor-kWkggS": "xq0kyp4",
      "borderRightColor-k26BEO": "x1sft1f",
      "borderRightStyle-kSWEuD": "x32b0ac",
      "borderRightWidth-kWqL5O": "xs1s249",
      "minWidth-k7Eaqz": "xeuugli",
      "padding-kmVPX3": "x1b4vry6",
      "@media (max-width: 680px)_borderBottomColor-kllGI9": "x1ncseg2",
      "@media (max-width: 680px)_borderBottomStyle-kRMygu": "x1wk2won",
      "@media (max-width: 680px)_borderBottomWidth-kvhZYZ": "xw54z87",
      "@media (max-width: 680px)_borderRightWidth-kSOxNY": "xubsje1",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:195"
    },
    providerNavRow: {
      "base__styles.providerNavRow": "base__styles.providerNavRow",
      "alignItems-kGNEyG": "x6s0dn4",
      "appearance-kysU6D": "xjyslct",
      "backgroundColor-kWkggS": "xjbqb8w xfyv0b1",
      "borderBottomColor-kL6WhQ": "x1ws6nkb",
      "borderBottomStyle-kfdmCh": "x1q0q8m5",
      "borderBottomWidth-kt9PQ7": "xso031l",
      "borderLeftWidth-kZ1KPB": "xyj58a3",
      "borderRightWidth-kWqL5O": "xgfja2r",
      "borderTopWidth-kEafiO": "x972fbf",
      "color-kMwMTN": "xzam3hi",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "x883omv",
      "gridTemplateColumns-kumcoG": "xhmi0zq",
      "outline-kI3sdo": "xtyp3i9",
      "outlineOffset-kInvED": "xhfxdjs",
      "padding-kmVPX3": "x1o2bzib",
      "textAlign-k9WMMc": "xdpxx8g",
      "width-kzqmXN": "xh8yej3",
      "@media (max-width: 680px)_padding-kHPQXn": "x1ox9s24",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:209"
    },
    providerNavRowSelected: {
      "base__styles.providerNavRowSelected": "base__styles.providerNavRowSelected",
      "backgroundColor-kWkggS": "x1ahhr0g",
      "color-kMwMTN": "x4j61rs",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:233"
    },
    providerNavMark: {
      "base__styles.providerNavMark": "base__styles.providerNavMark",
      "alignItems-kGNEyG": "x6s0dn4",
      "borderColor-kVAM5u": "x1yi43by",
      "borderRadius-kaIpWk": "x1rlkpou",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "display-k1xSpc": "x78zum5",
      "height-kZKoxP": "xd7y6wv",
      "justifyContent-kjj79g": "xl56j7k",
      "width-kzqmXN": "x23j0i4",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:237"
    },
    providerNavCopy: {
      "base__styles.providerNavCopy": "base__styles.providerNavCopy",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "fontSize-kGuDYH": "xyeytgb",
      "gap-kOIVth": "x1ed6fcf",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:248"
    },
    customProviderNavAction: {
      "base__styles.customProviderNavAction": "base__styles.customProviderNavAction",
      "padding-kmVPX3": "x1y8n7wo",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:255"
    },
    customProviderDetailScroll: {
      "base__styles.customProviderDetailScroll": "base__styles.customProviderDetailScroll",
      "maxHeight-kskxy": "x1hbej1z",
      "overflowY-kORKVm": "x1odjw0f",
      "@media (max-width: 680px)_maxHeight-kLOzCI": "x1vtiqou",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:258"
    },
    customProviderDetail: {
      "base__styles.customProviderDetail": "base__styles.customProviderDetail",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "x1665zp3",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:263"
    },
    customProviderHeader: {
      "base__styles.customProviderHeader": "base__styles.customProviderHeader",
      "alignItems-kGNEyG": "x1cy8zhl",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x1c1vhfx",
      "justifyContent-kjj79g": "x1qughib",
      "@media (max-width: 560px)_flexDirection-k7RFa4": "x1oouwu2",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:267"
    },
    customProviderTitle: {
      "base__styles.customProviderTitle": "base__styles.customProviderTitle",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "x1pvqxga",
      "fontWeight-k63SB2": "x1s688f",
      "margin-kogj98": "x1m83di8",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:274"
    },
    customProviderSubtitle: {
      "base__styles.customProviderSubtitle": "base__styles.customProviderSubtitle",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "xosj86m",
      "fontWeight-k63SB2": "x1s688f",
      "margin-kogj98": "x1ghz6dp",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:280"
    },
    customProviderUrl: {
      "base__styles.customProviderUrl": "base__styles.customProviderUrl",
      "color-kMwMTN": "xo854b3",
      "display-k1xSpc": "x1lliihq",
      "fontSize-kGuDYH": "x18xktdw",
      "overflowWrap-kHjlTd": "xj0a0fe",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:286"
    },
    customProviderModels: {
      "base__styles.customProviderModels": "base__styles.customProviderModels",
      "borderTopColor-kLZC3w": "xi060kq",
      "borderTopStyle-kPef9Z": "x13fuv20",
      "borderTopWidth-kEafiO": "x178xt8z",
      "paddingTop-kLKAdn": "x1cnzs8",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:292"
    },
    customProviderSectionHeading: {
      "base__styles.customProviderSectionHeading": "base__styles.customProviderSectionHeading",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x1af02g3",
      "justifyContent-kjj79g": "x1qughib",
      "marginBottom-k1K539": "x1yztbdb",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:298"
    },
    customProviderEditorHeading: {
      "base__styles.customProviderEditorHeading": "base__styles.customProviderEditorHeading",
      "alignItems-kGNEyG": "x1cy8zhl",
      "gap-kOIVth": "x167g77z",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:305"
    },
    customProviderModelList: {
      "base__styles.customProviderModelList": "base__styles.customProviderModelList",
      "borderTopColor-kLZC3w": "xxxrwdy",
      "borderTopStyle-kPef9Z": "x13fuv20",
      "borderTopWidth-kEafiO": "x178xt8z",
      "listStyle-kB88ic": "xe8uvvx",
      "margin-kogj98": "x1ghz6dp",
      "padding-kmVPX3": "x1717udv",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:309"
    },
    customProviderModelRow: {
      "base__styles.customProviderModelRow": "base__styles.customProviderModelRow",
      "alignItems-kGNEyG": "x6s0dn4",
      "borderBottomColor-kL6WhQ": "x1ws6nkb",
      "borderBottomStyle-kfdmCh": "x1q0q8m5",
      "borderBottomWidth-kt9PQ7": "xso031l",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "xou54vl",
      "justifyContent-kjj79g": "x1qughib",
      "padding-kmVPX3": "x1g8o3q3",
      "@media (max-width: 560px)_alignItems-kBGVVP": "xpgjd4n",
      "@media (max-width: 560px)_flexDirection-k7RFa4": "x1oouwu2",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:317"
    },
    customProviderModelIdentity: {
      "base__styles.customProviderModelIdentity": "base__styles.customProviderModelIdentity",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "x1nejdyq",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:328"
    },
    customProviderReplay: {
      "base__styles.customProviderReplay": "base__styles.customProviderReplay",
      "color-kMwMTN": "x4j61rs",
      "fontSize-kGuDYH": "x18xktdw",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:333"
    },
    customProviderEmptyModels: {
      "base__styles.customProviderEmptyModels": "base__styles.customProviderEmptyModels",
      "backgroundColor-kWkggS": "xq0kyp4",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "x1cup61c",
      "lineHeight-kLWn49": "x1jjo3f5",
      "padding-kmVPX3": "x1qhigcl",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:337"
    },
    customProviderEditor: {
      "base__styles.customProviderEditor": "base__styles.customProviderEditor",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "xou54vl",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:344"
    },
    customProviderField: {
      "base__styles.customProviderField": "base__styles.customProviderField",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "x17d4w8g",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:348"
    },
    customProviderFieldLabel: {
      "base__styles.customProviderFieldLabel": "base__styles.customProviderFieldLabel",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "x18xktdw",
      "fontWeight-k63SB2": "x1xlr1w8",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:352"
    },
    customProviderModelEditor: {
      "base__styles.customProviderModelEditor": "base__styles.customProviderModelEditor",
      "backgroundColor-kWkggS": "xq0kyp4",
      "borderColor-kVAM5u": "x1yi43by",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "xou54vl",
      "padding-kmVPX3": "x1dypa6k",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:357"
    },
    customProviderReasoning: {
      "base__styles.customProviderReasoning": "base__styles.customProviderReasoning",
      "alignItems-kGNEyG": "x1cy8zhl",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "x883omv",
      "gridTemplateColumns-kumcoG": "x15qpbca",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:366"
    },
    customProviderReasoningDescription: {
      "base__styles.customProviderReasoningDescription": "base__styles.customProviderReasoningDescription",
      "color-kMwMTN": "xo854b3",
      "display-k1xSpc": "x1lliihq",
      "fontSize-kGuDYH": "x18xktdw",
      "lineHeight-kLWn49": "x1evy7pa",
      "marginTop-keoZOQ": "x1ok221b",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:373"
    },
    providersListMessage: {
      "base__styles.providersListMessage": "base__styles.providersListMessage",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "x18xktdw",
      "lineHeight-kLWn49": "xfrs9s4",
      "padding-kmVPX3": "x1r8r8ub",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:380"
    },
    providersDetail: {
      "base__styles.providersDetail": "base__styles.providersDetail",
      "minWidth-k7Eaqz": "xeuugli",
      "padding-kmVPX3": "xmom59u",
      "@media (max-width: 680px)_padding-kHPQXn": "x12f4jx1",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:386"
    },
    providersEmpty: {
      "base__styles.providersEmpty": "base__styles.providersEmpty",
      "alignItems-kGNEyG": "x6s0dn4",
      "color-kMwMTN": "xo854b3",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "xmmi0ta",
      "justifyContent-kjj79g": "xl56j7k",
      "minHeight-kAzted": "x1xaied3",
      "textAlign-k9WMMc": "x2b8uid",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:393"
    },
    providerSection: {
      "base__styles.providerSection": "base__styles.providerSection",
      "borderBottomColor-kL6WhQ": "x1ws6nkb",
      "borderBottomStyle-kfdmCh": "x1q0q8m5",
      "borderBottomWidth-kt9PQ7": "xso031l",
      "padding-kmVPX3": "xixf7gu",
      "@media (max-width: 680px)_padding-kHPQXn": "x1nlx7dr",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:403"
    },
    providerSectionFocused: {
      "base__styles.providerSectionFocused": "base__styles.providerSectionFocused",
      "borderBottomWidth-kt9PQ7": "x1qhh985",
      "padding-kmVPX3": "x1717udv",
      "@media (max-width: 680px)_padding-kHPQXn": "x1fmgjb8",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:410"
    },
    providerSummary: {
      "base__styles.providerSummary": "base__styles.providerSummary",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x1c1vhfx",
      "justifyContent-kjj79g": "x1qughib",
      "@media (max-width: 560px)_alignItems-kBGVVP": "xpgjd4n",
      "@media (max-width: 560px)_flexDirection-k7RFa4": "x1oouwu2",
      "@media (max-width: 560px)_gap-kzuudu": "xy3kxhl",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:415"
    },
    providerName: {
      "base__styles.providerName": "base__styles.providerName",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "x1q7jzdg",
      "fontWeight-k63SB2": "x1s688f",
      "lineHeight-kLWn49": "x1u7k74",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:426"
    },
    providerCredential: {
      "base__styles.providerCredential": "base__styles.providerCredential",
      "alignItems-kGNEyG": "x1pha0wt",
      "color-kMwMTN": "xzam3hi",
      "display-k1xSpc": "x78zum5",
      "flexWrap-kwnvtZ": "x1a02dak",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "xyeytgb",
      "gap-kOIVth": "x883omv",
      "marginTop-keoZOQ": "x1rhet7l",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:433"
    },
    providerCredentialLabel: {
      "base__styles.providerCredentialLabel": "base__styles.providerCredentialLabel",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "x9b3uko",
      "fontWeight-k63SB2": "x1xlr1w8",
      "letterSpacing-kb6lSQ": "x1g5djsm",
      "textTransform-kP9fke": "xtvhhri",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:443"
    },
    providerEmpty: {
      "base__styles.providerEmpty": "base__styles.providerEmpty",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "xyeytgb",
      "marginTop-keoZOQ": "x1rhet7l",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:450"
    },
    providerActions: {
      "base__styles.providerActions": "base__styles.providerActions",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "flexWrap-kwnvtZ": "x1a02dak",
      "gap-kOIVth": "x167g77z",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:455"
    },
    providerEditor: {
      "base__styles.providerEditor": "base__styles.providerEditor",
      "borderTopColor-kLZC3w": "xxxrwdy",
      "borderTopStyle-kPef9Z": "x13fuv20",
      "borderTopWidth-kEafiO": "x178xt8z",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "x1v2ro7d",
      "marginTop-keoZOQ": "xhrpt6u",
      "paddingTop-kLKAdn": "x109j2v6",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:461"
    },
    providerError: {
      "base__styles.providerError": "base__styles.providerError",
      "backgroundColor-kWkggS": "xdknhm1",
      "color-kMwMTN": "xhlxirx",
      "fontSize-kGuDYH": "x1cup61c",
      "marginTop-keoZOQ": "x1hmvnq2",
      "padding-kmVPX3": "x12s40zk",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:471"
    },
    providerStatusMark: {
      "base__styles.providerStatusMark": "base__styles.providerStatusMark",
      "backgroundColor-kWkggS": "xq0kyp4",
      "borderColor-kVAM5u": "x1yi43by",
      "color-kMwMTN": "xo854b3",
      "flex-kUk6DE": "x3psx0u",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:478"
    },
    accountProviderBody: {
      "base__styles.accountProviderBody": "base__styles.accountProviderBody",
      "borderTopColor-kLZC3w": "xxxrwdy",
      "borderTopStyle-kPef9Z": "x13fuv20",
      "borderTopWidth-kEafiO": "x178xt8z",
      "marginTop-keoZOQ": "x1sy10c2",
      "paddingTop-kLKAdn": "x1p5oq8j",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:484"
    },
    accountTitle: {
      "base__styles.accountTitle": "base__styles.accountTitle",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "x1lgkstg",
      "fontWeight-k63SB2": "x1s688f",
      "letterSpacing-kb6lSQ": "x1w69ole",
      "lineHeight-kLWn49": "x1f41ap9",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:491"
    },
    accountIntro: {
      "base__styles.accountIntro": "base__styles.accountIntro",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "xz46xeh",
      "lineHeight-kLWn49": "x1jjo3f5",
      "marginTop-keoZOQ": "x1anpbxc",
      "maxWidth-ks0D6T": "xiky8lt",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:498"
    },
    accountStateBody: {
      "base__styles.accountStateBody": "base__styles.accountStateBody",
      "minHeight-kAzted": "xjjci79",
      "padding-kmVPX3": "x33tmi3",
      "@media (max-width: 680px)_minHeight-kbWkDq": "x16yqkoe",
      "@media (max-width: 680px)_padding-kHPQXn": "x1yqd33l",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:505"
    },
    accountStateSection: {
      "base__styles.accountStateSection": "base__styles.accountStateSection",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "x33pbmt",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:513"
    },
    accountStateLead: {
      "base__styles.accountStateLead": "base__styles.accountStateLead",
      "alignItems-kGNEyG": "x1cy8zhl",
      "color-kMwMTN": "x4j61rs",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "x1af02g3",
      "gridTemplateColumns-kumcoG": "xkc898h",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:518"
    },
    accountStateTitle: {
      "base__styles.accountStateTitle": "base__styles.accountStateTitle",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "xew7ush",
      "fontWeight-k63SB2": "x1s688f",
      "lineHeight-kLWn49": "x1u7k74",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:525"
    },
    accountStateCopy: {
      "base__styles.accountStateCopy": "base__styles.accountStateCopy",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "x1cup61c",
      "lineHeight-kLWn49": "x1jjo3f5",
      "marginTop-keoZOQ": "x1k70j0n",
      "maxWidth-ks0D6T": "x1sjtlrb",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:532"
    },
    accountNotice: {
      "base__styles.accountNotice": "base__styles.accountNotice",
      "alignItems-kGNEyG": "x1cy8zhl",
      "color-kMwMTN": "x4j61rs",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "x1af02g3",
      "gridTemplateColumns-kumcoG": "x1x1ga72",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:539"
    },
    accountNoticeError: {
      "base__styles.accountNoticeError": "base__styles.accountNoticeError",
      "color-kMwMTN": "xhlxirx",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:546"
    },
    accountNoticeText: {
      "base__styles.accountNoticeText": "base__styles.accountNoticeText",
      "color-kMwMTN": "xzam3hi",
      "fontSize-kGuDYH": "x1cup61c",
      "lineHeight-kLWn49": "x1jjo3f5",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:549"
    },
    accountPulse: {
      "base__styles.accountPulse": "base__styles.accountPulse",
      "animationDuration-k44tkh": "x1m9vv7p",
      "animationIterationCount-ko0y90": "xa4qsjk",
      "animationName-kKVMdj": "xbq974p",
      "backgroundColor-kWkggS": "xisamgg",
      "borderRadius-kaIpWk": "x1rlkpou",
      "height-kZKoxP": "x170jfvy",
      "margin-kogj98": "x16zck5j",
      "width-kzqmXN": "x1fsd2vl",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:554"
    },
    accountCodeBlock: {
      "base__styles.accountCodeBlock": "base__styles.accountCodeBlock",
      "backgroundColor-kWkggS": "xq0kyp4",
      "borderColor-kVAM5u": "x1yi43by",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "padding-kmVPX3": "x1dypa6k",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:567"
    },
    accountFieldLabel: {
      "base__styles.accountFieldLabel": "base__styles.accountFieldLabel",
      "color-kMwMTN": "xo854b3",
      "display-k1xSpc": "x1lliihq",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "fontWeight-k63SB2": "x1xlr1w8",
      "letterSpacing-kb6lSQ": "x1dor1uw",
      "marginBottom-k1K539": "x1e56ztr",
      "textTransform-kP9fke": "xtvhhri",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:574"
    },
    accountCodeRow: {
      "base__styles.accountCodeRow": "base__styles.accountCodeRow",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x1v2ro7d",
      "justifyContent-kjj79g": "x1qughib",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:584"
    },
    accountCode: {
      "base__styles.accountCode": "base__styles.accountCode",
      "color-kMwMTN": "xzam3hi",
      "fontSize-kGuDYH": "xhbqp7m",
      "fontWeight-k63SB2": "x1xlr1w8",
      "letterSpacing-kb6lSQ": "x9pfba7",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:590"
    },
    accountExpiration: {
      "base__styles.accountExpiration": "base__styles.accountExpiration",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "xyeytgb",
      "margin-kogj98": "x108lf0y",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:596"
    },
    accountIconButton: {
      "base__styles.accountIconButton": "base__styles.accountIconButton",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xzam3hi",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x78zum5",
      "height-kZKoxP": "x10w6t97",
      "justifyContent-kjj79g": "xl56j7k",
      "opacity-kSiTet": "x1t5pwa4",
      "width-kzqmXN": "x1691je0",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:601"
    },
    accountActions: {
      "base__styles.accountActions": "base__styles.accountActions",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "flexWrap-kwnvtZ": "x1a02dak",
      "gap-kOIVth": "x883omv",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:616"
    },
    accountPrimaryLink: {
      "base__styles.accountPrimaryLink": "base__styles.accountPrimaryLink",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "xisamgg",
      "borderColor-kVAM5u": "x1kqwip6",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "x8qahuj",
      "display-k1xSpc": "x3nfvp2",
      "fontSize-kGuDYH": "x1cup61c",
      "fontWeight-k63SB2": "x1xlr1w8",
      "gap-kOIVth": "x167g77z",
      "minHeight-kAzted": "xu97haq",
      "padding-kmVPX3": "x84vhe8",
      "textDecoration-kybGjl": "x1hl2dhg",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:622"
    },
    accountMetadata: {
      "base__styles.accountMetadata": "base__styles.accountMetadata",
      "borderTopColor-kLZC3w": "xxxrwdy",
      "borderTopStyle-kPef9Z": "x13fuv20",
      "borderTopWidth-kEafiO": "x178xt8z",
      "margin-kogj98": "x1ghz6dp",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:638"
    },
    accountMetadataRow: {
      "base__styles.accountMetadataRow": "base__styles.accountMetadataRow",
      "borderBottomColor-kL6WhQ": "x1ws6nkb",
      "borderBottomStyle-kfdmCh": "x1q0q8m5",
      "borderBottomWidth-kt9PQ7": "xso031l",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "xaobbuh",
      "gridTemplateColumns-kumcoG": "xw1czmm",
      "padding-kmVPX3": "xbffyod",
      "@media (max-width: 520px)_gap-kTLj8L": "x1h6oa7p",
      "@media (max-width: 520px)_gridTemplateColumns-kMIxyn": "x1rv48r1",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:644"
    },
    accountMetadataLabel: {
      "base__styles.accountMetadataLabel": "base__styles.accountMetadataLabel",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "fontWeight-k63SB2": "x1xlr1w8",
      "letterSpacing-kb6lSQ": "x9pfba7",
      "textTransform-kP9fke": "xtvhhri",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:657"
    },
    accountMetadataValue: {
      "base__styles.accountMetadataValue": "base__styles.accountMetadataValue",
      "color-kMwMTN": "xzam3hi",
      "fontSize-kGuDYH": "x1cup61c",
      "overflowWrap-kHjlTd": "xj0a0fe",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:665"
    },
    accountCommandError: {
      "base__styles.accountCommandError": "base__styles.accountCommandError",
      "backgroundColor-kWkggS": "xdknhm1",
      "color-kMwMTN": "xhlxirx",
      "fontSize-kGuDYH": "x1cup61c",
      "marginTop-keoZOQ": "xqui205",
      "padding-kmVPX3": "x6yrr3s",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:670"
    },
    accountSafety: {
      "base__styles.accountSafety": "base__styles.accountSafety",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "xq0kyp4",
      "borderTopColor-kLZC3w": "xxxrwdy",
      "borderTopStyle-kPef9Z": "x13fuv20",
      "borderTopWidth-kEafiO": "x178xt8z",
      "color-kMwMTN": "xo854b3",
      "display-k1xSpc": "x78zum5",
      "fontSize-kGuDYH": "x18xktdw",
      "gap-kOIVth": "x167g77z",
      "padding-kmVPX3": "xn4ybc9",
      "@media (max-width: 680px)_padding-kHPQXn": "x1ox9s24",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:677"
    },
    agentConfigToolbar: {
      "base__styles.agentConfigToolbar": "base__styles.agentConfigToolbar",
      "alignItems-kGNEyG": "xuk3077",
      "borderBottomColor-kL6WhQ": "x1ws6nkb",
      "borderBottomStyle-kfdmCh": "x1q0q8m5",
      "borderBottomWidth-kt9PQ7": "xso031l",
      "display-k1xSpc": "x78zum5",
      "flexWrap-kwnvtZ": "x1a02dak",
      "gap-kOIVth": "xou54vl",
      "justifyContent-kjj79g": "x1qughib",
      "padding-kmVPX3": "x1cehx71",
      "@media (max-width: 680px)_padding-kHPQXn": "x1vqjcz2",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:690"
    },
    agentConfigFilters: {
      "base__styles.agentConfigFilters": "base__styles.agentConfigFilters",
      "alignItems-kGNEyG": "xuk3077",
      "display-k1xSpc": "x78zum5",
      "flexWrap-kwnvtZ": "x1a02dak",
      "gap-kOIVth": "x1af02g3",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:702"
    },
    agentConfigToolbarMeta: {
      "base__styles.agentConfigToolbarMeta": "base__styles.agentConfigToolbarMeta",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x1v2ro7d",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:709"
    },
    agentConfigCount: {
      "base__styles.agentConfigCount": "base__styles.agentConfigCount",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "fontWeight-k63SB2": "x1xlr1w8",
      "letterSpacing-kb6lSQ": "x1dgsrnt",
      "textTransform-kP9fke": "xtvhhri",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:714"
    },
    agentConfigList: {
      "base__styles.agentConfigList": "base__styles.agentConfigList",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:722"
    },
    agentConfigRow: {
      "base__styles.agentConfigRow": "base__styles.agentConfigRow",
      "borderBottomColor-kL6WhQ": "x1ws6nkb",
      "borderBottomStyle-kfdmCh": "x1q0q8m5",
      "borderBottomWidth-kt9PQ7": "xso031l",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "x1v2ro7d",
      "padding-kmVPX3": "x61t7lx",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:726"
    },
    agentConfigRowHead: {
      "base__styles.agentConfigRowHead": "base__styles.agentConfigRowHead",
      "alignItems-kGNEyG": "x1cy8zhl",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "xaobbuh",
      "gridTemplateColumns-kumcoG": "xxfwaov",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:735"
    },
    agentConfigSkillIdentity: {
      "base__styles.agentConfigSkillIdentity": "base__styles.agentConfigSkillIdentity",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:741"
    },
    agentConfigSkillTitle: {
      "base__styles.agentConfigSkillTitle": "base__styles.agentConfigSkillTitle",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "flexWrap-kwnvtZ": "x1a02dak",
      "gap-kOIVth": "xmmi0ta",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:744"
    },
    agentConfigSkillName: {
      "base__styles.agentConfigSkillName": "base__styles.agentConfigSkillName",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "xosj86m",
      "fontWeight-k63SB2": "x1s688f",
      "lineHeight-kLWn49": "x1u7k74",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:750"
    },
    agentConfigScope: {
      "base__styles.agentConfigScope": "base__styles.agentConfigScope",
      "backgroundColor-kWkggS": "x1ahhr0g",
      "color-kMwMTN": "x4j61rs",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "fontWeight-k63SB2": "x1xlr1w8",
      "letterSpacing-kb6lSQ": "x9pfba7",
      "padding-kmVPX3": "x18juh3m",
      "textTransform-kP9fke": "xtvhhri",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:756"
    },
    agentConfigSource: {
      "base__styles.agentConfigSource": "base__styles.agentConfigSource",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "overflowWrap-kHjlTd": "xj0a0fe",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:766"
    },
    agentConfigDescription: {
      "base__styles.agentConfigDescription": "base__styles.agentConfigDescription",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "x1cup61c",
      "lineHeight-kLWn49": "x1jjo3f5",
      "marginTop-keoZOQ": "x1ok221b",
      "maxWidth-ks0D6T": "x13w81kk",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:772"
    },
    agentConfigPath: {
      "base__styles.agentConfigPath": "base__styles.agentConfigPath",
      "backgroundColor-kWkggS": "xq0kyp4",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xo854b3",
      "display-k1xSpc": "x1lliihq",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "overflowWrap-kHjlTd": "xj0a0fe",
      "padding-kmVPX3": "x1160tuk",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:779"
    },
    agentConfigSwitch: {
      "base__styles.agentConfigSwitch": "base__styles.agentConfigSwitch",
      "alignItems-kGNEyG": "x6s0dn4",
      "appearance-kysU6D": "xjyslct",
      "backgroundColor-kWkggS": "xq0kyp4",
      "borderColor-kVAM5u": "x1yi43by",
      "borderRadius-kaIpWk": "xnazypp",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x78zum5",
      "flexShrink-kmuXW": "x2lah0s",
      "height-kZKoxP": "x17rw0jw",
      "marginTop-keoZOQ": "xr9ek0c",
      "opacity-kSiTet": "x1t5pwa4",
      "outline-kI3sdo": "xtyp3i9",
      "outlineOffset-kInvED": "x1hl8ikr",
      "padding-kmVPX3": "x1i3ajwb",
      "transitionDuration-kIyJzY": "xcfkz4t",
      "transitionProperty-k1ekBW": "xts7igz",
      "width-kzqmXN": "x100vrsf",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:791"
    },
    agentConfigSwitchOn: {
      "base__styles.agentConfigSwitchOn": "base__styles.agentConfigSwitchOn",
      "backgroundColor-kWkggS": "xisamgg",
      "borderColor-kVAM5u": "x1kqwip6",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:812"
    },
    agentConfigSwitchKnob: {
      "base__styles.agentConfigSwitchKnob": "base__styles.agentConfigSwitchKnob",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderRadius-kaIpWk": "x1rlkpou",
      "boxShadow-kGVxlE": "x8oath",
      "height-kZKoxP": "xlup9mm",
      "transitionDuration-kIyJzY": "xcfkz4t",
      "transitionProperty-k1ekBW": "x11xpdln",
      "width-kzqmXN": "x1kky2od",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:816"
    },
    agentConfigSwitchKnobOn: {
      "base__styles.agentConfigSwitchKnobOn": "base__styles.agentConfigSwitchKnobOn",
      "transform-k3aq6I": "xqyy0d1",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:825"
    },
    agentConfigStatus: {
      "base__styles.agentConfigStatus": "base__styles.agentConfigStatus",
      "backgroundColor-kWkggS": "xzur3x9",
      "color-kMwMTN": "x15u823f",
      "fontSize-kGuDYH": "x1cup61c",
      "marginTop-keoZOQ": "xhrpt6u",
      "padding-kmVPX3": "x6yrr3s",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:828"
    },
    eyebrow: {
      "base__styles.eyebrow": "base__styles.eyebrow",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "fontWeight-k63SB2": "x1xlr1w8",
      "letterSpacing-kb6lSQ": "xa7ig63",
      "textTransform-kP9fke": "xtvhhri",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:835"
    },
    field: {
      "base__styles.field": "base__styles.field",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "boxSizing-kB7OPa": "x9f619",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "xjb2p0i",
      "fontSize-kGuDYH": "x1cup61c",
      "minHeight-kAzted": "xu97haq",
      "outline-kI3sdo": "xtyp3i9",
      "outlineOffset-kInvED": "x13iak60",
      "padding-kmVPX3": "x1qmqqgu",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:843"
    },
    fieldLegend: {
      "base__styles.fieldLegend": "base__styles.fieldLegend",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "fontWeight-k63SB2": "x1xlr1w8",
      "letterSpacing-kb6lSQ": "x9pfba7",
      "marginBottom-k1K539": "xwoyzhm",
      "padding-kmVPX3": "x1717udv",
      "textTransform-kP9fke": "xtvhhri",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:859"
    },
    fieldHint: {
      "base__styles.fieldHint": "base__styles.fieldHint",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "x9b3uko",
      "margin-kogj98": "x1y5wklg",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:869"
    },
    effortField: {
      "base__styles.effortField": "base__styles.effortField",
      "borderStyle-ksu8eU": "xng3xce",
      "margin-kogj98": "x1ghz6dp",
      "minWidth-k7Eaqz": "xeuugli",
      "padding-kmVPX3": "x1717udv",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:874"
    },
    iconButton: {
      "base__styles.iconButton": "base__styles.iconButton",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "xjbqb8w",
      "borderColor-kVAM5u": "x9r1u3d",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xo854b3",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x3nfvp2",
      "height-kZKoxP": "x1gnnpzl",
      "justifyContent-kjj79g": "xl56j7k",
      "padding-kmVPX3": "x1717udv",
      "width-kzqmXN": "x1849jeq",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:880"
    },
    workspace: {
      "base__styles.workspace": "base__styles.workspace",
      "display-k1xSpc": "xrvj5dj",
      "gridTemplateColumns-kumcoG": "x1mkdm3x",
      "minHeight-kAzted": "x2lwn1j",
      "minWidth-k7Eaqz": "xeuugli",
      "position-kVAEAm": "x1n2onr6",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:895"
    },
    chatSheet: {
      "base__styles.chatSheet": "base__styles.chatSheet",
      "backgroundColor-kWkggS": "xbfg7vj",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "minHeight-kAzted": "x2lwn1j",
      "minWidth-k7Eaqz": "xeuugli",
      "overflow-kVQacm": "xb3r6kr",
      "position-kVAEAm": "x1n2onr6",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:902"
    },
    sheetMasthead: {
      "base__styles.sheetMasthead": "base__styles.sheetMasthead",
      "alignItems-kGNEyG": "x1cy8zhl",
      "borderBottomColor-kL6WhQ": "xu964pa",
      "borderBottomStyle-kfdmCh": "xxdu08m",
      "borderBottomWidth-kt9PQ7": "x2x41l1",
      "display-k1xSpc": "x78zum5",
      "justifyContent-kjj79g": "x1qughib",
      "minHeight-kAzted": "xmku9ua",
      "padding-kmVPX3": "x1itair6",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:911"
    },
    chatBody: {
      "base__styles.chatBody": "base__styles.chatBody",
      "display-k1xSpc": "x78zum5",
      "flex-kUk6DE": "x98rzlu",
      "flexDirection-kXwgrk": "xdt5ytf",
      "minHeight-kAzted": "x2lwn1j",
      "overflow-kVQacm": "xb3r6kr",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:921"
    },
    trajectory: {
      "base__styles.trajectory": "base__styles.trajectory",
      "backgroundColor-kWkggS": "xq0kyp4",
      "borderBottomColor-kL6WhQ": "xu964pa",
      "borderBottomStyle-kfdmCh": "x1q0q8m5",
      "borderBottomWidth-kt9PQ7": "xso031l",
      "flex-kUk6DE": "x3psx0u",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:928"
    },
    trajectoryHeader: {
      "base__styles.trajectoryHeader": "base__styles.trajectoryHeader",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "x1af02g3",
      "gridTemplateColumns-kumcoG": "xl99j4w",
      "minHeight-kAzted": "xu0aao5",
      "padding-kmVPX3": "x1t0s8fc",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:936"
    },
    trajectoryHeading: {
      "base__styles.trajectoryHeading": "base__styles.trajectoryHeading",
      "alignItems-kGNEyG": "x1pha0wt",
      "display-k1xSpc": "x78zum5",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "xz46xeh",
      "gap-kOIVth": "x167g77z",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:944"
    },
    trajectorySummary: {
      "base__styles.trajectorySummary": "base__styles.trajectorySummary",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "fontWeight-k63SB2": "xk50ysn",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:951"
    },
    trajectoryLegend: {
      "base__styles.trajectoryLegend": "base__styles.trajectoryLegend",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x15gj94b",
      "justifyContent-kjj79g": "x13a6bvl",
      "minWidth-k7Eaqz": "xeuugli",
      "overflow-kVQacm": "xb3r6kr",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:957"
    },
    trajectoryLegendItem: {
      "base__styles.trajectoryLegendItem": "base__styles.trajectoryLegendItem",
      "alignItems-kGNEyG": "x6s0dn4",
      "color-kMwMTN": "xo854b3",
      "display-k1xSpc": "x3nfvp2",
      "flex-kUk6DE": "x3psx0u",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "gap-kOIVth": "x1jnr06f",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:965"
    },
    trajectoryLegendSwatch: {
      "base__styles.trajectoryLegendSwatch": "base__styles.trajectoryLegendSwatch",
      "borderRadius-kaIpWk": "x1nj7uno",
      "display-k1xSpc": "x1rg5ohu",
      "height-kZKoxP": "xols6we",
      "width-kzqmXN": "x1fsd2vl",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:974"
    },
    trajectoryToggle: {
      "base__styles.trajectoryToggle": "base__styles.trajectoryToggle",
      "backgroundColor-kWkggS": "xjbqb8w",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xo854b3",
      "cursor-kkrTdU": "x1ypdohk",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "minHeight-kAzted": "xj9xw9b",
      "outline-kI3sdo": "xtyp3i9",
      "padding-kmVPX3": "x1asu97y",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:980"
    },
    trajectoryLanes: {
      "base__styles.trajectoryLanes": "base__styles.trajectoryLanes",
      "alignItems-kGNEyG": "x7a106z",
      "borderTopColor-kLZC3w": "xxxrwdy",
      "borderTopStyle-kPef9Z": "x13fuv20",
      "borderTopWidth-kEafiO": "x178xt8z",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "x883omv",
      "gridTemplateColumns-kumcoG": "x1xh1ura",
      "padding-kmVPX3": "x10f58kh",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:994"
    },
    trajectoryLaneLabels: {
      "base__styles.trajectoryLaneLabels": "base__styles.trajectoryLaneLabels",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "x1ed6fcf",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1004"
    },
    trajectoryLaneLabel: {
      "base__styles.trajectoryLaneLabel": "base__styles.trajectoryLaneLabel",
      "alignItems-kGNEyG": "x6s0dn4",
      "color-kMwMTN": "xo854b3",
      "display-k1xSpc": "x78zum5",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "fontWeight-k63SB2": "x1xlr1w8",
      "justifyContent-kjj79g": "x1qughib",
      "letterSpacing-kb6lSQ": "xwhmn0f",
      "minHeight-kAzted": "xvrgn94",
      "textTransform-kP9fke": "xtvhhri",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1009"
    },
    trajectoryLaneCount: {
      "base__styles.trajectoryLaneCount": "base__styles.trajectoryLaneCount",
      "color-kMwMTN": "x1votlt7",
      "fontSize-kGuDYH": "xdzlmae",
      "fontWeight-k63SB2": "xk50ysn",
      "letterSpacing-kb6lSQ": "x12oo3zp",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1021"
    },
    trajectoryTrackViewport: {
      "base__styles.trajectoryTrackViewport": "base__styles.trajectoryTrackViewport",
      "minWidth-k7Eaqz": "xeuugli",
      "overflowX-kXHlph": "xw2csxc",
      "padding-kmVPX3": "x1uocu1u",
      "scrollbarWidth-k5wCbM": "x1597r2g",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1027"
    },
    trajectoryTracks: {
      "base__styles.trajectoryTracks": "base__styles.trajectoryTracks",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "x1ed6fcf",
      "width-kzqmXN": "xezivpi",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1033"
    },
    trajectoryRail: {
      "base__styles.trajectoryRail": "base__styles.trajectoryRail",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "x1ed6fcf",
      "gridAutoColumns-klIVar": "x1x8hz3t",
      "gridAutoFlow-kprqdN": "x1mt1orb",
      "minHeight-kAzted": "xvrgn94",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1038"
    },
    trajectorySegmentSlot: {
      "base__styles.trajectorySegmentSlot": "base__styles.trajectorySegmentSlot",
      "display-k1xSpc": "x1lliihq",
      "height-kZKoxP": "x1kpxq89",
      "width-kzqmXN": "x1xp8n7a",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1046"
    },
    trajectorySegment: {
      "base__styles.trajectorySegment": "base__styles.trajectorySegment",
      "borderColor-kVAM5u": "x9r1u3d",
      "borderRadius-kaIpWk": "x1nj7uno",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "boxSizing-kB7OPa": "x9f619",
      "cursor-kkrTdU": "x1ypdohk",
      "flex-kUk6DE": "x8pd4rx",
      "height-kZKoxP": "x1kpxq89",
      "outline-kI3sdo": "x114y80r",
      "outlineOffset-kInvED": "x13iak60",
      "padding-kmVPX3": "x1717udv",
      "width-kzqmXN": "x1xp8n7a",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1051"
    },
    trajectorySegmentUser: {
      "base__styles.trajectorySegmentUser": "base__styles.trajectorySegmentUser",
      "backgroundColor-kWkggS": "xdhltx3",
      "borderColor-kVAM5u": "xkeelil",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1065"
    },
    trajectorySegmentAssistant: {
      "base__styles.trajectorySegmentAssistant": "base__styles.trajectorySegmentAssistant",
      "backgroundColor-kWkggS": "x1qru5d7",
      "borderColor-kVAM5u": "x15e1s9o",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1069"
    },
    trajectorySegmentTool: {
      "base__styles.trajectorySegmentTool": "base__styles.trajectorySegmentTool",
      "backgroundColor-kWkggS": "xzur3x9",
      "borderColor-kVAM5u": "x1rnp7q2",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1073"
    },
    trajectorySegmentRuntime: {
      "base__styles.trajectorySegmentRuntime": "base__styles.trajectorySegmentRuntime",
      "backgroundColor-kWkggS": "x1ahhr0g",
      "borderColor-kVAM5u": "x1kqwip6",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1077"
    },
    trajectorySegmentError: {
      "base__styles.trajectorySegmentError": "base__styles.trajectorySegmentError",
      "backgroundColor-kWkggS": "xdknhm1",
      "borderColor-kVAM5u": "x3unyxx",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1081"
    },
    trajectorySegmentSelected: {
      "base__styles.trajectorySegmentSelected": "base__styles.trajectorySegmentSelected",
      "boxShadow-kGVxlE": "xz8008",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1085"
    },
    trajectorySegmentRunning: {
      "base__styles.trajectorySegmentRunning": "base__styles.trajectorySegmentRunning",
      "borderStyle-ksu8eU": "xbsl7fq",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1088"
    },
    mobileAppRoot: {
      "base__styles.mobileAppRoot": "base__styles.mobileAppRoot",
      "backgroundColor-kWkggS": "x1ttc42c",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "x43irar",
      "height-kZKoxP": "xtdtrs8",
      "minHeight-kAzted": "x1ov3xa9",
      "overflow-kVQacm": "xb3r6kr",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1091"
    },
    mobileAppRootEmbedded: {
      "base__styles.mobileAppRootEmbedded": "base__styles.mobileAppRootEmbedded",
      "height-kZKoxP": "x5yr21d",
      "minHeight-kAzted": "x2lwn1j",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1099"
    },
    disclosureGlyph: {
      "base__styles.disclosureGlyph": "base__styles.disclosureGlyph",
      "color-kMwMTN": "xo854b3",
      "flexShrink-kmuXW": "x2lah0s",
      "height-kZKoxP": "x1kpxq89",
      "width-kzqmXN": "xsmyaan",
      "transform-k3aq6I": "x144clck",
      "transitionDuration-kIyJzY": "xgdialr",
      "transitionProperty-k1ekBW": "x11xpdln",
      "@media (prefers-reduced-motion: reduce)_transitionDuration-k6CgDc": "x12w9bfk",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1111"
    },
    detailActions: {
      "base__styles.detailActions": "base__styles.detailActions",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "flexWrap-kwnvtZ": "x1a02dak",
      "gap-kOIVth": "x1j9xkj6",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1123"
    },
    detailLink: {
      "base__styles.detailLink": "base__styles.detailLink",
      "color-kMwMTN": "x4j61rs",
      "fontSize-kGuDYH": "x1cup61c",
      "textDecoration-kybGjl": "x1bvjpef",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1129"
    },
    detailSelect: {
      "base__styles.detailSelect": "base__styles.detailSelect",
      "appearance-kysU6D": "xjyslct",
      "backgroundColor-kWkggS": "xq0kyp4",
      "borderColor-kVAM5u": "x1yi43by",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xzam3hi",
      "cursor-kkrTdU": "x1ypdohk",
      "fontFamily-kMv6JI": "xjb2p0i",
      "fontSize-kGuDYH": "x1cup61c",
      "minHeight-kAzted": "xu97haq",
      "opacity-kSiTet": "xk0mbs4",
      "outline-kI3sdo": "xtyp3i9",
      "outlineOffset-kInvED": "x13iak60",
      "padding-kmVPX3": "x1jj3nhu",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1134"
    },
    detailError: {
      "base__styles.detailError": "base__styles.detailError",
      "backgroundColor-kWkggS": "xdknhm1",
      "borderBottomColor-kL6WhQ": "xlag7us",
      "borderBottomStyle-kfdmCh": "x1q0q8m5",
      "borderBottomWidth-kt9PQ7": "xso031l",
      "color-kMwMTN": "xhlxirx",
      "fontSize-kGuDYH": "xyeytgb",
      "lineHeight-kLWn49": "xfrs9s4",
      "padding-kmVPX3": "x1r1m0to",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1152"
    },
    detailTag: {
      "base__styles.detailTag": "base__styles.detailTag",
      "backgroundColor-kWkggS": "x1ahhr0g",
      "borderColor-kVAM5u": "x1kqwip6",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "x4j61rs",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "padding-kmVPX3": "x18juh3m",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1162"
    },
    errorMetadata: {
      "base__styles.errorMetadata": "base__styles.errorMetadata",
      "display-k1xSpc": "x78zum5",
      "flexWrap-kwnvtZ": "x1a02dak",
      "gap-kOIVth": "x17d4w8g",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1173"
    },
    errorMetadataItem: {
      "base__styles.errorMetadataItem": "base__styles.errorMetadataItem",
      "backgroundColor-kWkggS": "x1ttc42c",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "lineHeight-kLWn49": "x1xfvgam",
      "maxWidth-ks0D6T": "x193iq5w",
      "overflow-kVQacm": "xb3r6kr",
      "padding-kmVPX3": "x1whlmpv",
      "textOverflow-kg5iWk": "xlyipyv",
      "whiteSpace-khDVqt": "xuxw1ft",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1178"
    },
    label: {
      "base__styles.label": "base__styles.label",
      "color-kMwMTN": "xo854b3",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "fontWeight-k63SB2": "x1xlr1w8",
      "gap-kOIVth": "x17d4w8g",
      "letterSpacing-kb6lSQ": "x1dor1uw",
      "textTransform-kP9fke": "xtvhhri",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1194"
    },
    checkLabel: {
      "base__styles.checkLabel": "base__styles.checkLabel",
      "alignItems-kGNEyG": "x6s0dn4",
      "color-kMwMTN": "xzam3hi",
      "display-k1xSpc": "x78zum5",
      "fontSize-kGuDYH": "x1cup61c",
      "gap-kOIVth": "x167g77z",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1205"
    },
    subthreadInspectorBackdrop: {
      "base__styles.subthreadInspectorBackdrop": "base__styles.subthreadInspectorBackdrop",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "x6l7o4c",
      "boxSizing-kB7OPa": "x9f619",
      "display-k1xSpc": "x78zum5",
      "inset-kpwlN0": "x10a8y8t",
      "justifyContent-kjj79g": "xl56j7k",
      "padding-kmVPX3": "x19teeif",
      "position-kVAEAm": "xixxii4",
      "zIndex-kY2c9j": "xbhgdp",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1212"
    },
    subthreadInspectorPanel: {
      "base__styles.subthreadInspectorPanel": "base__styles.subthreadInspectorPanel",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x1yi43by",
      "borderRadius-kaIpWk": "x12oqio5",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "boxShadow-kGVxlE": "x1op9wgr",
      "display-k1xSpc": "xrvj5dj",
      "gridTemplateRows-k9llMU": "xshnzax",
      "height-kZKoxP": "x1rkwgq2",
      "maxWidth-ks0D6T": "x4gyc16",
      "minHeight-kAzted": "x2lwn1j",
      "overflow-kVQacm": "xb3r6kr",
      "width-kzqmXN": "xxdpg8r",
      "@media (max-width: 680px)_height-k1E1bZ": "x9dshhx",
      "@media (max-width: 680px)_width-kdU6so": "x1n6631y",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1223"
    },
    subthreadInspectorHeader: {
      "base__styles.subthreadInspectorHeader": "base__styles.subthreadInspectorHeader",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "x1ttc42c",
      "borderBottomColor-kL6WhQ": "xu964pa",
      "borderBottomStyle-kfdmCh": "xxdu08m",
      "borderBottomWidth-kt9PQ7": "x2x41l1",
      "display-k1xSpc": "x78zum5",
      "justifyContent-kjj79g": "x1qughib",
      "padding-kmVPX3": "x1djtx8q",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1242"
    },
    subthreadInspectorHeading: {
      "base__styles.subthreadInspectorHeading": "base__styles.subthreadInspectorHeading",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1252"
    },
    subthreadInspectorKicker: {
      "base__styles.subthreadInspectorKicker": "base__styles.subthreadInspectorKicker",
      "color-kMwMTN": "x4j61rs",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "fontWeight-k63SB2": "xuv8nkb",
      "letterSpacing-kb6lSQ": "x1labic3",
      "textTransform-kP9fke": "xtvhhri",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1255"
    },
    subthreadInspectorTitle: {
      "base__styles.subthreadInspectorTitle": "base__styles.subthreadInspectorTitle",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "x1q7jzdg",
      "lineHeight-kLWn49": "xo5v014",
      "margin-kogj98": "xqe1szj",
      "overflow-kVQacm": "xb3r6kr",
      "textOverflow-kg5iWk": "xlyipyv",
      "whiteSpace-khDVqt": "xuxw1ft",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1263"
    },
    subthreadInspectorControls: {
      "base__styles.subthreadInspectorControls": "base__styles.subthreadInspectorControls",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "flexShrink-kmuXW": "x2lah0s",
      "gap-kOIVth": "x883omv",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1272"
    },
    subthreadInspectorShortcut: {
      "base__styles.subthreadInspectorShortcut": "base__styles.subthreadInspectorShortcut",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderRadius-kaIpWk": "x1lpxpf2",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "padding-kmVPX3": "x5t5jma",
      "@media (max-width: 680px)_display-kt7eWV": "x1mspsdk",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1278"
    },
    subthreadInspectorClose: {
      "base__styles.subthreadInspectorClose": "base__styles.subthreadInspectorClose",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x1yi43by",
      "borderRadius-kaIpWk": "x1lpxpf2",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xzam3hi",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x3nfvp2",
      "height-kZKoxP": "x90ne7k",
      "justifyContent-kjj79g": "xl56j7k",
      "width-kzqmXN": "x1691je0",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1291"
    },
    subthreadInspectorBody: {
      "base__styles.subthreadInspectorBody": "base__styles.subthreadInspectorBody",
      "minHeight-kAzted": "x2lwn1j",
      "overflow-kVQacm": "xb3r6kr",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1305"
    },
    subthreadInspectorState: {
      "base__styles.subthreadInspectorState": "base__styles.subthreadInspectorState",
      "alignItems-kGNEyG": "x6s0dn4",
      "color-kMwMTN": "xo854b3",
      "display-k1xSpc": "x78zum5",
      "fontFamily-kMv6JI": "xt26sga",
      "height-kZKoxP": "x5yr21d",
      "justifyContent-kjj79g": "xl56j7k",
      "padding-kmVPX3": "x10xs6qf",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1309"
    },
    subthreadInspectorError: {
      "base__styles.subthreadInspectorError": "base__styles.subthreadInspectorError",
      "color-kMwMTN": "xhlxirx",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1318"
    },
    settingsJumpTarget: {
      "base__styles.settingsJumpTarget": "base__styles.settingsJumpTarget",
      "outline-kI3sdo": "xt0gb3i",
      "outlineOffset-kInvED": "x1ewu8gn",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1321"
    },
    settingsSectionHeader: {
      "base__styles.settingsSectionHeader": "base__styles.settingsSectionHeader",
      "borderBottomColor-kL6WhQ": "xkckr4a",
      "borderBottomStyle-kfdmCh": "x1tbapdt",
      "borderBottomWidth-kt9PQ7": "x1nxpncd",
      "paddingBottom-kGO01o": "x1t4gjm",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1325"
    },
    settingsTitle: {
      "base__styles.settingsTitle": "base__styles.settingsTitle",
      "fontFamily-kMv6JI": "x1s0bipz",
      "fontSize-kGuDYH": "x1m6oxru",
      "fontWeight-k63SB2": "xmqi5p1",
      "lineHeight-kLWn49": "x1f41ap9",
      "margin-kogj98": "x177ocmq",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1331"
    },
    settingsIntro: {
      "base__styles.settingsIntro": "base__styles.settingsIntro",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "x1jvydc1",
      "lineHeight-kLWn49": "x1jjo3f5",
      "margin-kogj98": "x1ghz6dp",
      "maxWidth-ks0D6T": "xrlsmeg",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1338"
    },
    settingsSection: {
      "base__styles.settingsSection": "base__styles.settingsSection",
      "marginTop-keoZOQ": "xib59rt",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1346"
    },
    settingsTitleRow: {
      "base__styles.settingsTitleRow": "base__styles.settingsTitleRow",
      "alignItems-kGNEyG": "x7a106z",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x1665zp3",
      "justifyContent-kjj79g": "x1qughib",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1349"
    },
    settingsSectionHeading: {
      "base__styles.settingsSectionHeading": "base__styles.settingsSectionHeading",
      "borderBottomColor-kL6WhQ": "x179k1d0",
      "borderBottomStyle-kfdmCh": "x1q0q8m5",
      "borderBottomWidth-kt9PQ7": "xso031l",
      "paddingBottom-kGO01o": "x1ug4tga",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1355"
    },
    settingsSectionTitle: {
      "base__styles.settingsSectionTitle": "base__styles.settingsSectionTitle",
      "fontFamily-kMv6JI": "x1s0bipz",
      "fontSize-kGuDYH": "xypbdpq",
      "fontWeight-k63SB2": "x1s688f",
      "margin-kogj98": "x1ghz6dp",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1361"
    },
    settingsSectionDescription: {
      "base__styles.settingsSectionDescription": "base__styles.settingsSectionDescription",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "x1cup61c",
      "lineHeight-kLWn49": "x1evy7pa",
      "margin-kogj98": "x1pz56wa",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1367"
    },
    settingsPreferenceRow: {
      "base__styles.settingsPreferenceRow": "base__styles.settingsPreferenceRow",
      "alignItems-kGNEyG": "x1cy8zhl",
      "borderBottomColor-kL6WhQ": "x1ws6nkb",
      "borderBottomStyle-kfdmCh": "x1q0q8m5",
      "borderBottomWidth-kt9PQ7": "xso031l",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x1665zp3",
      "justifyContent-kjj79g": "x1qughib",
      "padding-kmVPX3": "x1easoi4",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1373"
    },
    settingsPreferenceCopy: {
      "base__styles.settingsPreferenceCopy": "base__styles.settingsPreferenceCopy",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "x1nejdyq",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1384"
    },
    settingsPreferenceTitle: {
      "base__styles.settingsPreferenceTitle": "base__styles.settingsPreferenceTitle",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "x1jvydc1",
      "fontWeight-k63SB2": "x1s688f",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1389"
    },
    settingsPreferenceDescription: {
      "base__styles.settingsPreferenceDescription": "base__styles.settingsPreferenceDescription",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "x1cup61c",
      "lineHeight-kLWn49": "x1evy7pa",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1394"
    },
    settingsStatus: {
      "base__styles.settingsStatus": "base__styles.settingsStatus",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "minHeight-kAzted": "x1o1nzlu",
      "paddingTop-kLKAdn": "x889kno",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1399"
    },
    settingsStatusError: {
      "base__styles.settingsStatusError": "base__styles.settingsStatusError",
      "color-kMwMTN": "xhlxirx",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1406"
    },
    settingsDirectoryList: {
      "base__styles.settingsDirectoryList": "base__styles.settingsDirectoryList",
      "listStyle-kB88ic": "xe8uvvx",
      "margin-kogj98": "x1ghz6dp",
      "padding-kmVPX3": "x1717udv",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1409"
    },
    settingsDirectoryRow: {
      "base__styles.settingsDirectoryRow": "base__styles.settingsDirectoryRow",
      "alignItems-kGNEyG": "x6s0dn4",
      "borderBottomColor-kL6WhQ": "x1ws6nkb",
      "borderBottomStyle-kfdmCh": "x1q0q8m5",
      "borderBottomWidth-kt9PQ7": "xso031l",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x1c1vhfx",
      "justifyContent-kjj79g": "x1qughib",
      "padding-kmVPX3": "xwnq9z5",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1414"
    },
    settingsDirectoryCopy: {
      "base__styles.settingsDirectoryCopy": "base__styles.settingsDirectoryCopy",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "fontSize-kGuDYH": "x1cup61c",
      "gap-kOIVth": "x1jnr06f",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1424"
    },
    settingsEmptyState: {
      "base__styles.settingsEmptyState": "base__styles.settingsEmptyState",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "x1cup61c",
      "margin-kogj98": "xhv1u6h",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1431"
    },
    settingsQuietAction: {
      "base__styles.settingsQuietAction": "base__styles.settingsQuietAction",
      "backgroundColor-kWkggS": "xjbqb8w",
      "borderColor-kVAM5u": "x1yi43by",
      "borderRadius-kaIpWk": "x1lpxpf2",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xzam3hi",
      "cursor-kkrTdU": "x1ypdohk",
      "fontSize-kGuDYH": "xyeytgb",
      "marginTop-keoZOQ": "xw7yly9",
      "padding-kmVPX3": "x2lkgqm",
      "outline-kI3sdo": "xtyp3i9",
      "outlineOffset-kInvED": "x1hl8ikr",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1436"
    },
    providersWorkspaceSettings: {
      "base__styles.providersWorkspaceSettings": "base__styles.providersWorkspaceSettings",
      "borderBottomColor-kL6WhQ": "x1ws6nkb",
      "borderBottomStyle-kfdmCh": "x1q0q8m5",
      "borderBottomWidth-kt9PQ7": "xso031l",
      "borderTopColor-kLZC3w": "xxxrwdy",
      "borderTopStyle-kPef9Z": "x13fuv20",
      "borderTopWidth-kEafiO": "x178xt8z",
      "marginTop-keoZOQ": "x11fxgd9",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1450"
    },
    agentConfigToolbarSettings: {
      "base__styles.agentConfigToolbarSettings": "base__styles.agentConfigToolbarSettings",
      "marginTop-keoZOQ": "x11fxgd9",
      "padding-kmVPX3": "x61t7lx",
      "@media (max-width: 680px)_padding-kHPQXn": "x1yg537i",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1459"
    },
    agentConfigStateSettings: {
      "base__styles.agentConfigStateSettings": "base__styles.agentConfigStateSettings",
      "padding-kmVPX3": "xd5bbcq",
      "@media (max-width: 680px)_padding-kHPQXn": "xax5jb5",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1464"
    },
    agentConfigSafetySettings: {
      "base__styles.agentConfigSafetySettings": "base__styles.agentConfigSafetySettings",
      "padding-kmVPX3": "xp41m2r",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1468"
    },
    settingsTitleRowResponsive: {
      "base__styles.settingsTitleRowResponsive": "base__styles.settingsTitleRowResponsive",
      "@media (max-width: 680px)_alignItems-kXLlor": "xiavmr3",
      "@media (max-width: 680px)_flexDirection-kQmE7C": "x1nhm2qt",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1471"
    },
    accountSignInBody: {
      "base__styles.accountSignInBody": "base__styles.accountSignInBody",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "xmt3bw4",
      "padding-kmVPX3": "x1pj36xa",
      "@media (max-width: 680px)_padding-kHPQXn": "x12f4jx1",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1477"
    },
    accountAuthSection: {
      "base__styles.accountAuthSection": "base__styles.accountAuthSection",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "gap-kOIVth": "x1v2ro7d",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1484"
    },
    accountAuthCopy: {
      "base__styles.accountAuthCopy": "base__styles.accountAuthCopy",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "xz46xeh",
      "lineHeight-kLWn49": "x1jjo3f5",
      "margin-kogj98": "x1ghz6dp",
      "maxWidth-ks0D6T": "xiky8lt",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1489"
    },
    accountAuthCode: {
      "base__styles.accountAuthCode": "base__styles.accountAuthCode",
      "backgroundColor-kWkggS": "xq0kyp4",
      "borderBottomColor-kL6WhQ": "x1ws6nkb",
      "borderBottomStyle-kfdmCh": "x1q0q8m5",
      "borderBottomWidth-kt9PQ7": "xso031l",
      "borderTopColor-kLZC3w": "xxxrwdy",
      "borderTopStyle-kPef9Z": "x13fuv20",
      "borderTopWidth-kEafiO": "x178xt8z",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "x1j9xkj6",
      "padding-kmVPX3": "x1g8o3q3",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1496"
    },
    accountAuthCodeLabel: {
      "base__styles.accountAuthCodeLabel": "base__styles.accountAuthCodeLabel",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "xyeytgb",
      "fontWeight-k63SB2": "x19s9jnd",
      "letterSpacing-kb6lSQ": "x2ujxvm",
      "textTransform-kP9fke": "xtvhhri",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1508"
    },
    accountAuthCodeValue: {
      "base__styles.accountAuthCodeValue": "base__styles.accountAuthCodeValue",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "xg94x5c",
      "fontSize-kGuDYH": "x1zanm3",
      "fontVariantNumeric-kcqcaj": "xss6m8b",
      "fontWeight-k63SB2": "x1xlr1w8",
      "letterSpacing-kb6lSQ": "x9pfba7",
      "lineHeight-kLWn49": "x1159mfc",
      "overflowWrap-kHjlTd": "xj0a0fe",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1515"
    },
    accountAuthCodeHint: {
      "base__styles.accountAuthCodeHint": "base__styles.accountAuthCodeHint",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "x1cup61c",
      "lineHeight-kLWn49": "x1evy7pa",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1525"
    },
    accountEmailLabel: {
      "base__styles.accountEmailLabel": "base__styles.accountEmailLabel",
      "color-kMwMTN": "xzam3hi",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "fontSize-kGuDYH": "x1cup61c",
      "fontWeight-k63SB2": "x19s9jnd",
      "gap-kOIVth": "x1j9xkj6",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1530"
    },
    accountEmailInput: {
      "base__styles.accountEmailInput": "base__styles.accountEmailInput",
      "appearance-kysU6D": "xjyslct",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x1yi43by x3tvqdy",
      "borderRadius-kaIpWk": "x1lpxpf2",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "xjb2p0i",
      "fontSize-kGuDYH": "x1g2vprg",
      "lineHeight-kLWn49": "x1xfvgam",
      "outline-kI3sdo": "xtyp3i9",
      "outlineOffset-kInvED": "x1hl8ikr",
      "padding-kmVPX3": "x1u325tb",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1538"
    },
    accountPrimaryButton: {
      "base__styles.accountPrimaryButton": "base__styles.accountPrimaryButton",
      "appearance-kysU6D": "xjyslct",
      "backgroundColor-kWkggS": "xisamgg x19dtda0",
      "borderColor-kVAM5u": "x1kqwip6",
      "borderRadius-kaIpWk": "x1lpxpf2",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "x8qahuj",
      "cursor-kkrTdU": "x1ypdohk x1s07b3s",
      "fontFamily-kMv6JI": "xjb2p0i",
      "fontSize-kGuDYH": "xz46xeh",
      "fontWeight-k63SB2": "x19s9jnd",
      "opacity-kSiTet": "x193m67k",
      "outline-kI3sdo": "xtyp3i9",
      "outlineOffset-kInvED": "x1hl8ikr",
      "padding-kmVPX3": "x1a3vvx8",
      "textAlign-k9WMMc": "x2b8uid",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1554"
    },
    accountSecondaryButton: {
      "base__styles.accountSecondaryButton": "base__styles.accountSecondaryButton",
      "appearance-kysU6D": "xjyslct",
      "backgroundColor-kWkggS": "xjbqb8w x1ylul73",
      "borderColor-kVAM5u": "x1yi43by",
      "borderRadius-kaIpWk": "x1lpxpf2",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xzam3hi",
      "cursor-kkrTdU": "x1ypdohk",
      "fontFamily-kMv6JI": "xjb2p0i",
      "fontSize-kGuDYH": "xz46xeh",
      "fontWeight-k63SB2": "x1s688f",
      "outline-kI3sdo": "xtyp3i9",
      "outlineOffset-kInvED": "x1hl8ikr",
      "padding-kmVPX3": "x1a3vvx8",
      "textAlign-k9WMMc": "x2b8uid",
      "textDecoration-kybGjl": "x1hl2dhg",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1572"
    },
    accountAuthDivider: {
      "base__styles.accountAuthDivider": "base__styles.accountAuthDivider",
      "alignItems-kGNEyG": "x6s0dn4",
      "color-kMwMTN": "xo854b3",
      "display-k1xSpc": "xrvj5dj",
      "fontSize-kGuDYH": "xyeytgb",
      "gap-kOIVth": "x1v2ro7d",
      "gridTemplateColumns-kumcoG": "xa329vc",
      "textTransform-kP9fke": "xtvhhri",
      "::before_backgroundColor-kLkRvE": "xmkm4pk",
      "::before_content-kgeoSG": "x1cpjm7i",
      "::before_height-kgzTxl": "xy80zi5",
      "::after_backgroundColor-ks3ayO": "xkeczqp",
      "::after_content-k5JduY": "x1s928wv",
      "::after_height-k4zj60": "xcock1l",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1590"
    },
    accountAuthStatus: {
      "base__styles.accountAuthStatus": "base__styles.accountAuthStatus",
      "backgroundColor-kWkggS": "x1ahhr0g",
      "borderLeftColor-kaZRDh": "x10yqhqv",
      "borderLeftStyle-k4WBpm": "x19ypqd9",
      "borderLeftWidth-kZ1KPB": "x1vo0akb",
      "color-kMwMTN": "x4j61rs",
      "fontSize-kGuDYH": "x1cup61c",
      "fontWeight-k63SB2": "xh88oxj",
      "lineHeight-kLWn49": "x1evy7pa",
      "margin-kogj98": "x1ghz6dp",
      "padding-kmVPX3": "xg95sts",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1601"
    },
    accountAuthError: {
      "base__styles.accountAuthError": "base__styles.accountAuthError",
      "backgroundColor-kWkggS": "xdknhm1",
      "borderLeftColor-kaZRDh": "x13jfwjv",
      "borderLeftStyle-k4WBpm": "x19ypqd9",
      "borderLeftWidth-kZ1KPB": "x1vo0akb",
      "color-kMwMTN": "xhlxirx",
      "fontSize-kGuDYH": "x1cup61c",
      "fontWeight-k63SB2": "xh88oxj",
      "lineHeight-kLWn49": "x1evy7pa",
      "margin-kogj98": "x1ghz6dp",
      "padding-kmVPX3": "xg95sts",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1613"
    },
    learningSurface: {
      "base__styles.learningSurface": "base__styles.learningSurface",
      "backgroundColor-kWkggS": "x1ttc42c",
      "boxSizing-kB7OPa": "x9f619",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "x43irar",
      "minHeight-kAzted": "x1us19tq",
      "padding-kmVPX3": "x1xak7tr",
      "width-kzqmXN": "xh8yej3",
      "@media (max-width: 620px)_padding-kgOAIo": "x1p2rqnd",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1625"
    },
    learningShellPlaybookFrame: {
      "base__styles.learningShellPlaybookFrame": "base__styles.learningShellPlaybookFrame",
      "height-kZKoxP": "x1895a15",
      "minHeight-kAzted": "x2lwn1j",
      "overflow-kVQacm": "xb3r6kr",
      "width-kzqmXN": "xh8yej3",
      "@media (max-width: 620px)_height-kt61xu": "x1ffk8ti",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1637"
    },
    learningSurfaceEmbedded: {
      "base__styles.learningSurfaceEmbedded": "base__styles.learningSurfaceEmbedded",
      "backgroundColor-kWkggS": "xjbqb8w",
      "minHeight-kAzted": "x65nank",
      "padding-kmVPX3": "x1717udv",
      "@media (max-width: 620px)_padding-kgOAIo": "xonot5l",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1646"
    },
    learningSurfaceCollapsed: {
      "base__styles.learningSurfaceCollapsed": "base__styles.learningSurfaceCollapsed",
      "height-kZKoxP": "x5yr21d",
      "minHeight-kAzted": "x2lwn1j",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1656"
    },
    learningQuestionCollapsedBar: {
      "base__styles.learningQuestionCollapsedBar": "base__styles.learningQuestionCollapsedBar",
      "alignItems-kGNEyG": "x6s0dn4",
      "appearance-kysU6D": "xjyslct",
      "backgroundColor-kWkggS": "xbfg7vj x1ylul73",
      "borderStyle-ksu8eU": "xng3xce",
      "color-kMwMTN": "xzam3hi",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "xrvj5dj",
      "fontFamily-kMv6JI": "x43irar",
      "gap-kOIVth": "x1v2ro7d",
      "gridTemplateColumns-kumcoG": "xl99j4w",
      "height-kZKoxP": "x5yr21d",
      "outline-kI3sdo": "xtyp3i9",
      "outlineOffset-kInvED": "x1v57pqu",
      "padding-kmVPX3": "xxsrz4m",
      "textAlign-k9WMMc": "xdpxx8g",
      "width-kzqmXN": "xh8yej3",
      "@media (max-width: 620px)_gap-kVFXmG": "x1bqk71f",
      "@media (max-width: 620px)_padding-kgOAIo": "xtcmimr",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1660"
    },
    learningQuestionCollapsedLabel: {
      "base__styles.learningQuestionCollapsedLabel": "base__styles.learningQuestionCollapsedLabel",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "fontWeight-k63SB2": "xuv8nkb",
      "letterSpacing-kb6lSQ": "x9pfba7",
      "textTransform-kP9fke": "xtvhhri",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1682"
    },
    learningQuestionCollapsedText: {
      "base__styles.learningQuestionCollapsedText": "base__styles.learningQuestionCollapsedText",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "x1cup61c",
      "overflow-kVQacm": "xb3r6kr",
      "textOverflow-kg5iWk": "xlyipyv",
      "whiteSpace-khDVqt": "xuxw1ft",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1689"
    },
    learningQuestionCollapsedAction: {
      "base__styles.learningQuestionCollapsedAction": "base__styles.learningQuestionCollapsedAction",
      "color-kMwMTN": "x4j61rs",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "fontStyle-kKX8nH": "x1j61x8r",
      "fontWeight-k63SB2": "x1t8wntd",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1696"
    },
    learningQuestionSheet: {
      "base__styles.learningQuestionSheet": "base__styles.learningQuestionSheet",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x1yi43by",
      "borderRadius-kaIpWk": "x1a8t66s",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "boxShadow-kGVxlE": "x8oath",
      "boxSizing-kB7OPa": "x9f619",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "x1jaupxr",
      "margin-kogj98": "x19bbpc0",
      "maxWidth-ks0D6T": "x1xr5p7o",
      "padding-kmVPX3": "x100elos",
      "@media (max-width: 620px)_gap-kVFXmG": "x1o229ly",
      "@media (max-width: 620px)_padding-kgOAIo": "xj6af7i",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1703"
    },
    learningQuestionSheetEmbedded: {
      "base__styles.learningQuestionSheetEmbedded": "base__styles.learningQuestionSheetEmbedded",
      "backgroundColor-kWkggS": "xjbqb8w",
      "borderRadius-kaIpWk": "x2u8bby",
      "borderStyle-ksu8eU": "xng3xce",
      "boxShadow-kGVxlE": "x1gnnqk1",
      "gap-kOIVth": "xxhr3t",
      "maxWidth-ks0D6T": "x1x1rfll",
      "padding-kmVPX3": "x2ep2wx",
      "@media (max-width: 620px)_padding-kgOAIo": "xonot5l",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1723"
    },
    learningWorksheet: {
      "base__styles.learningWorksheet": "base__styles.learningWorksheet",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "x184kf0g",
      "margin-kogj98": "x19bbpc0",
      "maxWidth-ks0D6T": "x17q2glr",
      "width-kzqmXN": "xh8yej3",
      "@media (max-width: 620px)_gap-kVFXmG": "x1mc28i4",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1735"
    },
    learningWorksheetEmbedded: {
      "base__styles.learningWorksheetEmbedded": "base__styles.learningWorksheetEmbedded",
      "maxWidth-ks0D6T": "xapjn7j",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1747"
    },
    learningQuestionSheetCollapsed: {
      "base__styles.learningQuestionSheetCollapsed": "base__styles.learningQuestionSheetCollapsed",
      "display-k1xSpc": "x1s85apg",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1750"
    },
    learningQuestionHeader: {
      "base__styles.learningQuestionHeader": "base__styles.learningQuestionHeader",
      "alignItems-kGNEyG": "x7a106z",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "x184kf0g",
      "gridTemplateColumns-kumcoG": "xxfwaov",
      "@media (max-width: 620px)_gap-kVFXmG": "x1uybn2p",
      "@media (max-width: 620px)_gridTemplateColumns-kIS5WH": "xbywfz2",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1753"
    },
    learningQuestionHeaderEmbedded: {
      "base__styles.learningQuestionHeaderEmbedded": "base__styles.learningQuestionHeaderEmbedded",
      "gap-kOIVth": "xcu8gk1",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1763"
    },
    learningStem: {
      "base__styles.learningStem": "base__styles.learningStem",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "x168ap1u",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1768"
    },
    learningStemBody: {
      "base__styles.learningStemBody": "base__styles.learningStemBody",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "x1g2vprg",
      "fontWeight-k63SB2": "x1d0bnvh",
      "lineHeight-kLWn49": "xsm23h4",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1772"
    },
    learningStemParagraph: {
      "base__styles.learningStemParagraph": "base__styles.learningStemParagraph",
      "margin-kogj98": "x1obbysu",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1779"
    },
    learningTitle: {
      "base__styles.learningTitle": "base__styles.learningTitle",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "xp1lk8",
      "fontWeight-k63SB2": "xvdv984",
      "letterSpacing-kb6lSQ": "x1w69ole",
      "lineHeight-kLWn49": "xwjakf3",
      "margin-kogj98": "x1ghz6dp",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1782"
    },
    learningTitleEmbedded: {
      "base__styles.learningTitleEmbedded": "base__styles.learningTitleEmbedded",
      "fontSize-kGuDYH": "xwsyq91",
      "letterSpacing-kb6lSQ": "x1lg07ej",
      "lineHeight-kLWn49": "x1xfvgam",
      "@media (max-width: 620px)_fontSize-kZ2bRv": "xblkus9",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1791"
    },
    learningContext: {
      "base__styles.learningContext": "base__styles.learningContext",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "xz46xeh",
      "lineHeight-kLWn49": "x11m8ghp",
      "margin-kogj98": "x108lf0y",
      "maxWidth-ks0D6T": "xkyadst",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1799"
    },
    learningStatus: {
      "base__styles.learningStatus": "base__styles.learningStatus",
      "backgroundColor-kWkggS": "xjbqb8w",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderRadius-kaIpWk": "xnazypp",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "fontWeight-k63SB2": "x130hnu7",
      "letterSpacing-kb6lSQ": "x1mp0uf0",
      "padding-kmVPX3": "x11m1d50",
      "whiteSpace-khDVqt": "xuxw1ft",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1806"
    },
    learningStatusError: {
      "base__styles.learningStatusError": "base__styles.learningStatusError",
      "backgroundColor-kWkggS": "xdknhm1",
      "borderColor-kVAM5u": "x3unyxx",
      "color-kMwMTN": "xhlxirx",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1820"
    },
    learningStatusSubmitted: {
      "base__styles.learningStatusSubmitted": "base__styles.learningStatusSubmitted",
      "backgroundColor-kWkggS": "x1ahhr0g",
      "borderColor-kVAM5u": "x1kqwip6",
      "color-kMwMTN": "x4j61rs",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1825"
    },
    learningOptions: {
      "base__styles.learningOptions": "base__styles.learningOptions",
      "borderTopColor-kLZC3w": "xxxrwdy",
      "borderTopStyle-kPef9Z": "x13fuv20",
      "borderTopWidth-kEafiO": "x178xt8z",
      "display-k1xSpc": "xrvj5dj",
      "margin-kogj98": "x1ghz6dp",
      "minWidth-k7Eaqz": "xeuugli",
      "padding-kmVPX3": "x1717udv",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1832"
    },
    learningLegend: {
      "base__styles.learningLegend": "base__styles.learningLegend",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "fontWeight-k63SB2": "x130hnu7",
      "letterSpacing-kb6lSQ": "x1mp0uf0",
      "marginBottom-k1K539": "xy9ntft",
      "padding-kmVPX3": "x1717udv",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1842"
    },
    learningLegendEmbedded: {
      "base__styles.learningLegendEmbedded": "base__styles.learningLegendEmbedded",
      "marginBottom-k1K539": "x1pslk5r",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1851"
    },
    learningOption: {
      "base__styles.learningOption": "base__styles.learningOption",
      "alignItems-kGNEyG": "x1pha0wt",
      "backgroundColor-kWkggS": "xjbqb8w x1ylul73",
      "borderBottomColor-kL6WhQ": "x1ws6nkb",
      "borderBottomStyle-kfdmCh": "x1q0q8m5",
      "borderBottomWidth-kt9PQ7": "xso031l",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "x168ap1u",
      "gridTemplateColumns-kumcoG": "x1otrvri",
      "minHeight-kAzted": "x1gg8mnh",
      "padding-kmVPX3": "x1ib2xqu",
      "transitionDuration-kIyJzY": "xcfkz4t",
      "transitionProperty-k1ekBW": "x106061f",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1854"
    },
    learningOptionEmbedded: {
      "base__styles.learningOptionEmbedded": "base__styles.learningOptionEmbedded",
      "padding-kmVPX3": "x14kocc0",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1871"
    },
    learningOptionUnknown: {
      "base__styles.learningOptionUnknown": "base__styles.learningOptionUnknown",
      "color-kMwMTN": "xo854b3",
      "fontStyle-kKX8nH": "x1k4tb9n",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1874"
    },
    learningOptionSelected: {
      "base__styles.learningOptionSelected": "base__styles.learningOptionSelected",
      "backgroundColor-kWkggS": "x1ahhr0g",
      "boxShadow-kGVxlE": "x1ioc31d",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1878"
    },
    learningOptionReadOnly: {
      "base__styles.learningOptionReadOnly": "base__styles.learningOptionReadOnly",
      "cursor-kkrTdU": "xt0e3qv",
      "opacity-kSiTet": "xf9vgkq",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1882"
    },
    learningOptionInput: {
      "base__styles.learningOptionInput": "base__styles.learningOptionInput",
      "height-kZKoxP": "xjm9jq1",
      "opacity-kSiTet": "xg01cxk",
      "pointerEvents-kfzvcC": "x47corl",
      "position-kVAEAm": "x10l6tqk",
      "width-kzqmXN": "x1i1rx1s",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1886"
    },
    learningOptionLetter: {
      "base__styles.learningOptionLetter": "base__styles.learningOptionLetter",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "fontWeight-k63SB2": "x130hnu7",
      "letterSpacing-kb6lSQ": "x1mp0uf0",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1893"
    },
    learningOptionLetterSelected: {
      "base__styles.learningOptionLetterSelected": "base__styles.learningOptionLetterSelected",
      "color-kMwMTN": "x4j61rs",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1900"
    },
    learningOptionCopy: {
      "base__styles.learningOptionCopy": "base__styles.learningOptionCopy",
      "display-k1xSpc": "xrvj5dj",
      "fontSize-kGuDYH": "xz46xeh",
      "fontWeight-k63SB2": "x1d0bnvh",
      "gap-kOIVth": "x1i5ola1",
      "lineHeight-kLWn49": "x1xf0c2t",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1903"
    },
    learningOptionParagraph: {
      "base__styles.learningOptionParagraph": "base__styles.learningOptionParagraph",
      "margin-kogj98": "x1ghz6dp",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1913"
    },
    learningConfidenceGroup: {
      "base__styles.learningConfidenceGroup": "base__styles.learningConfidenceGroup",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "x1baocgg",
      "margin-kogj98": "x1ghz6dp",
      "padding-kmVPX3": "x1717udv",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1916"
    },
    learningConfidenceScale: {
      "base__styles.learningConfidenceScale": "base__styles.learningConfidenceScale",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderRadius-kaIpWk": "x1lpxpf2",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "display-k1xSpc": "x78zum5",
      "overflow-kVQacm": "xb3r6kr",
      "width-kzqmXN": "xh8yej3",
      "maxWidth-ks0D6T": "x1va8c73",
      "@media (max-width: 420px)_maxWidth-kUjQFW": "x1leknkq",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1926"
    },
    learningConfidenceScaleEmbedded: {
      "base__styles.learningConfidenceScaleEmbedded": "base__styles.learningConfidenceScaleEmbedded",
      "maxWidth-ks0D6T": "xw5ewwj",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1943"
    },
    learningConfidenceItem: {
      "base__styles.learningConfidenceItem": "base__styles.learningConfidenceItem",
      "appearance-kysU6D": "xjyslct",
      "backgroundColor-kWkggS": "xbfg7vj x1ylul73 xu4ns19",
      "borderColor-kVAM5u": "x3m1fhv x42b5cn",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "x1m14pf6",
      "color-kMwMTN": "xo854b3 xj3e9my",
      "cursor-kkrTdU": "x1ypdohk",
      "fontFamily-kMv6JI": "x43irar",
      "flex-kUk6DE": "x98rzlu",
      "fontSize-kGuDYH": "x1cup61c",
      "fontWeight-k63SB2": "xujcg47",
      "minHeight-kAzted": "xu97haq",
      "outline-kI3sdo": "xtyp3i9",
      "outlineOffset-kInvED": "x2ssjo2",
      "padding-kmVPX3": "xo9ii7c",
      "textAlign-k9WMMc": "x2b8uid",
      ":first-child_borderLeftWidth-knGdWL": "x1e5dqpa",
      "[data-disabled]_cursor-k7V0jq": "x1j1ks5o",
      "[data-disabled]_opacity-kncrQb": "x1os7ok8",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1946"
    },
    learningConfidenceItemEmbedded: {
      "base__styles.learningConfidenceItemEmbedded": "base__styles.learningConfidenceItemEmbedded",
      "fontSize-kGuDYH": "x18xktdw",
      "minHeight-kAzted": "x1rz828m",
      "padding-kmVPX3": "x129j53i",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1976"
    },
    learningThinking: {
      "base__styles.learningThinking": "base__styles.learningThinking",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "x1i5ola1",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1981"
    },
    learningThinkingInput: {
      "base__styles.learningThinkingInput": "base__styles.learningThinkingInput",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderRadius-kaIpWk": "x1lpxpf2",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "boxSizing-kB7OPa": "x9f619",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "x43irar",
      "fontSize-kGuDYH": "xz46xeh",
      "lineHeight-kLWn49": "xsm23h4",
      "minHeight-kAzted": "xefclja",
      "outline-kI3sdo": "xtyp3i9",
      "outlineOffset-kInvED": "x1y3gkto",
      "padding-kmVPX3": "xfg5ibo",
      "resize-kHenm0": "x288g5",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:1985"
    },
    learningThinkingInputEmbedded: {
      "base__styles.learningThinkingInputEmbedded": "base__styles.learningThinkingInputEmbedded",
      "minHeight-kAzted": "x8nclml",
      "padding-kmVPX3": "xaqiuiy",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2003"
    },
    learningQuestionFooter: {
      "base__styles.learningQuestionFooter": "base__styles.learningQuestionFooter",
      "alignItems-kGNEyG": "x6s0dn4",
      "borderTopColor-kLZC3w": "xxxrwdy",
      "borderTopStyle-kPef9Z": "x13fuv20",
      "borderTopWidth-kEafiO": "x178xt8z",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "xcu8gk1",
      "justifyContent-kjj79g": "x1qughib",
      "paddingTop-kLKAdn": "x1887k6o",
      "@media (max-width: 520px)_alignItems-k6A0rF": "xb9rh02",
      "@media (max-width: 520px)_flexDirection-kC1uMW": "x1yp3roa",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2007"
    },
    learningQuestionFooterEmbedded: {
      "base__styles.learningQuestionFooterEmbedded": "base__styles.learningQuestionFooterEmbedded",
      "gap-kOIVth": "x168ap1u",
      "paddingTop-kLKAdn": "x1887k6o",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2021"
    },
    learningActionGroup: {
      "base__styles.learningActionGroup": "base__styles.learningActionGroup",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x168ap1u",
      "justifyContent-kjj79g": "x13a6bvl",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2025"
    },
    learningShortcutHint: {
      "base__styles.learningShortcutHint": "base__styles.learningShortcutHint",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "letterSpacing-kb6lSQ": "x1mp0uf0",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2031"
    },
    learningValidation: {
      "base__styles.learningValidation": "base__styles.learningValidation",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "x1cup61c",
      "lineHeight-kLWn49": "x1u9v6ox",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2037"
    },
    learningValidationError: {
      "base__styles.learningValidationError": "base__styles.learningValidationError",
      "color-kMwMTN": "xhlxirx",
      "fontWeight-k63SB2": "x1im5e5j",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2042"
    },
    learningReview: {
      "base__styles.learningReview": "base__styles.learningReview",
      "backgroundColor-kWkggS": "xq0kyp4",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "x168ap1u",
      "padding-kmVPX3": "xmasfez",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2048"
    },
    learningReviewRow: {
      "base__styles.learningReviewRow": "base__styles.learningReviewRow",
      "alignItems-kGNEyG": "x1pha0wt",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "x18e8hzk",
      "gridTemplateColumns-kumcoG": "x1fhcr8",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2057"
    },
    learningReviewLabel: {
      "base__styles.learningReviewLabel": "base__styles.learningReviewLabel",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "fontWeight-k63SB2": "x130hnu7",
      "letterSpacing-kb6lSQ": "x1mp0uf0",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2063"
    },
    learningReviewValue: {
      "base__styles.learningReviewValue": "base__styles.learningReviewValue",
      "color-kMwMTN": "xzam3hi",
      "display-k1xSpc": "xrvj5dj",
      "fontSize-kGuDYH": "xz46xeh",
      "gap-kOIVth": "x1i5ola1",
      "lineHeight-kLWn49": "x1xf0c2t",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2070"
    },
    learningReviewChoice: {
      "base__styles.learningReviewChoice": "base__styles.learningReviewChoice",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "x168ap1u",
      "gridTemplateColumns-kumcoG": "x1qpdrs7",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2078"
    },
    learningReviewChoiceLetter: {
      "base__styles.learningReviewChoiceLetter": "base__styles.learningReviewChoiceLetter",
      "color-kMwMTN": "x4j61rs",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "fontWeight-k63SB2": "x130hnu7",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2083"
    },
    learningFeedback: {
      "base__styles.learningFeedback": "base__styles.learningFeedback",
      "borderTopColor-kLZC3w": "xxxrwdy",
      "borderTopStyle-kPef9Z": "x13fuv20",
      "borderTopWidth-kEafiO": "x178xt8z",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "x883omv",
      "paddingTop-kLKAdn": "xyinxu5",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2089"
    },
    learningFeedbackAnswer: {
      "base__styles.learningFeedbackAnswer": "base__styles.learningFeedbackAnswer",
      "alignItems-kGNEyG": "x1pha0wt",
      "display-k1xSpc": "x78zum5",
      "flexWrap-kwnvtZ": "x1a02dak",
      "gap-kOIVth": "x167g77z",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2097"
    },
    learningFeedbackWhy: {
      "base__styles.learningFeedbackWhy": "base__styles.learningFeedbackWhy",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "x1cup61c",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2103"
    },
    learningFeedbackWhyTrigger: {
      "base__styles.learningFeedbackWhyTrigger": "base__styles.learningFeedbackWhyTrigger",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "xjbqb8w",
      "borderStyle-ksu8eU": "xng3xce",
      "color-kMwMTN": "xo854b3",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x3nfvp2",
      "fontFamily-kMv6JI": "xjb2p0i",
      "fontSize-kGuDYH": "x1cup61c",
      "gap-kOIVth": "x17d4w8g",
      "outline-kI3sdo": "xtyp3i9",
      "padding-kmVPX3": "x1717udv",
      "textDecoration-kybGjl": "x1bvjpef",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2107"
    },
    learningFeedbackWhyBody: {
      "base__styles.learningFeedbackWhyBody": "base__styles.learningFeedbackWhyBody",
      "color-kMwMTN": "xzam3hi",
      "marginTop-keoZOQ": "x1xmf6yo",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2121"
    },
    learningGraphCanvas: {
      "base__styles.learningGraphCanvas": "base__styles.learningGraphCanvas",
      "boxSizing-kB7OPa": "x9f619",
      "margin-kogj98": "x19bbpc0",
      "maxWidth-ks0D6T": "x1x1rfll",
      "position-kVAEAm": "x1n2onr6",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2125"
    },
    learningGraphEdges: {
      "base__styles.learningGraphEdges": "base__styles.learningGraphEdges",
      "fill-kDwRjp": "xbh8q5q",
      "left-kbCHJM": "xu96u03",
      "position-kVAEAm": "x10l6tqk",
      "stroke-kjVXCG": "xm4yi0s",
      "strokeLinecap-kU5bRw": "x1owpc8m",
      "strokeWidth-kfJifR": "x8pzrqk",
      "top-k87sOh": "x13vifvy",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2131"
    },
    learningPlanNode: {
      "base__styles.learningPlanNode": "base__styles.learningPlanNode",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderRadius-kaIpWk": "x1lpxpf2",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "boxSizing-kB7OPa": "x9f619",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "x17d4w8g",
      "padding-kmVPX3": "x1gnqi22",
      "position-kVAEAm": "x10l6tqk",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2140"
    },
    learningPlanNodeVisited: {
      "base__styles.learningPlanNodeVisited": "base__styles.learningPlanNodeVisited",
      "backgroundColor-kWkggS": "xq0kyp4",
      "borderColor-kVAM5u": "x1yi43by",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2152"
    },
    learningPlanNodeCurrent: {
      "base__styles.learningPlanNodeCurrent": "base__styles.learningPlanNodeCurrent",
      "backgroundColor-kWkggS": "x1ahhr0g",
      "borderColor-kVAM5u": "x1kqwip6",
      "boxShadow-kGVxlE": "xzi6u2n",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2156"
    },
    learningPlanNodeUpcoming: {
      "base__styles.learningPlanNodeUpcoming": "base__styles.learningPlanNodeUpcoming",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x3m1fhv",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2161"
    },
    learningPlanNodeState: {
      "base__styles.learningPlanNodeState": "base__styles.learningPlanNodeState",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "x18xktdw",
      "fontWeight-k63SB2": "xvdv984",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2165"
    },
    learningPlanWorkspace: {
      "base__styles.learningPlanWorkspace": "base__styles.learningPlanWorkspace",
      "backgroundColor-kWkggS": "x1ttc42c",
      "color-kMwMTN": "xzam3hi",
      "display-k1xSpc": "xrvj5dj",
      "fontFamily-kMv6JI": "x43irar",
      "gridTemplateRows-k9llMU": "xmptp1t",
      "height-kZKoxP": "x1895a15",
      "minHeight-kAzted": "x137vrcb",
      "overflow-kVQacm": "xb3r6kr",
      "position-kVAEAm": "x1n2onr6",
      "width-kzqmXN": "xh8yej3",
      "@media (max-width: 620px)_gridTemplateRows-k7aZJH": "x16mwns0",
      "@media (max-width: 620px)_height-kt61xu": "x1ffk8ti",
      "@media (max-width: 620px)_minHeight-kYIKP1": "xczzhld",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2170"
    },
    learningPlanWorkspaceTopbar: {
      "base__styles.learningPlanWorkspaceTopbar": "base__styles.learningPlanWorkspaceTopbar",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderBottomColor-kL6WhQ": "xu964pa",
      "borderBottomStyle-kfdmCh": "x1q0q8m5",
      "borderBottomWidth-kt9PQ7": "xso031l",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "xaobbuh",
      "justifyContent-kjj79g": "x1qughib",
      "padding-kmVPX3": "xz3mz2r",
      "@media (max-width: 620px)_padding-kgOAIo": "x1ti6hlm",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2187"
    },
    learningPlanWorkspaceBrand: {
      "base__styles.learningPlanWorkspaceBrand": "base__styles.learningPlanWorkspaceBrand",
      "alignItems-kGNEyG": "x1pha0wt",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x883omv",
      "minWidth-k7Eaqz": "xeuugli",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2199"
    },
    learningPlanStatusTrigger: {
      "base__styles.learningPlanStatusTrigger": "base__styles.learningPlanStatusTrigger",
      "alignItems-kGNEyG": "x6s0dn4",
      "appearance-kysU6D": "xjyslct",
      "backgroundColor-kWkggS": "xq0kyp4 x6p8pi0 x75kqwh",
      "borderColor-kVAM5u": "x1yi43by x9jxia6 x1uh3dj1",
      "borderRadius-kaIpWk": "xnazypp",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xzam3hi",
      "cursor-kkrTdU": "x1ypdohk x1s07b3s",
      "display-k1xSpc": "x78zum5",
      "fontFamily-kMv6JI": "x43irar",
      "fontSize-kGuDYH": "x18xktdw",
      "gap-kOIVth": "x883omv",
      "minHeight-kAzted": "xu0aao5",
      "outline-kI3sdo": "xtyp3i9",
      "outlineOffset-kInvED": "x1hl8ikr",
      "padding-kmVPX3": "x1arfzav",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2205"
    },
    learningPlanStatusTriggerCompact: {
      "base__styles.learningPlanStatusTriggerCompact": "base__styles.learningPlanStatusTriggerCompact",
      "flex-kUk6DE": "x3psx0u",
      "gap-kOIVth": "x1jnr06f",
      "minHeight-kAzted": "xu97haq",
      "padding-kmVPX3": "x8h5oo0",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2224"
    },
    learningPlanStatusIdentity: {
      "base__styles.learningPlanStatusIdentity": "base__styles.learningPlanStatusIdentity",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x1j9xkj6",
      "whiteSpace-khDVqt": "xuxw1ft",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2230"
    },
    learningPlanStatusDot: {
      "base__styles.learningPlanStatusDot": "base__styles.learningPlanStatusDot",
      "backgroundColor-kWkggS": "xisamgg",
      "borderRadius-kaIpWk": "x1rlkpou",
      "height-kZKoxP": "xols6we",
      "width-kzqmXN": "x1v4s8kt",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2236"
    },
    learningPlanStatusCurrent: {
      "base__styles.learningPlanStatusCurrent": "base__styles.learningPlanStatusCurrent",
      "borderLeftColor-kaZRDh": "x1hc7a2l",
      "borderLeftStyle-k4WBpm": "x19ypqd9",
      "borderLeftWidth-kZ1KPB": "xe0pwq",
      "color-kMwMTN": "xo854b3",
      "paddingLeft-kE3dHu": "x1lqa7cf",
      "@media (max-width: 620px)_display-kBS8Yz": "xijj5j7",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2242"
    },
    learningPlanStatusDetailCompact: {
      "base__styles.learningPlanStatusDetailCompact": "base__styles.learningPlanStatusDetailCompact",
      "display-k1xSpc": "x1s85apg",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2250"
    },
    learningPlanStatusCurrentCompact: {
      "base__styles.learningPlanStatusCurrentCompact": "base__styles.learningPlanStatusCurrentCompact",
      "display-k1xSpc": "x1s85apg",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2251"
    },
    learningPlanWorkspaceConversation: {
      "base__styles.learningPlanWorkspaceConversation": "base__styles.learningPlanWorkspaceConversation",
      "alignContent-kfiyM8": "x10ukxgv",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "xmt3bw4",
      "margin-kogj98": "x19bbpc0",
      "maxWidth-ks0D6T": "x18k543f",
      "overflow-kVQacm": "xysyzu8",
      "padding-kmVPX3": "x25f865",
      "width-kzqmXN": "xh8yej3",
      "@media (max-width: 620px)_gap-kVFXmG": "x81lt4",
      "@media (max-width: 620px)_padding-kgOAIo": "xc5zvtr",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2252"
    },
    learningPlanHistoryMarker: {
      "base__styles.learningPlanHistoryMarker": "base__styles.learningPlanHistoryMarker",
      "borderBottomColor-kL6WhQ": "x1ws6nkb",
      "borderBottomStyle-kfdmCh": "x1q0q8m5",
      "borderBottomWidth-kt9PQ7": "xso031l",
      "display-k1xSpc": "x78zum5",
      "justifyContent-kjj79g": "xl56j7k",
      "paddingBottom-kGO01o": "x1g2khh7",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2263"
    },
    learningPlanHistoryStrip: {
      "base__styles.learningPlanHistoryStrip": "base__styles.learningPlanHistoryStrip",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "xq0kyp4",
      "borderBottomColor-kL6WhQ": "x1ws6nkb",
      "borderBottomStyle-kfdmCh": "x1q0q8m5",
      "borderBottomWidth-kt9PQ7": "xso031l",
      "display-k1xSpc": "x78zum5",
      "flex-kUk6DE": "x7pok3w",
      "justifyContent-kjj79g": "xl56j7k",
      "minHeight-kAzted": "x7hwdi7",
      "padding-kmVPX3": "x1osfv4n",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2271"
    },
    learningPlanPhaseMarkers: {
      "base__styles.learningPlanPhaseMarkers": "base__styles.learningPlanPhaseMarkers",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x1j9xkj6",
      "listStyle-kB88ic": "xe8uvvx",
      "margin-kogj98": "x1ghz6dp",
      "padding-kmVPX3": "x1717udv",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2283"
    },
    learningPlanPhaseMarker: {
      "base__styles.learningPlanPhaseMarker": "base__styles.learningPlanPhaseMarker",
      "alignItems-kGNEyG": "x6s0dn4",
      "color-kMwMTN": "xo854b3",
      "display-k1xSpc": "x78zum5",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "fontWeight-k63SB2": "x18ab760",
      "gap-kOIVth": "x1nejdyq",
      "letterSpacing-kb6lSQ": "x1vyo3qp",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2291"
    },
    learningPlanPhaseMarkerVisited: {
      "base__styles.learningPlanPhaseMarkerVisited": "base__styles.learningPlanPhaseMarkerVisited",
      "color-kMwMTN": "xzam3hi",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2301"
    },
    learningPlanPhaseMarkerCurrent: {
      "base__styles.learningPlanPhaseMarkerCurrent": "base__styles.learningPlanPhaseMarkerCurrent",
      "color-kMwMTN": "x4j61rs",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2302"
    },
    learningPlanPhaseMarkerUpcoming: {
      "base__styles.learningPlanPhaseMarkerUpcoming": "base__styles.learningPlanPhaseMarkerUpcoming",
      "opacity-kSiTet": "x5tuvnx",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2303"
    },
    learningPlanPhaseMarkerDot: {
      "base__styles.learningPlanPhaseMarkerDot": "base__styles.learningPlanPhaseMarkerDot",
      "backgroundColor-kWkggS": "xtwfq29",
      "borderRadius-kaIpWk": "x1rlkpou",
      "height-kZKoxP": "x1ycjhwn",
      "width-kzqmXN": "x1ftt334",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2304"
    },
    learningPlanWorkspaceMessage: {
      "base__styles.learningPlanWorkspaceMessage": "base__styles.learningPlanWorkspaceMessage",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderRadius-kaIpWk": "x1lpxpf2",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "boxShadow-kGVxlE": "x8oath",
      "justifySelf-kFhvOy": "x1lqcxt8",
      "maxWidth-ks0D6T": "x1ewvobj",
      "padding-kmVPX3": "x1np1h16",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2310"
    },
    learningPlanWorkspaceMessageUser: {
      "base__styles.learningPlanWorkspaceMessageUser": "base__styles.learningPlanWorkspaceMessageUser",
      "backgroundColor-kWkggS": "x1ahhr0g",
      "borderColor-kVAM5u": "x1rfrerc",
      "justifySelf-kFhvOy": "x1qab1bc",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2321"
    },
    learningPlanWorkspaceComposer: {
      "base__styles.learningPlanWorkspaceComposer": "base__styles.learningPlanWorkspaceComposer",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x1yi43by",
      "borderRadius-kaIpWk": "xnazypp",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xo854b3",
      "display-k1xSpc": "x78zum5",
      "justifyContent-kjj79g": "x1qughib",
      "margin-kogj98": "xxenctq",
      "maxWidth-ks0D6T": "xwnkcuf",
      "padding-kmVPX3": "x1xk1jr8",
      "width-kzqmXN": "xfxxnmn",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2326"
    },
    learningPlanOverlayBackdrop: {
      "base__styles.learningPlanOverlayBackdrop": "base__styles.learningPlanOverlayBackdrop",
      "alignItems-kGNEyG": "x1qjc9v5",
      "backgroundColor-kWkggS": "x166gm6s",
      "backdropFilter-k6WDB": "x1dmgsgi",
      "display-k1xSpc": "x78zum5",
      "inset-kpwlN0": "x10a8y8t",
      "padding-kmVPX3": "x1gnqi22",
      "position-kVAEAm": "x10l6tqk",
      "zIndex-kY2c9j": "xf5e64p",
      "@media (max-width: 620px)_padding-kgOAIo": "xonot5l",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2341"
    },
    learningPlanOverlayPanel: {
      "base__styles.learningPlanOverlayPanel": "base__styles.learningPlanOverlayPanel",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x1yi43by",
      "borderRadius-kaIpWk": "x1a8t66s",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "boxShadow-kGVxlE": "x8oath",
      "display-k1xSpc": "xrvj5dj",
      "gridTemplateRows-k9llMU": "xxq7klm",
      "minHeight-kAzted": "x2lwn1j",
      "overflow-kVQacm": "xb3r6kr",
      "width-kzqmXN": "xh8yej3",
      "@media (max-width: 620px)_borderRadius-ktNm62": "x13hh6xy",
      "@media (max-width: 620px)_borderWidth-k35nJ4": "x10t13po",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2352"
    },
    learningPlanOverlayHeader: {
      "base__styles.learningPlanOverlayHeader": "base__styles.learningPlanOverlayHeader",
      "alignItems-kGNEyG": "x6s0dn4",
      "borderBottomColor-kL6WhQ": "x1ws6nkb",
      "borderBottomStyle-kfdmCh": "x1q0q8m5",
      "borderBottomWidth-kt9PQ7": "xso031l",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "x1c1vhfx",
      "gridTemplateColumns-kumcoG": "x1986ba8",
      "padding-kmVPX3": "xmbxx08",
      "@media (max-width: 720px)_alignItems-kkwO13": "xeqboq5",
      "@media (max-width: 720px)_gap-kqJkrk": "xpml6lq",
      "@media (max-width: 720px)_gridTemplateColumns-kHqN4L": "xynrp7j",
      "@media (max-width: 720px)_padding-kMYuZm": "x1rcr6oo",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2366"
    },
    learningPlanOverlayTitleBlock: {
      "base__styles.learningPlanOverlayTitleBlock": "base__styles.learningPlanOverlayTitleBlock",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x1c1vhfx",
      "minWidth-k7Eaqz": "xeuugli",
      "@media (max-width: 720px)_alignItems-kkwO13": "x1pftkvw",
      "@media (max-width: 720px)_flexDirection-krbiMz": "x1g3ag0e",
      "@media (max-width: 720px)_gap-kqJkrk": "x1atjqgu",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2382"
    },
    learningPlanOverlayEyebrow: {
      "base__styles.learningPlanOverlayEyebrow": "base__styles.learningPlanOverlayEyebrow",
      "color-kMwMTN": "x4j61rs",
      "display-k1xSpc": "x1lliihq",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "fontWeight-k63SB2": "x1t97rjw",
      "letterSpacing-kb6lSQ": "x9pfba7",
      "marginBottom-k1K539": "xahult9",
      "textTransform-kP9fke": "xtvhhri",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2389"
    },
    learningPlanOverlayCurrent: {
      "base__styles.learningPlanOverlayCurrent": "base__styles.learningPlanOverlayCurrent",
      "alignItems-kGNEyG": "xuk3077",
      "color-kMwMTN": "xo854b3",
      "display-k1xSpc": "x78zum5",
      "flexDirection-kXwgrk": "xdt5ytf",
      "fontSize-kGuDYH": "x18xktdw",
      "gap-kOIVth": "x195vfkc",
      "@media (max-width: 720px)_display-kN728p": "x49x15t",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2399"
    },
    learningPlanOverlayClose: {
      "base__styles.learningPlanOverlayClose": "base__styles.learningPlanOverlayClose",
      "alignItems-kGNEyG": "x6s0dn4",
      "appearance-kysU6D": "xjyslct",
      "backgroundColor-kWkggS": "xjbqb8w xfyv0b1",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderRadius-kaIpWk": "x1rlkpou",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "color-kMwMTN": "xzam3hi",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x78zum5",
      "height-kZKoxP": "xc9qbxq",
      "justifyContent-kjj79g": "xl56j7k",
      "outline-kI3sdo": "xtyp3i9",
      "width-kzqmXN": "x14qfxbe",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2408"
    },
    learningPlanOverlayBody: {
      "base__styles.learningPlanOverlayBody": "base__styles.learningPlanOverlayBody",
      "minHeight-kAzted": "x2lwn1j",
      "overflow-kVQacm": "xb3r6kr",
      "position-kVAEAm": "x1n2onr6",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2424"
    },
    learningPlanInteractiveViewport: {
      "base__styles.learningPlanInteractiveViewport": "base__styles.learningPlanInteractiveViewport",
      "backgroundColor-kWkggS": "xq0kyp4",
      "cursor-kkrTdU": "x1jm3nie",
      "display-k1xSpc": "x1lliihq",
      "height-kZKoxP": "x5yr21d",
      "overflow-kVQacm": "xb3r6kr",
      "position-kVAEAm": "x1n2onr6",
      "touchAction-kFalU9": "x5ve5x3",
      "userSelect-kfSwDN": "x87ps6o",
      "width-kzqmXN": "xh8yej3",
      "@media (max-width: 720px)_display-kN728p": "x49x15t",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2429"
    },
    learningPlanInteractiveCanvas: {
      "base__styles.learningPlanInteractiveCanvas": "base__styles.learningPlanInteractiveCanvas",
      "left-kbCHJM": "xu96u03",
      "position-kVAEAm": "x10l6tqk",
      "top-k87sOh": "x13vifvy",
      "transformOrigin-k3nNDw": "x1hj3fc7",
      "transitionDuration-kIyJzY": "xgdialr",
      "transitionProperty-k1ekBW": "x19991ni",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2441"
    },
    learningPlanViewportControls: {
      "base__styles.learningPlanViewportControls": "base__styles.learningPlanViewportControls",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x1yi43by",
      "borderRadius-kaIpWk": "xnazypp",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "bottom-krVfgx": "x1iacjwo",
      "boxShadow-kGVxlE": "x8oath",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x195vfkc",
      "left-kbCHJM": "x1nrll8i",
      "padding-kmVPX3": "xfawy5m",
      "position-kVAEAm": "x10l6tqk",
      "transform-k3aq6I": "xuuh30",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2449"
    },
    learningPlanViewportButton: {
      "base__styles.learningPlanViewportButton": "base__styles.learningPlanViewportButton",
      "alignItems-kGNEyG": "x6s0dn4",
      "appearance-kysU6D": "xjyslct",
      "backgroundColor-kWkggS": "xjbqb8w xfyv0b1",
      "borderRadius-kaIpWk": "x1rlkpou",
      "borderStyle-ksu8eU": "xng3xce",
      "color-kMwMTN": "xzam3hi",
      "cursor-kkrTdU": "x1ypdohk",
      "display-k1xSpc": "x78zum5",
      "fontFamily-kMv6JI": "x43irar",
      "fontSize-kGuDYH": "x1q7jzdg",
      "height-kZKoxP": "x90ne7k",
      "justifyContent-kjj79g": "xl56j7k",
      "minWidth-k7Eaqz": "x1aasl1c",
      "outline-kI3sdo": "xtyp3i9",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2465"
    },
    learningPlanViewportFitButton: {
      "base__styles.learningPlanViewportFitButton": "base__styles.learningPlanViewportFitButton",
      "borderRadius-kaIpWk": "xnazypp",
      "fontSize-kGuDYH": "x18xktdw",
      "gap-kOIVth": "x17d4w8g",
      "padding-kmVPX3": "x1p3i4rr",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2481"
    },
    learningPlanPathList: {
      "base__styles.learningPlanPathList": "base__styles.learningPlanPathList",
      "display-k1xSpc": "x1s85apg",
      "height-kZKoxP": "x5yr21d",
      "listStyle-kB88ic": "xe8uvvx",
      "margin-kogj98": "x1ghz6dp",
      "overflow-kVQacm": "xysyzu8",
      "padding-kmVPX3": "xoltql5",
      "@media (max-width: 720px)_display-kN728p": "x6i8fqm",
      "@media (max-width: 720px)_gap-kqJkrk": "x1atjqgu",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2487"
    },
    learningPlanPathItem: {
      "base__styles.learningPlanPathItem": "base__styles.learningPlanPathItem",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderRadius-kaIpWk": "x1lpxpf2",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "x883omv",
      "gridTemplateColumns-kumcoG": "x9u6szf",
      "minHeight-kAzted": "xvkrg5o",
      "padding-kmVPX3": "x6yrr3s",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2496"
    },
    learningPlanPathItemVisited: {
      "base__styles.learningPlanPathItemVisited": "base__styles.learningPlanPathItemVisited",
      "borderColor-kVAM5u": "x1yi43by",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2509"
    },
    learningPlanPathItemCurrent: {
      "base__styles.learningPlanPathItemCurrent": "base__styles.learningPlanPathItemCurrent",
      "backgroundColor-kWkggS": "x1ahhr0g",
      "borderColor-kVAM5u": "x1kqwip6",
      "boxShadow-kGVxlE": "x1ioc31d",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2510"
    },
    learningPlanPathItemUpcoming: {
      "base__styles.learningPlanPathItemUpcoming": "base__styles.learningPlanPathItemUpcoming",
      "opacity-kSiTet": "xmu36h7",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2515"
    },
    learningPlanPathDot: {
      "base__styles.learningPlanPathDot": "base__styles.learningPlanPathDot",
      "backgroundColor-kWkggS": "xtwfq29",
      "borderRadius-kaIpWk": "x1rlkpou",
      "height-kZKoxP": "x1hagigm",
      "width-kzqmXN": "xci0xqf",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2516"
    },
    learningPlanOverlayFooter: {
      "base__styles.learningPlanOverlayFooter": "base__styles.learningPlanOverlayFooter",
      "alignItems-kGNEyG": "x6s0dn4",
      "borderTopColor-kLZC3w": "xxxrwdy",
      "borderTopStyle-kPef9Z": "x13fuv20",
      "borderTopWidth-kEafiO": "x178xt8z",
      "color-kMwMTN": "xo854b3",
      "display-k1xSpc": "x78zum5",
      "fontSize-kGuDYH": "x18xktdw",
      "gap-kOIVth": "xaobbuh",
      "justifyContent-kjj79g": "x1qughib",
      "minHeight-kAzted": "xgujvf1",
      "padding-kmVPX3": "x1ff1495",
      "@media (max-width: 720px)_display-kN728p": "x49x15t",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2522"
    },
    knowledgeGraphWorkspace: {
      "base__styles.knowledgeGraphWorkspace": "base__styles.knowledgeGraphWorkspace",
      "backgroundColor-kWkggS": "xq0kyp4",
      "color-kMwMTN": "xzam3hi",
      "display-k1xSpc": "xrvj5dj",
      "fontFamily-kMv6JI": "x43irar",
      "gridTemplateRows-k9llMU": "x16p6thf",
      "height-kZKoxP": "xtdtrs8",
      "minHeight-kAzted": "x2lwn1j",
      "overflow-kVQacm": "xb3r6kr",
      "position-kVAEAm": "x1n2onr6",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2536"
    },
    knowledgeGraphMasthead: {
      "base__styles.knowledgeGraphMasthead": "base__styles.knowledgeGraphMasthead",
      "flexWrap-kwnvtZ": "x1a02dak",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderBottomColor-kL6WhQ": "x1ws6nkb",
      "borderBottomStyle-kfdmCh": "x1q0q8m5",
      "borderBottomWidth-kt9PQ7": "xso031l",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "xcu8gk1",
      "justifyContent-kjj79g": "x1qughib",
      "minHeight-kAzted": "x1wzw5q2",
      "paddingBlock-k8WAf4": "xp59q4u",
      "paddingInline-kg3NbH": "x12j899k",
      "position-kVAEAm": "x1n2onr6",
      "zIndex-kY2c9j": "xoegz02",
      "@media (max-width: 720px)_alignItems-kkwO13": "x1943nhg",
      "@media (max-width: 720px)_flexDirection-krbiMz": "x1g3ag0e",
      "@media (max-width: 720px)_gap-kqJkrk": "x1n3jums",
      "@media (max-width: 720px)_padding-kMYuZm": "xzwd203",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2548"
    },
    knowledgeGraphTitleBlock: {
      "base__styles.knowledgeGraphTitleBlock": "base__styles.knowledgeGraphTitleBlock",
      "alignItems-kGNEyG": "x1pha0wt",
      "display-k1xSpc": "x78zum5",
      "flex-kUk6DE": "x3psx0u",
      "gap-kOIVth": "x1v2ro7d",
      "minWidth-k7Eaqz": "xeuugli",
      "@media (max-width: 720px)_alignItems-kkwO13": "x1pumoh4",
      "@media (max-width: 720px)_flexWrap-kfm9Qm": "xc2job8",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2570"
    },
    knowledgeGraphBackLink: {
      "base__styles.knowledgeGraphBackLink": "base__styles.knowledgeGraphBackLink",
      "alignItems-kGNEyG": "x6s0dn4",
      "color-kMwMTN": "x4j61rs",
      "display-k1xSpc": "x3nfvp2",
      "fontSize-kGuDYH": "x1cup61c",
      "gap-kOIVth": "x17d4w8g",
      "textDecoration-kybGjl": "x1hl2dhg",
      "whiteSpace-khDVqt": "xuxw1ft",
      ":hover_color-kDPRdz": "x1igamwj",
      ":focus-visible_boxShadow-kEtg5x": "xo7kf6p",
      ":focus-visible_outline-k3Woio": "xk2swo9",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2581"
    },
    knowledgeGraphBackIcon: {
      "base__styles.knowledgeGraphBackIcon": "base__styles.knowledgeGraphBackIcon",
      "fill-kDwRjp": "xbh8q5q",
      "height-kZKoxP": "xlup9mm",
      "stroke-kjVXCG": "x73je2i",
      "strokeLinecap-kU5bRw": "x1owpc8m",
      "strokeLinejoin-kJdQPc": "x1f6yumg",
      "strokeWidth-kfJifR": "x190q0s9",
      "width-kzqmXN": "x1kky2od",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2592"
    },
    knowledgeGraphTitle: {
      "base__styles.knowledgeGraphTitle": "base__styles.knowledgeGraphTitle",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "xypbdpq",
      "fontWeight-k63SB2": "x18ab760",
      "letterSpacing-kb6lSQ": "x72az59",
      "margin-kogj98": "x1ghz6dp",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2601"
    },
    knowledgeGraphTitleMeta: {
      "base__styles.knowledgeGraphTitleMeta": "base__styles.knowledgeGraphTitleMeta",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "x18xktdw",
      "whiteSpace-khDVqt": "xuxw1ft",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2608"
    },
    knowledgeGraphToolbar: {
      "base__styles.knowledgeGraphToolbar": "base__styles.knowledgeGraphToolbar",
      "alignItems-kGNEyG": "x6s0dn4",
      "display-k1xSpc": "x78zum5",
      "flexWrap-kwnvtZ": "x1a02dak",
      "gap-kOIVth": "x1i5ola1",
      "justifyContent-kjj79g": "x13a6bvl",
      "minWidth-k7Eaqz": "xeuugli",
      "@media (max-width: 720px)_justifyContent-kMvnWF": "x135q9ps",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2613"
    },
    knowledgeGraphSearch: {
      "base__styles.knowledgeGraphSearch": "base__styles.knowledgeGraphSearch",
      "alignItems-kGNEyG": "x6s0dn4",
      "backgroundColor-kWkggS": "xq0kyp4",
      "borderColor-kVAM5u": "x3m1fhv",
      "borderRadius-kaIpWk": "x1xw2mtq",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "display-k1xSpc": "xrvj5dj",
      "flex-kUk6DE": "x1q8wc6j",
      "gridTemplateColumns-kumcoG": "x1bshuws",
      "minWidth-k7Eaqz": "xeuugli",
      "maxWidth-ks0D6T": "x193iq5w",
      "boxSizing-kB7OPa": "x9f619",
      "paddingInline-kg3NbH": "x1awh872",
      "transitionDuration-kIyJzY": "xcfkz4t",
      "transitionProperty-k1ekBW": "x1tv3a4w",
      ":focus-within_backgroundColor-ke6I9X": "xb1tz7j",
      ":focus-within_borderColor-kYcSvW": "xd4alyq",
      ":focus-within_boxShadow-knuKkz": "x19ds91y",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2624"
    },
    knowledgeGraphSearchIcon: {
      "base__styles.knowledgeGraphSearchIcon": "base__styles.knowledgeGraphSearchIcon",
      "fill-kDwRjp": "xbh8q5q",
      "height-kZKoxP": "xlup9mm",
      "stroke-kjVXCG": "x1c6kpjp",
      "strokeLinecap-kU5bRw": "x1owpc8m",
      "strokeWidth-kfJifR": "x190q0s9",
      "width-kzqmXN": "x1kky2od",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2646"
    },
    knowledgeGraphSearchInput: {
      "base__styles.knowledgeGraphSearchInput": "base__styles.knowledgeGraphSearchInput",
      "appearance-kysU6D": "xjyslct",
      "backgroundColor-kWkggS": "xjbqb8w",
      "borderWidth-kMzoRj": "xc342km",
      "color-kMwMTN": "xzam3hi",
      "fontFamily-kMv6JI": "x43irar",
      "fontSize-kGuDYH": "x1cup61c",
      "height-kZKoxP": "x90ne7k",
      "minWidth-k7Eaqz": "xeuugli",
      "outline-kI3sdo": "x1a2a7pz",
      "paddingInline-kg3NbH": "x1xijbu4",
      "width-kzqmXN": "xh8yej3",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2654"
    },
    knowledgeGraphSearchCount: {
      "base__styles.knowledgeGraphSearchCount": "base__styles.knowledgeGraphSearchCount",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "x18xktdw",
      "fontVariantNumeric-kcqcaj": "xss6m8b",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2667"
    },
    knowledgeGraphToolbarButtonIcon: {
      "base__styles.knowledgeGraphToolbarButtonIcon": "base__styles.knowledgeGraphToolbarButtonIcon",
      "fill-kDwRjp": "xbh8q5q",
      "height-kZKoxP": "x1ta3ar0",
      "stroke-kjVXCG": "x73je2i",
      "strokeLinecap-kU5bRw": "x1owpc8m",
      "strokeLinejoin-kJdQPc": "x1f6yumg",
      "strokeWidth-kfJifR": "x1xvonan",
      "width-kzqmXN": "x1se2ifz",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2672"
    },
    knowledgeGraphToolbarButtonLabel: {
      "base__styles.knowledgeGraphToolbarButtonLabel": "base__styles.knowledgeGraphToolbarButtonLabel",
      "@media (max-width: 480px)_display-k41HbU": "xd7ltep",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2681"
    },
    knowledgeGraphStage: {
      "base__styles.knowledgeGraphStage": "base__styles.knowledgeGraphStage",
      "backgroundColor-kWkggS": "xbfg7vj",
      "minHeight-kAzted": "x2lwn1j",
      "overflow-kVQacm": "xb3r6kr",
      "position-kVAEAm": "x1n2onr6",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2684"
    },
    knowledgeGraphPanel: {
      "base__styles.knowledgeGraphPanel": "base__styles.knowledgeGraphPanel",
      "boxSizing-kB7OPa": "x9f619",
      "overflowWrap-kHjlTd": "xj0a0fe",
      "backgroundColor-kWkggS": "xbfg7vj",
      "borderColor-kVAM5u": "x1yi43by",
      "borderRadius-kaIpWk": "x1lpxpf2",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "xmkeg23",
      "bottom-krVfgx": "x191j7n5",
      "boxShadow-kGVxlE": "x8oath",
      "display-k1xSpc": "xrvj5dj",
      "gridTemplateRows-k9llMU": "xxq7klm",
      "maxWidth-ks0D6T": "x4d2062",
      "overflow-kVQacm": "xb3r6kr",
      "position-kVAEAm": "x10l6tqk",
      "right-kCIrl2": "xn5hqff",
      "top-k87sOh": "x1cdwnc3",
      "width-kzqmXN": "x1cvmir6",
      "zIndex-kY2c9j": "x1w0boku",
      "@media (max-width: 720px)_borderBottomLeftRadius-khYsod": "x1089shz",
      "@media (max-width: 720px)_borderBottomRightRadius-kOghZs": "x1qv847o",
      "@media (max-width: 720px)_bottom-kHqsMJ": "x16cy4qx",
      "@media (max-width: 720px)_left-kXzQiE": "xe0bc3v",
      "@media (max-width: 720px)_maxHeight-k2JXOk": "xwpflwd",
      "@media (max-width: 720px)_maxWidth-kHgHi5": "x15a9oh8",
      "@media (max-width: 720px)_right-k6rbFz": "xlkgtrb",
      "@media (max-width: 720px)_top-kCLHom": "x1smwj3u",
      "@media (max-width: 720px)_width-k3c8ly": "xnx2h9z",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2690"
    },
    knowledgeGraphPanelHeader: {
      "base__styles.knowledgeGraphPanelHeader": "base__styles.knowledgeGraphPanelHeader",
      "alignItems-kGNEyG": "x7a106z",
      "borderBottomColor-kL6WhQ": "x1ws6nkb",
      "borderBottomStyle-kfdmCh": "x1q0q8m5",
      "borderBottomWidth-kt9PQ7": "xso031l",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x1v2ro7d",
      "justifyContent-kjj79g": "x1qughib",
      "padding-kmVPX3": "x1dypa6k",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2721"
    },
    knowledgeGraphPanelTitle: {
      "base__styles.knowledgeGraphPanelTitle": "base__styles.knowledgeGraphPanelTitle",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "x1g2vprg",
      "letterSpacing-kb6lSQ": "x1lg07ej",
      "lineHeight-kLWn49": "x1u7k74",
      "margin-kogj98": "x1ghz6dp",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2731"
    },
    knowledgeGraphPanelDescription: {
      "base__styles.knowledgeGraphPanelDescription": "base__styles.knowledgeGraphPanelDescription",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "x18xktdw",
      "lineHeight-kLWn49": "xfrs9s4",
      "marginBlock-kqGvvJ": "x1s16wma",
      "maxWidth-ks0D6T": "xye4db1",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2738"
    },
    knowledgeGraphIconButtonIcon: {
      "base__styles.knowledgeGraphIconButtonIcon": "base__styles.knowledgeGraphIconButtonIcon",
      "fill-kDwRjp": "xbh8q5q",
      "height-kZKoxP": "xmix8c7",
      "stroke-kjVXCG": "x73je2i",
      "strokeLinecap-kU5bRw": "x1owpc8m",
      "strokeLinejoin-kJdQPc": "x1f6yumg",
      "strokeWidth-kfJifR": "x190q0s9",
      "width-kzqmXN": "x1xp8n7a",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2745"
    },
    knowledgeGraphSettingsBody: {
      "base__styles.knowledgeGraphSettingsBody": "base__styles.knowledgeGraphSettingsBody",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "x1af02g3",
      "overflowY-kORKVm": "x1odjw0f",
      "padding-kmVPX3": "x1dypa6k",
      "scrollbarColor-k6w4Gs": "x1a7lavu",
      "scrollbarWidth-k5wCbM": "x1597r2g",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2754"
    },
    knowledgeGraphControl: {
      "base__styles.knowledgeGraphControl": "base__styles.knowledgeGraphControl",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "x1j9xkj6",
      "opacity-kSiTet": "x1hc1fzr",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2762"
    },
    knowledgeGraphControlDisabled: {
      "base__styles.knowledgeGraphControlDisabled": "base__styles.knowledgeGraphControlDisabled",
      "opacity-kSiTet": "xtg6wg7",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2767"
    },
    knowledgeGraphControlHeader: {
      "base__styles.knowledgeGraphControlHeader": "base__styles.knowledgeGraphControlHeader",
      "alignItems-kGNEyG": "x1pha0wt",
      "color-kMwMTN": "xzam3hi",
      "display-k1xSpc": "x78zum5",
      "fontSize-kGuDYH": "x1cup61c",
      "justifyContent-kjj79g": "x1qughib",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2770"
    },
    knowledgeGraphControlOutput: {
      "base__styles.knowledgeGraphControlOutput": "base__styles.knowledgeGraphControlOutput",
      "color-kMwMTN": "xo854b3",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x18xktdw",
      "fontVariantNumeric-kcqcaj": "xss6m8b",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2777"
    },
    knowledgeGraphRange: {
      "base__styles.knowledgeGraphRange": "base__styles.knowledgeGraphRange",
      "accentColor-keaTxX": "x7o5uij",
      "cursor-kkrTdU": "x1ypdohk",
      "margin-kogj98": "x1ghz6dp",
      "width-kzqmXN": "xh8yej3",
      ":disabled_cursor-kYPGJ8": "x1s07b3s",
      ":focus-visible_outlineColor-kZs9gx": "xivlcl6",
      ":focus-visible_outlineOffset-kiEn40": "xj3ae5l",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2783"
    },
    knowledgeGraphSettingsHeading: {
      "base__styles.knowledgeGraphSettingsHeading": "base__styles.knowledgeGraphSettingsHeading",
      "borderTopColor-kLZC3w": "xxxrwdy",
      "borderTopStyle-kPef9Z": "x13fuv20",
      "borderTopWidth-kEafiO": "x178xt8z",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "x9b3uko",
      "fontWeight-k63SB2": "x1t97rjw",
      "letterSpacing-kb6lSQ": "x1g5djsm",
      "marginBlock-kqGvvJ": "x4gb806",
      "paddingTop-kLKAdn": "xyamay9",
      "textTransform-kP9fke": "xtvhhri",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2791"
    },
    knowledgeGraphPanelFooter: {
      "base__styles.knowledgeGraphPanelFooter": "base__styles.knowledgeGraphPanelFooter",
      "borderTopColor-kLZC3w": "xxxrwdy",
      "borderTopStyle-kPef9Z": "x13fuv20",
      "borderTopWidth-kEafiO": "x178xt8z",
      "padding-kmVPX3": "xozlmf9",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2803"
    },
    knowledgeGraphChainList: {
      "base__styles.knowledgeGraphChainList": "base__styles.knowledgeGraphChainList",
      "alignContent-kfiyM8": "x10ukxgv",
      "display-k1xSpc": "xrvj5dj",
      "overflowY-kORKVm": "x1odjw0f",
      "paddingInline-kg3NbH": "x1z083uj",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2809"
    },
    knowledgeGraphChain: {
      "base__styles.knowledgeGraphChain": "base__styles.knowledgeGraphChain",
      "display-k1xSpc": "xrvj5dj",
      "fontSize-kGuDYH": "x1cup61c",
      "gap-kOIVth": "x1i5ola1",
      "lineHeight-kLWn49": "x1evy7pa",
      "paddingBlock-k8WAf4": "x1cxz03x",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2815"
    },
    knowledgeGraphChainPremises: {
      "base__styles.knowledgeGraphChainPremises": "base__styles.knowledgeGraphChainPremises",
      "color-kMwMTN": "xo854b3",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2823"
    },
    knowledgeGraphChainArrow: {
      "base__styles.knowledgeGraphChainArrow": "base__styles.knowledgeGraphChainArrow",
      "display-k1xSpc": "x78zum5",
      "gap-kOIVth": "x168ap1u",
      "fontWeight-k63SB2": "x1s688f",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2826"
    },
    knowledgeGraphDetailPanel: {
      "base__styles.knowledgeGraphDetailPanel": "base__styles.knowledgeGraphDetailPanel",
      "height-kZKoxP": "xg7h5cd",
      "maxHeight-kskxy": "xy6n948",
      "@media (max-width: 720px)_maxHeight-k2JXOk": "xwpflwd",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2831"
    },
    knowledgeGraphDetailBody: {
      "base__styles.knowledgeGraphDetailBody": "base__styles.knowledgeGraphDetailBody",
      "alignContent-kfiyM8": "x10ukxgv",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "xr4igbe",
      "minHeight-kAzted": "x2lwn1j",
      "overflowY-kORKVm": "x1odjw0f",
      "padding-kmVPX3": "x1vx3so4",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2836"
    },
    knowledgeGraphDetailSection: {
      "base__styles.knowledgeGraphDetailSection": "base__styles.knowledgeGraphDetailSection",
      "alignContent-kfiyM8": "x10ukxgv",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "x168ap1u",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2844"
    },
    knowledgeGraphDetailHeading: {
      "base__styles.knowledgeGraphDetailHeading": "base__styles.knowledgeGraphDetailHeading",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "x18xktdw",
      "fontWeight-k63SB2": "x1s688f",
      "margin-kogj98": "x1ghz6dp",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2849"
    },
    knowledgeGraphStatement: {
      "base__styles.knowledgeGraphStatement": "base__styles.knowledgeGraphStatement",
      "fontSize-kGuDYH": "xz46xeh",
      "lineHeight-kLWn49": "x11m8ghp",
      "margin-kogj98": "x1ghz6dp",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2855"
    },
    knowledgeGraphAliases: {
      "base__styles.knowledgeGraphAliases": "base__styles.knowledgeGraphAliases",
      "fontSize-kGuDYH": "x1cup61c",
      "margin-kogj98": "x1ghz6dp",
      "paddingInlineStart-kZCmMZ": "xc13ux0",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2860"
    },
    knowledgeGraphSource: {
      "base__styles.knowledgeGraphSource": "base__styles.knowledgeGraphSource",
      "alignItems-kGNEyG": "x6s0dn4",
      "color-kMwMTN": "xzam3hi",
      "display-k1xSpc": "xrvj5dj",
      "fontSize-kGuDYH": "x1cup61c",
      "gap-kOIVth": "x168ap1u",
      "gridTemplateColumns-kumcoG": "x2rzc9c",
      "lineHeight-kLWn49": "xfrs9s4",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2865"
    },
    knowledgeGraphSourceIcon: {
      "base__styles.knowledgeGraphSourceIcon": "base__styles.knowledgeGraphSourceIcon",
      "fill-kDwRjp": "xbh8q5q",
      "height-kZKoxP": "x1ta3ar0",
      "stroke-kjVXCG": "x1c6kpjp",
      "strokeLinecap-kU5bRw": "x1owpc8m",
      "strokeLinejoin-kJdQPc": "x1f6yumg",
      "strokeWidth-kfJifR": "xhxwl1",
      "width-kzqmXN": "x1se2ifz",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2874"
    },
    knowledgeGraphExtractionsBody: {
      "base__styles.knowledgeGraphExtractionsBody": "base__styles.knowledgeGraphExtractionsBody",
      "alignContent-kfiyM8": "x10ukxgv",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "x1665zp3",
      "overflowY-kORKVm": "x1odjw0f",
      "padding-kmVPX3": "x1tamke2",
      "scrollbarColor-k6w4Gs": "x1a7lavu",
      "scrollbarWidth-k5wCbM": "x1597r2g",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2883"
    },
    knowledgeGraphExtractionSection: {
      "base__styles.knowledgeGraphExtractionSection": "base__styles.knowledgeGraphExtractionSection",
      "alignContent-kfiyM8": "x10ukxgv",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "x883omv",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2892"
    },
    knowledgeGraphExtractionHeading: {
      "base__styles.knowledgeGraphExtractionHeading": "base__styles.knowledgeGraphExtractionHeading",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "x9b3uko",
      "fontWeight-k63SB2": "x1t97rjw",
      "letterSpacing-kb6lSQ": "x9pfba7",
      "margin-kogj98": "x1ghz6dp",
      "textTransform-kP9fke": "xtvhhri",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2897"
    },
    knowledgeGraphExtractionActive: {
      "base__styles.knowledgeGraphExtractionActive": "base__styles.knowledgeGraphExtractionActive",
      "display-k1xSpc": "xrvj5dj",
      "justifyItems-kAPf3g": "x619ttb",
      "gridTemplateColumns-kumcoG": "x1mkdm3x",
      "gap-kOIVth": "xcu8gk1",
      "paddingBottom-kGO01o": "x1jfpne9",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2905"
    },
    knowledgeGraphExtractionHistoryItem: {
      "base__styles.knowledgeGraphExtractionHistoryItem": "base__styles.knowledgeGraphExtractionHistoryItem",
      "justifyItems-kAPf3g": "x619ttb",
      "gridTemplateColumns-kumcoG": "x1mkdm3x",
      "borderBottomColor-kL6WhQ": "x1ws6nkb",
      "borderBottomStyle-kfdmCh": "x1q0q8m5",
      "borderBottomWidth-kt9PQ7": "xso031l",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "xmmi0ta",
      "paddingBlock-k8WAf4": "x188y1ts",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2913"
    },
    knowledgeGraphExtractionRow: {
      "base__styles.knowledgeGraphExtractionRow": "base__styles.knowledgeGraphExtractionRow",
      "width-kzqmXN": "xh8yej3",
      "alignItems-kGNEyG": "x7a106z",
      "display-k1xSpc": "x78zum5",
      "fontSize-kGuDYH": "x1cup61c",
      "gap-kOIVth": "x1v2ro7d",
      "justifyContent-kjj79g": "x1qughib",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2923"
    },
    knowledgeGraphExtractionKind: {
      "base__styles.knowledgeGraphExtractionKind": "base__styles.knowledgeGraphExtractionKind",
      "color-kMwMTN": "xo854b3",
      "display-k1xSpc": "x1lliihq",
      "fontSize-kGuDYH": "x9b3uko",
      "marginTop-keoZOQ": "x7r5mf7",
      "textTransform-kP9fke": "xn80e1m",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2931"
    },
    knowledgeGraphExtractionPipeline: {
      "base__styles.knowledgeGraphExtractionPipeline": "base__styles.knowledgeGraphExtractionPipeline",
      "width-kzqmXN": "xh8yej3",
      "display-k1xSpc": "xrvj5dj",
      "gap-kOIVth": "xxhr3t",
      "gridTemplateColumns-kumcoG": "x1wlfl8j",
      "listStyle-kB88ic": "xe8uvvx",
      "margin-kogj98": "x1ghz6dp",
      "padding-kmVPX3": "x1717udv",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2938"
    },
    knowledgeGraphExtractionPhase: {
      "base__styles.knowledgeGraphExtractionPhase": "base__styles.knowledgeGraphExtractionPhase",
      "alignItems-kGNEyG": "x6s0dn4",
      "color-kMwMTN": "xo854b3",
      "display-k1xSpc": "xrvj5dj",
      "fontSize-kGuDYH": "x9b3uko",
      "gap-kOIVth": "x17d4w8g",
      "gridTemplateColumns-kumcoG": "x4rrftn",
      "position-kVAEAm": "x1n2onr6",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2947"
    },
    knowledgeGraphExtractionPhaseActive: {
      "base__styles.knowledgeGraphExtractionPhaseActive": "base__styles.knowledgeGraphExtractionPhaseActive",
      "color-kMwMTN": "x4j61rs",
      "fontWeight-k63SB2": "x1t97rjw",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2956"
    },
    knowledgeGraphExtractionPhaseComplete: {
      "base__styles.knowledgeGraphExtractionPhaseComplete": "base__styles.knowledgeGraphExtractionPhaseComplete",
      "color-kMwMTN": "xzam3hi",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2957"
    },
    knowledgeGraphExtractionPhaseMark: {
      "base__styles.knowledgeGraphExtractionPhaseMark": "base__styles.knowledgeGraphExtractionPhaseMark",
      "backgroundColor-kWkggS": "xtwfq29",
      "borderRadius-kaIpWk": "x1rlkpou",
      "height-kZKoxP": "x1hagigm",
      "width-kzqmXN": "xci0xqf",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2958"
    },
    knowledgeGraphExtractionMeta: {
      "base__styles.knowledgeGraphExtractionMeta": "base__styles.knowledgeGraphExtractionMeta",
      "color-kMwMTN": "xo854b3",
      "display-k1xSpc": "x78zum5",
      "flexWrap-kwnvtZ": "x1a02dak",
      "fontFamily-kMv6JI": "xmsun05",
      "fontSize-kGuDYH": "x9b3uko",
      "fontVariantNumeric-kcqcaj": "xss6m8b",
      "gap-kOIVth": "x1u7gxyo",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2964"
    },
    knowledgeGraphExtractionError: {
      "base__styles.knowledgeGraphExtractionError": "base__styles.knowledgeGraphExtractionError",
      "color-kMwMTN": "xhlxirx",
      "fontSize-kGuDYH": "x18xktdw",
      "lineHeight-kLWn49": "xfrs9s4",
      "margin-kogj98": "x1ghz6dp",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2973"
    },
    knowledgeGraphEmpty: {
      "base__styles.knowledgeGraphEmpty": "base__styles.knowledgeGraphEmpty",
      "alignContent-kfiyM8": "xc26acl",
      "boxSizing-kB7OPa": "x9f619",
      "display-k1xSpc": "xrvj5dj",
      "height-kZKoxP": "x5yr21d",
      "justifyItems-kAPf3g": "x1o2pa38",
      "marginInline-kUOVxO": "xvueqy4",
      "maxWidth-ks0D6T": "xq2pcee",
      "padding-kmVPX3": "xi7o18q",
      "textAlign-k9WMMc": "x2b8uid",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2979"
    },
    knowledgeGraphEmptyTitle: {
      "base__styles.knowledgeGraphEmptyTitle": "base__styles.knowledgeGraphEmptyTitle",
      "fontFamily-kMv6JI": "xt26sga",
      "fontSize-kGuDYH": "xypbdpq",
      "letterSpacing-kb6lSQ": "x72az59",
      "marginBlock-kqGvvJ": "x4900i5",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2990"
    },
    knowledgeGraphEmptyCopy: {
      "base__styles.knowledgeGraphEmptyCopy": "base__styles.knowledgeGraphEmptyCopy",
      "color-kMwMTN": "xo854b3",
      "fontSize-kGuDYH": "xz46xeh",
      "lineHeight-kLWn49": "x1jjo3f5",
      "margin-kogj98": "x1ghz6dp",
      "maxWidth-ks0D6T": "x1dq269h",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:2996"
    },
    knowledgeGraphEmptyMark: {
      "base__styles.knowledgeGraphEmptyMark": "base__styles.knowledgeGraphEmptyMark",
      "height-kZKoxP": "xy75621",
      "position-kVAEAm": "x1n2onr6",
      "width-kzqmXN": "xj35x94",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:3003"
    },
    knowledgeGraphEmptyNode: {
      "base__styles.knowledgeGraphEmptyNode": "base__styles.knowledgeGraphEmptyNode",
      "backgroundColor-kWkggS": "xisamgg",
      "borderColor-kVAM5u": "xsvwg1g",
      "borderRadius-kaIpWk": "x1rlkpou",
      "borderStyle-ksu8eU": "x1y0btm7",
      "borderWidth-kMzoRj": "x1a87jhh",
      "height-kZKoxP": "xmix8c7",
      "position-kVAEAm": "x10l6tqk",
      "width-kzqmXN": "x1xp8n7a",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:3008"
    },
    knowledgeGraphEmptyNodeA: {
      "base__styles.knowledgeGraphEmptyNodeA": "base__styles.knowledgeGraphEmptyNodeA",
      "left-kbCHJM": "xncym2f",
      "top-k87sOh": "xgza26u",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:3018"
    },
    knowledgeGraphEmptyNodeB: {
      "base__styles.knowledgeGraphEmptyNodeB": "base__styles.knowledgeGraphEmptyNodeB",
      "left-kbCHJM": "x1rjvq1q",
      "top-k87sOh": "xfr5jun",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:3019"
    },
    knowledgeGraphEmptyNodeC: {
      "base__styles.knowledgeGraphEmptyNodeC": "base__styles.knowledgeGraphEmptyNodeC",
      "right-kCIrl2": "x19up5dg",
      "top-k87sOh": "x1si2f76",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:3020"
    },
    knowledgeGraphEmptyLine: {
      "base__styles.knowledgeGraphEmptyLine": "base__styles.knowledgeGraphEmptyLine",
      "backgroundColor-kWkggS": "xnahnr7",
      "height-kZKoxP": "xjm9jq1",
      "left-kbCHJM": "x1c42kn3",
      "position-kVAEAm": "x10l6tqk",
      "top-k87sOh": "x1si2f76",
      "transform-k3aq6I": "xz52c3s",
      "transformOrigin-k3nNDw": "x1nf803f",
      "width-kzqmXN": "x187nhsf",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:3021"
    },
    knowledgeGraphEmptyLineB: {
      "base__styles.knowledgeGraphEmptyLineB": "base__styles.knowledgeGraphEmptyLineB",
      "left-kbCHJM": "xdqql6b",
      "top-k87sOh": "x19qcdgh",
      "transform-k3aq6I": "x1fb8nix",
      "width-kzqmXN": "x10h3iyq",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:3031"
    },
    detailRefreshError: {
      "base__styles.detailRefreshError": "base__styles.detailRefreshError",
      "backgroundColor-kWkggS": "xzur3x9",
      "borderBottomColor-kL6WhQ": "xqjlu0d",
      "borderBottomStyle-kfdmCh": "x1q0q8m5",
      "borderBottomWidth-kt9PQ7": "xso031l",
      "color-kMwMTN": "xzam3hi",
      "fontSize-kGuDYH": "xyeytgb",
      "lineHeight-kLWn49": "xfrs9s4",
      "padding-kmVPX3": "x153ncpu",
      $$css: "my-agent:bases/my-agent-web/stylex/base.js:3037"
    }
  };

  // bases/my-agent-web/stylex/recipes.js
  function recipes(styles5) {
    return Object.freeze({
      attrs(name, variants = []) {
        return props(styles5[name], ...variants.map((key) => styles5[key]).filter(Boolean));
      }
    });
  }
  var base = recipes({
    ...styles4,
    ...controlStyles
  });
  var classic = recipes({
    ...styles,
    ...composerStyles,
    ...shellStyles,
    ...controlsStyles,
    ...settingsStyles,
    ...adminStyles
  });
  var graphite = recipes({
    ...styles2,
    ...composerStyles2,
    ...shellStyles2,
    ...controlsStyles2,
    ...settingsStyles2,
    ...adminStyles2
  });
  var minimal = recipes({
    ...styles3,
    ...composerStyles3,
    ...shellStyles3,
    ...controlsStyles3,
    ...settingsStyles3,
    ...adminStyles3
  });
  function markdownPresentation() {
    return Object.fromEntries(Object.keys(styles).filter((name) => name.startsWith("folioMarkdown")).map((name) => [name.slice("folio".length).replace(/[A-Z]|\d+/g, (part) => `-${part.toLowerCase()}`).slice(1), classic.attrs(name)]));
  }
  var bridge = Object.freeze({
    ...base,
    classic,
    graphite,
    minimal,
    markdownPresentation
  });
  globalThis.MyAgentStylex = bridge;
  globalThis.WebUiStylex = base;
})();
