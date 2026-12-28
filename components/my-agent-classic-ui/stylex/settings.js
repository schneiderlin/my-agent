import * as stylex from '@stylexjs/stylex';

const token = (name) => `var(--web-ui-${name})`;
const space = (step) => token(`space-${step}`);
const ink = token('color-text');
const mutedInk = token('color-text-muted');
const paper = token('color-surface-muted');
const paperRaised = token('color-surface');
const paperMuted = token('color-canvas');
const rule = token('color-border');
const ruleStrong = token('color-border-strong');
const green = token('color-accent');
const red = token('color-danger');
const display = token('font-family-display');
const mono = token('font-family-mono');
const typeCaption = token('type-caption-size');
const typeLabel = token('type-label-size');
const typeBodySmall = token('type-body-small-size');
const typeHeading = token('type-heading-size');
const radiusPanel = token('radius-panel');
const radiusPill = token('radius-pill');
const workbenchLine = (color) => `color-mix(in srgb, ${color} ${token('style-workbench-divider-strength')}, transparent)`;
const workbenchInset = (value) => `max(0px, ${value} - ${token('space-workbench-row-inset-reduction')})`;
const workbenchSelected = (base) => `color-mix(in srgb, ${paper} ${token('style-workbench-selection-fill')}, ${base})`;
const workbenchDividerWidth = token('space-workbench-divider-width');
const workbenchDividerLine = token('style-workbench-divider-line');
const workbenchSelectionEdge = token('space-workbench-selection-edge');
const workbenchFocus = (base) => `color-mix(in srgb, ${token('color-focus')} ${token('style-workbench-focus-strength')}, ${base})`;

export const settingsStyles = stylex.create({
  settingsBody: {
    '--my-agent-settings-heading-family': token('font-settings-heading-family'),
    '--my-agent-settings-title-weight': token('type-settings-title-weight'),
    backgroundColor: paperMuted,
    boxSizing: 'border-box',
    height: '100%',
    minHeight: 0,
    overflowY: 'auto',
    padding: '52px 56px 72px',
    width: '100%',
    '@media (max-width: 680px)': {
      padding: '28px 22px 48px',
    },
  },
  settingsHeader: {
    borderBottomColor: workbenchLine(ruleStrong),
    borderBottomStyle: workbenchDividerLine,
    borderBottomWidth: workbenchDividerWidth,
    margin: '0 auto',
    maxWidth: '1180px',
    paddingBottom: '22px',
  },
  settingsWorkspace: {
    alignItems: 'start',
    display: 'grid',
    gap: '48px',
    gridTemplateColumns: '210px minmax(0, 1fr)',
    margin: '0 auto',
    maxWidth: '1180px',
    paddingTop: '34px',
    '@media (max-width: 780px)': {
      gap: '28px',
      gridTemplateColumns: '1fr',
    },
  },
  settingsNav: {
    borderTopColor: workbenchLine(ruleStrong),
    borderTopStyle: 'solid',
    borderTopWidth: '1px',
    display: 'flex',
    flexDirection: 'column',
    position: 'sticky',
    top: '24px',
    '@media (max-width: 780px)': {
      position: 'static',
    },
  },
  settingsNavLink: {
    alignItems: 'center',
    borderBottomColor: workbenchLine(rule),
    borderBottomStyle: 'solid',
    borderBottomWidth: '1px',
    color: ink,
    display: 'grid',
    gap: '10px',
    gridTemplateColumns: 'minmax(0, 1fr) 14px',
    padding: `${workbenchInset('13px')} 4px`,
    textDecoration: 'none',
    outline: {':focus-visible': `2px solid ${workbenchFocus(green)}`},
    outlineOffset: '2px',
  },
  settingsNavHeading: {
    margin: '12px 4px 3px',
    color: mutedInk,
    fontSize: typeLabel,
    fontWeight: 600,
  },
  settingsJumpTarget: {
    outline: {':focus': `2px solid ${green}`},
    outlineOffset: '3px',
  },
  settingsNavLinkSelected: {
    backgroundColor: workbenchSelected('transparent'),
    boxShadow: `inset ${workbenchSelectionEdge} 0 0 ${ruleStrong}`,
    color: `color-mix(in srgb, ${ink} ${token('style-workbench-selection-fill')}, ${green})`,
  },
  settingsNavCopy: {
    display: 'flex',
    flexDirection: 'column',
    gap: '3px',
    minWidth: 0,
  },
  settingsNavDescription: {
    color: mutedInk,
    fontSize: typeLabel,
    lineHeight: 1.35,
  },
  settingsContent: {
    minWidth: 0,
  },
  settingsSectionHeader: {
    borderBottomColor: workbenchLine(ruleStrong),
    borderBottomStyle: workbenchDividerLine,
    borderBottomWidth: workbenchDividerWidth,
    paddingBottom: '22px',
  },
  settingsTitle: {
    fontFamily: `var(--my-agent-settings-heading-family, ${display})`,
    fontSize: '34px',
    fontWeight: 'var(--my-agent-settings-title-weight, 500)',
    lineHeight: 1.05,
    margin: '7px 0 10px',
  },
  settingsIntro: {
    color: mutedInk,
    fontFamily: display,
    fontSize: '15px',
    lineHeight: 1.55,
    margin: 0,
    maxWidth: '600px',
  },
  settingsSection: {
    marginTop: '38px',
  },
  settingsTitleRow: {
    alignItems: 'start',
    display: 'flex',
    gap: '24px',
    justifyContent: 'space-between',
  },
  settingsConnectionMark: {
    borderColor: ruleStrong,
    borderRadius: radiusPill,
    borderStyle: 'solid',
    borderWidth: '1px',
    color: mutedInk,
    flexShrink: 0,
    fontFamily: mono,
    fontSize: typeCaption,
    padding: '6px 9px',
  },
  settingsSectionHeading: {
    borderBottomColor: workbenchLine(rule),
    borderBottomStyle: 'solid',
    borderBottomWidth: '1px',
    paddingBottom: '13px',
  },
  settingsSectionTitle: {
    fontFamily: `var(--my-agent-settings-heading-family, ${display})`,
    fontSize: typeHeading,
    fontWeight: 600,
    margin: 0,
  },
  settingsSectionDescription: {
    color: mutedInk,
    fontSize: typeBodySmall,
    lineHeight: 1.5,
    margin: '5px 0 0',
  },
  appearanceControl: {
    flexShrink: 0,
    minWidth: 0,
    width: 'min(210px, 100%)',
    '@media (max-width: 560px)': {width: '100%'},
  },
  accountSessionRow: {
    alignItems: 'center',
    borderBottomColor: rule,
    borderBottomStyle: 'solid',
    borderBottomWidth: '1px',
    display: 'flex',
    gap: '24px',
    justifyContent: 'space-between',
    padding: '20px 4px',
    '@media (max-width: 560px)': {
      alignItems: 'flex-start',
      flexDirection: 'column',
    },
  },
  machineAccountRow: {
    alignItems: 'center',
    borderBottomColor: rule,
    borderBottomStyle: 'solid',
    borderBottomWidth: '1px',
    display: 'flex',
    gap: '24px',
    justifyContent: 'space-between',
    padding: '20px 4px',
    '@media (max-width: 680px)': {
      alignItems: 'stretch',
      flexDirection: 'column',
    },
  },
  machineAccountActions: {
    alignItems: 'center',
    display: 'flex',
    flexWrap: 'wrap',
    gap: '9px',
    justifyContent: 'flex-end',
  },
  machineAccountConfirmation: {
    color: mutedInk,
    flexBasis: '100%',
    fontSize: typeLabel,
    lineHeight: 1.5,
    maxWidth: '42ch',
    textAlign: 'right',
  },
  machineAccountButton: {
    marginTop: 0,
    minHeight: '38px',
  },
  machineAccountDangerButton: {
    borderColor: red,
    color: red,
  },
  settingsStatus: {
    color: mutedInk,
    fontFamily: mono,
    fontSize: typeCaption,
    minHeight: '15px',
    paddingTop: '10px',
  },
  settingsStatusError: {
    color: red,
  },
  settingsDirectoryList: {
    listStyle: 'none',
    margin: 0,
    padding: 0,
  },
  settingsDirectoryRow: {
    alignItems: 'center',
    borderBottomColor: rule,
    borderBottomStyle: 'solid',
    borderBottomWidth: '1px',
    display: 'flex',
    gap: '20px',
    justifyContent: 'space-between',
    padding: '15px 4px',
  },
  settingsDirectoryCopy: {
    display: 'flex',
    flexDirection: 'column',
    fontSize: typeBodySmall,
    gap: '4px',
    minWidth: 0,
  },
  settingsEmptyState: {
    color: mutedInk,
    fontSize: typeBodySmall,
    margin: '16px 0',
  },
  settingsAction: {
    backgroundColor: ink,
    borderColor: ink,
    borderRadius: radiusPanel,
    borderStyle: 'solid',
    borderWidth: '1px',
    color: paperRaised,
    cursor: 'pointer',
    fontSize: typeBodySmall,
    marginTop: '16px',
    padding: '8px 12px',
    outline: {':focus-visible': `2px solid ${green}`},
    outlineOffset: '2px',
  },
  settingsQuietAction: {
    backgroundColor: 'transparent',
    borderColor: ruleStrong,
    borderRadius: radiusPanel,
    borderStyle: 'solid',
    borderWidth: '1px',
    color: ink,
    cursor: 'pointer',
    fontSize: typeLabel,
    marginTop: '16px',
    padding: '7px 10px',
    outline: {':focus-visible': `2px solid ${green}`},
    outlineOffset: '2px',
  },
  settingsServerForm: {
    alignItems: 'stretch',
    display: 'grid',
    gap: '10px',
    gridTemplateColumns: 'minmax(0, 1fr) max-content',
    marginTop: '16px',
    '@media (max-width: 680px)': {
      gridTemplateColumns: '1fr',
    },
  },
  settingsServerInput: {
    backgroundColor: paperRaised,
    borderColor: ruleStrong,
    borderRadius: radiusPanel,
    borderStyle: 'solid',
    borderWidth: '1px',
    color: ink,
    fontFamily: mono,
    fontSize: typeLabel,
    minWidth: 0,
    padding: '9px 10px',
    outline: {':focus-visible': `2px solid ${green}`},
    outlineOffset: '1px',
  },
  settingsTitleRowResponsive: {
    '@media (max-width: 680px)': {
      alignItems: 'stretch',
      flexDirection: 'column',
    },
  },
  settingsClose: {
    backgroundColor: {':hover': paperRaised},
    borderColor: {default: ruleStrong, ':hover': ink},
    color: {default: ink, ':is(:link, :visited)': ink},
    outline: {':focus-visible': `2px solid ${token('color-focus')}`},
    outlineOffset: '2px',
  },
});
