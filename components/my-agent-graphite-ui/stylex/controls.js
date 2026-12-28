import * as stylex from '@stylexjs/stylex';

const token = (name) => `var(--web-ui-${name})`;
const space = (step) => token(`space-${step}`);
const ink = token('color-text');
const mutedInk = token('color-text-muted');
const paper = token('color-surface-muted');
const paperRaised = token('color-surface');
const rule = token('color-border');
const ruleStrong = token('color-border-strong');
const green = token('color-accent');
const greenContrast = token('color-accent-contrast');
const greenWash = token('color-accent-muted');
const overlay = token('color-overlay');
const sans = token('font-family-sans');
const display = token('font-family-display');
const typeLabel = token('type-label-size');
const typeBodySmall = token('type-body-small-size');
const radiusControl = token('radius-control');
const radiusPill = token('radius-pill');
const elevationMenu = token('elevation-menu');
const motionFast = token('motion-fast');

export const controlsStyles = stylex.create({
  settingsSearch: {
    display: 'block',
    position: 'relative',
    maxWidth: '32rem',
    marginBlockStart: '18px',
  },
  settingsPickerInput: {
    boxSizing: 'border-box',
    width: '100%',
    minHeight: '42px',
    padding: '8px 12px',
    borderColor: ruleStrong,
    borderStyle: 'solid',
    borderWidth: '1px',
    borderRadius: radiusControl,
    backgroundColor: paperRaised,
    color: {default: ink, '::placeholder': mutedInk},
    font: 'inherit',
    opacity: {':disabled': 0.6},
    outline: {':focus-visible': `2px solid ${green}`},
    outlineOffset: '3px',
  },
  settingsModelInput: {
    width: 'min(19rem, 100%)',
  },
  filterComboboxWidth: {
    width: '100%',
  },
  filterComboboxControl: {
    minWidth: 0,
    position: 'relative',
  },
  filterComboboxInput: {
    display: 'block',
    minWidth: 0,
    paddingInlineEnd: '30px',
    textOverflow: 'ellipsis',
  },
  filterComboboxTrigger: {
    position: 'absolute',
    insetBlock: '1px',
    insetInlineEnd: '1px',
    width: '30px',
    display: 'grid',
    placeItems: 'center',
    border: 'none',
    padding: 0,
    backgroundColor: 'transparent',
    color: ink,
    cursor: 'pointer',
  },
  filterComboboxItem: {
    whiteSpace: 'nowrap',
    overflow: 'hidden',
    textOverflow: 'ellipsis',
  },
  filterComboboxDescription: {
    whiteSpace: 'nowrap',
    overflow: 'hidden',
    textOverflow: 'ellipsis',
    direction: 'rtl',
    textAlign: 'left',
  },
  settingsPickerPopup: {
    zIndex: 10,
    boxSizing: 'border-box',
    padding: '4px',
    border: `1px solid ${rule}`,
    borderRadius: radiusControl,
    backgroundColor: paperRaised,
    color: ink,
    boxShadow: elevationMenu,
  },
  settingsSearchResults: {
    position: 'absolute',
    inset: 'calc(100% + 5px) 0 auto',
  },
  settingsPickerList: {
    maxHeight: 'min(18rem, 45vh, var(--available-height, 45vh))',
    overflow: 'auto',
    overscrollBehavior: 'contain',
  },
  settingsPickerItem: {
    padding: '8px 10px',
    borderRadius: '4px',
    overflowWrap: 'anywhere',
    cursor: 'pointer',
    backgroundColor: {':is([data-highlighted])': greenWash},
  },
  settingsPickerDescription: {
    display: 'block',
    color: mutedInk,
    fontSize: typeLabel,
  },
  settingsSelectTrigger: {
    display: 'flex',
    alignItems: 'center',
    justifyContent: 'space-between',
    gap: '8px',
    textAlign: 'start',
    cursor: {default: 'pointer', ':disabled': 'default'},
  },
  settingsLabeledSelect: {
    maxWidth: '19rem',
  },
  settingsSelectPopup: {
    width: 'var(--anchor-width)',
    maxWidth: 'var(--available-width)',
  },
  settingsSelectItem: {
    fontWeight: {':is([data-selected])': 600},
    opacity: {':is([data-disabled])': 0.6},
  },
  settingsPickerEmpty: {
    display: 'block',
    padding: '8px 10px',
    color: mutedInk,
  },
  settingsPreferenceRow: {
    alignItems: 'flex-start',
    borderBottomColor: rule,
    borderBottomStyle: 'solid',
    borderBottomWidth: '1px',
    cursor: 'pointer',
    display: 'flex',
    gap: '24px',
    justifyContent: 'space-between',
    padding: '22px 4px',
  },
  settingsPreferenceCopy: {
    display: 'flex',
    flexDirection: 'column',
    gap: '5px',
  },
  settingsPreferenceTitle: {
    fontFamily: display,
    fontSize: '15px',
    fontWeight: 600,
  },
  settingsPreferenceDescription: {
    color: mutedInk,
    fontSize: typeBodySmall,
    lineHeight: 1.5,
  },
  appearanceSelectRow: {
    '@media (max-width: 560px)': {flexDirection: 'column', gap: '12px'},
  },
  // The switch track and thumb are the shared switch's parts: the element writes
  // `data-checked`/`data-unchecked` (and `data-disabled`) on both, so one recipe
  // paints every state instead of a class per state.
  settingsSwitchTrack: {
    alignItems: 'center',
    backgroundColor: {default: paper, '[data-checked]': green},
    borderColor: {default: rule, '[data-checked]': green},
    borderRadius: radiusPill,
    borderStyle: 'solid',
    borderWidth: '1px',
    boxSizing: 'border-box',
    cursor: 'pointer',
    display: 'inline-flex',
    flexShrink: 0,
    height: '20px',
    marginTop: '2px',
    outline: {':focus-visible': `2px solid ${green}`},
    outlineOffset: '2px',
    padding: '2px',
    transitionDuration: motionFast,
    transitionProperty: 'background-color, border-color',
    width: '36px',
  },
  settingsSwitchThumb: {
    backgroundColor: {default: ruleStrong, '[data-checked]': greenContrast},
    borderRadius: radiusPill,
    display: 'block',
    height: '14px',
    marginInlineStart: {default: '0', '[data-checked]': 'auto'},
    transitionDuration: motionFast,
    transitionProperty: 'margin-inline-start, background-color',
    width: '14px',
  },
  settingsHeaderActions: {
    alignItems: 'flex-end',
    display: 'flex',
    flexShrink: 0,
    flexWrap: 'wrap',
    gap: '14px',
    justifyContent: 'flex-end',
    '@media (max-width: 680px)': {
      alignItems: 'stretch',
      flexDirection: 'column',
    },
  },
  fieldGroup: {
    display: 'grid',
    gap: token('space-1-half'),
    minWidth: 0,
  },
  fieldLabel: {
    color: token('color-text-muted'),
    fontFamily: token('font-family-sans'),
    fontSize: token('type-label-size'),
    fontWeight: token('type-label-weight'),
    lineHeight: token('type-label-line-height'),
  },
  fieldControl: {
    appearance: 'none',
    backgroundColor: token('color-surface'),
    borderColor: token('color-border-strong'),
    borderRadius: token('radius-control'),
    borderStyle: 'solid',
    borderWidth: '1px',
    boxSizing: 'border-box',
    color: token('color-text'),
    fontFamily: token('font-family-sans'),
    fontSize: token('type-body-small-size'),
    lineHeight: token('type-body-small-line-height'),
    minHeight: '34px',
    minWidth: 0,
    outline: {':focus-visible': `2px solid ${token('color-focus')}`},
    outlineOffset: '1px',
    padding: `${token('space-1-half')} ${token('space-2')}`,
    width: '100%',
  },
  nativeSelect: {
    appearance: 'auto',
    paddingRight: token('space-2'),
  },
  dialogOverlay: {
    alignItems: 'center',
    backgroundColor: token('color-overlay'),
    display: 'flex',
    inset: 0,
    justifyContent: 'center',
    padding: token('space-6'),
    position: 'fixed',
    zIndex: 1500,
  },
  dialogPanel: {
    backgroundColor: token('color-surface'),
    borderColor: token('color-border-strong'),
    borderRadius: token('radius-dialog'),
    borderStyle: 'solid',
    borderWidth: '1px',
    boxShadow: token('elevation-dialog'),
    color: token('color-text'),
    display: 'flex',
    flexDirection: 'column',
    maxHeight: 'calc(100dvh - 48px)',
    overflow: 'hidden',
    width: 'min(520px, 100%)',
  },
  dialogBody: {
    display: 'grid',
    gap: token('space-3'),
    minHeight: 0,
    overflowY: 'auto',
    padding: token('space-4'),
  },
});
