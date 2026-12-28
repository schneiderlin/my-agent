import * as stylex from '@stylexjs/stylex';

const token = (name) => `var(--web-ui-${name})`;
const ink = token('color-text');
const mutedInk = token('color-text-muted');
const paper = token('color-surface-muted');
const paperRaised = token('color-surface');
const green = token('color-accent');
const red = token('color-danger');
const display = token('font-family-display');
const mono = token('font-family-mono');
const typeCaption = token('type-caption-size');
const typeLabel = token('type-label-size');
const typeBodySmall = token('type-body-small-size');
const typeHeading = token('type-heading-size');
const radiusPanel = token('radius-panel');

export const settingsStyles = stylex.create({
  settingsBody: {
    '--my-agent-settings-heading-family': token('font-settings-heading-family'),
    '--my-agent-settings-title-weight': token('type-settings-title-weight'),
    backgroundColor: paperRaised,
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
    margin: '0 auto',
    maxWidth: '1180px',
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
    display: 'flex',
    flexDirection: 'column',
    gap: '4px',
    position: 'sticky',
    top: '24px',
    '@media (max-width: 780px)': {
      position: 'static',
    },
  },
  settingsNavLink: {
    alignItems: 'center',
    backgroundColor: {':hover': paper},
    borderRadius: token('radius-control'),
    color: ink,
    display: 'grid',
    gap: '10px',
    gridTemplateColumns: 'minmax(0, 1fr) 14px',
    padding: '10px 12px',
    textDecoration: 'none',
    outline: {':focus-visible': `2px solid ${green}`},
    outlineOffset: '2px',
  },
  settingsNavHeading: {
    margin: '12px 12px 3px',
    color: mutedInk,
    fontSize: typeLabel,
    fontWeight: 600,
  },
  settingsJumpTarget: {
    outline: {':focus': `2px solid ${green}`},
    outlineOffset: '3px',
  },
  settingsNavLinkSelected: {
    backgroundColor: token('color-accent-muted'),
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
    paddingBottom: '4px',
  },
  settingsTitle: {
    fontFamily: `var(--my-agent-settings-heading-family, ${display})`,
    fontSize: '28px',
    fontWeight: 'var(--my-agent-settings-title-weight, 500)',
    lineHeight: 1.05,
    margin: '7px 0 10px',
    overflowWrap: 'anywhere',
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
    marginTop: '28px',
  },
  settingsTitleRow: {
    alignItems: 'start',
    display: 'flex',
    gap: '24px',
    justifyContent: 'space-between',
  },
  settingsConnectionMark: {
    color: mutedInk,
    flexShrink: 0,
    fontFamily: mono,
    fontSize: typeCaption,
    padding: '6px 9px',
  },
  settingsSectionHeading: {
    paddingBottom: '6px',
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
  machineSectionTrigger: {
    alignItems: 'center',
    backgroundColor: {default: 'transparent', ':hover': paper},
    borderRadius: token('radius-control'),
    borderStyle: 'none',
    color: ink,
    cursor: 'pointer',
    display: 'flex',
    fontFamily: 'inherit',
    gap: '12px',
    justifyContent: 'space-between',
    minHeight: '40px',
    outline: {':focus-visible': `2px solid ${green}`},
    outlineOffset: '3px',
    padding: '6px 10px 6px 0',
    textAlign: 'left',
    width: '100%',
  },
  machineSectionCopy: {
    minWidth: 0,
    overflowWrap: 'anywhere',
  },
  machineSectionCount: {
    color: mutedInk,
    fontSize: typeLabel,
    marginLeft: '10px',
  },
  machineSectionPanel: {
    paddingLeft: '20px',
  },
  appearanceSample: {
    minWidth: 0,
    maxWidth: '100%',
  },
  appearanceControl: {
    flexShrink: 0,
    minWidth: 0,
    width: 'min(210px, 100%)',
    '@media (max-width: 560px)': {width: '100%'},
  },
  accountSessionRow: {
    alignItems: 'center',
    display: 'flex',
    gap: '24px',
    justifyContent: 'space-between',
    padding: '14px 0',
    '@media (max-width: 560px)': {
      alignItems: 'flex-start',
      flexDirection: 'column',
    },
  },
  machineAccountRow: {
    display: 'flex',
    flexDirection: 'column',
    gap: '12px',
  },
  machineHelpHeading: {
    display: 'grid',
    gridTemplateColumns: 'auto 1fr',
    columnGap: '8px',
    alignItems: 'center',
  },
  machineHelpTrigger: {
    gridColumn: '2',
    gridRow: '1',
  },
  machineHelp: {
    backgroundColor: {default: paper, ':hover': token('color-accent-muted')},
    borderRadius: '50%',
    borderStyle: 'none',
    color: mutedInk,
    cursor: 'pointer',
    height: '24px',
    width: '24px',
  },
  machineHelpPanel: {
    gridColumn: '1 / -1',
  },
  machineFolderActions: {
    alignItems: 'center',
    display: 'flex',
    gap: '12px',
    justifyContent: 'space-between',
  },
  machineAddFolder: {
    color: ink,
    flexShrink: 0,
    whiteSpace: 'nowrap',
  },
  machinePickerArrow: {
    flexShrink: 0,
    width: '12px',
    height: '12px',
    transform: {default: 'rotate(90deg)', ':is(button[aria-expanded="true"] *)': 'rotate(-90deg)'},
  },
  machineAccountOption: {
    alignItems: 'center',
    backgroundColor: {default: 'transparent', ':hover': paper, ':focus-visible': paper},
    borderRadius: token('radius-control'),
    borderStyle: 'none',
    color: ink,
    cursor: 'pointer',
    display: 'grid',
    font: 'inherit',
    gap: '8px',
    gridTemplateColumns: '16px minmax(0, 1fr)',
    outlineOffset: '-2px',
    padding: '10px',
    textAlign: 'left',
    width: '100%',
  },
  machineIdentityActions: {
    justifyContent: 'flex-start',
    gap: '16px',
    marginTop: '6px',
  },
  machineAccountLink: {
    backgroundColor: 'transparent',
    borderStyle: 'none',
    color: mutedInk,
    cursor: {default: 'pointer', ':disabled': 'default'},
    fontSize: typeLabel,
    minHeight: '32px',
    opacity: {':disabled': 0.6},
    padding: 0,
    textDecorationLine: {':hover': 'underline'},
    textUnderlineOffset: '3px',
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
    textAlign: 'left',
  },
  machineAccountButton: {
    marginTop: 0,
    minHeight: '38px',
  },
  machineAccountDangerButton: {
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
    display: 'flex',
    gap: '20px',
    justifyContent: 'space-between',
    padding: '10px 0',
  },
  settingsDirectoryCopy: {
    display: 'flex',
    flexDirection: 'column',
    fontSize: typeBodySmall,
    gap: '4px',
    minWidth: 0,
    overflowWrap: 'anywhere',
  },
  settingsEmptyState: {
    color: mutedInk,
    fontSize: typeBodySmall,
    margin: '16px 0',
  },
  settingsAction: {
    backgroundColor: ink,
    borderRadius: radiusPanel,
    borderStyle: 'none',
    color: paperRaised,
    cursor: 'pointer',
    fontSize: typeBodySmall,
    marginTop: '16px',
    padding: '8px 12px',
    outline: {':focus-visible': `2px solid ${green}`},
    outlineOffset: '2px',
  },
  settingsQuietAction: {
    backgroundColor: {default: paper, ':hover': token('color-accent-muted')},
    borderRadius: radiusPanel,
    borderStyle: 'none',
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
    backgroundColor: paper,
    borderRadius: radiusPanel,
    borderStyle: 'none',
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
    backgroundColor: {':hover': paper},
    borderStyle: 'none',
    color: {default: ink, ':is(:link, :visited)': ink},
    outline: {':focus-visible': `2px solid ${token('color-focus')}`},
    outlineOffset: '2px',
  },
});
