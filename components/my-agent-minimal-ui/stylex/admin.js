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
const greenWash = token('color-accent-muted');
const successWash = token('color-success-muted');
const red = token('color-danger');
const redWash = token('color-danger-muted');
const sans = token('font-family-sans');
const display = token('font-family-display');
const mono = token('font-family-mono');
const typeMicro = token('type-micro-size');
const typeCaption = token('type-caption-size');
const typeLabel = token('type-label-size');
const typeBodySmall = token('type-body-small-size');
const typeBody = token('type-body-size');
const radiusControl = token('radius-control');
const radiusDialog = token('radius-dialog');
const radiusPill = token('radius-pill');
const threadRailWidthVar = 'var(--my-agent-rail-width, 296px)';

export const adminStyles = stylex.create({
  accountPage: {
    backgroundColor: paperRaised,
    color: ink,
    fontFamily: sans,
    minHeight: '100dvh',
  },
  accountMasthead: {
    alignItems: 'center',
    color: ink,
    display: 'grid',
    gap: '20px',
    gridTemplateColumns: 'minmax(0, 1fr) max-content minmax(0, 1fr)',
    minHeight: '54px',
    padding: '0 24px',
    '@media (max-width: 680px)': {
      gap: '10px',
      gridTemplateColumns: 'minmax(0, 1fr) max-content',
      padding: '0 14px',
    },
  },
  accountBrand: {
    alignItems: 'baseline',
    color: 'inherit',
    display: 'flex',
    fontFamily: display,
    gap: '7px',
    textDecoration: 'none',
  },
  accountStatusMark: {
    color: mutedInk,
    fontSize: typeLabel,
    '@media (max-width: 680px)': {display: 'none'},
  },
  accountBackLink: {
    alignItems: 'center',
    color: 'inherit',
    display: 'flex',
    fontSize: typeLabel,
    gap: '6px',
    justifySelf: 'end',
    textDecoration: 'none',
  },
  accountCanvas: {
    boxSizing: 'border-box',
    display: 'flex',
    justifyContent: 'center',
    minHeight: 'calc(100dvh - 54px)',
    padding: 'clamp(28px, 7vh, 72px) 20px',
    '@media (max-width: 680px)': {padding: '18px 12px 32px'},
  },
  accountLedger: {
    alignSelf: 'flex-start',
    boxSizing: 'border-box',
    maxWidth: '760px',
    width: '100%',
  },
  accountHeading: {
    padding: '30px 34px 24px',
    '@media (max-width: 680px)': {padding: '24px 20px 19px'},
  },
  accountTitle: {
    fontFamily: display,
    fontSize: 'clamp(29px, 5vw, 42px)',
    fontWeight: 600,
    letterSpacing: '-0.025em',
    lineHeight: 1.05,
  },
  accountIntro: {
    color: mutedInk,
    fontSize: typeBody,
    lineHeight: 1.55,
    marginTop: '10px',
    maxWidth: '62ch',
  },
  adminLedger: {
    maxWidth: '1120px',
  },
  adminCanvas: {
    paddingBottom: '44px',
    paddingTop: '30px',
  },
  adminHeading: {
    paddingBottom: '18px',
    paddingTop: '20px',
  },
  adminHeadingRow: {
    alignItems: 'center',
    display: 'flex',
    gap: '18px',
    justifyContent: 'space-between',
    '@media (max-width: 680px)': {alignItems: 'flex-start', flexDirection: 'column'},
  },
  adminTitle: {
    fontSize: '28px',
  },
  adminSection: {
    padding: '22px 34px 24px',
    '@media (max-width: 680px)': {padding: '24px 20px 26px'},
  },
  adminCreateLayout: {
    alignItems: 'end',
    display: 'grid',
    gap: '32px',
    gridTemplateColumns: '220px minmax(0, 1fr)',
    '@media (max-width: 760px)': {
      alignItems: 'stretch',
      gap: '18px',
      gridTemplateColumns: '1fr',
    },
  },
  adminSectionLead: {
    minWidth: 0,
  },
  adminCreateForm: {
    alignItems: 'stretch',
    display: 'grid',
    gap: '10px',
    gridTemplateColumns: '180px minmax(220px, 1fr) max-content',
    minWidth: 0,
    '@media (max-width: 760px)': {
      gridTemplateColumns: '1fr',
    },
  },
  adminAccountsHeading: {
    alignItems: 'end',
    display: 'flex',
    gap: '28px',
    justifyContent: 'space-between',
    '@media (max-width: 680px)': {
      alignItems: 'stretch',
      flexDirection: 'column',
      gap: '18px',
    },
  },
  adminSearch: {
    display: 'flex',
    flexDirection: 'column',
    flexShrink: 0,
    gap: '7px',
    maxWidth: '360px',
    width: '40%',
    '@media (max-width: 680px)': {
      maxWidth: 'none',
      width: '100%',
    },
  },
  adminSearchLabel: {
    color: mutedInk,
    fontSize: typeLabel,
  },
  adminSearchField: {
    alignItems: 'center',
    display: 'flex',
    position: 'relative',
  },
  adminSearchInput: {
    paddingLeft: '34px',
    width: '100%',
  },
  adminSearchIcon: {
    color: mutedInk,
    left: '11px',
    pointerEvents: 'none',
    position: 'absolute',
    zIndex: 1,
  },
  adminResultsMeta: {
    color: mutedInk,
    fontFamily: mono,
    fontSize: typeCaption,
    marginTop: '18px',
  },
  adminAccountList: {
    listStyle: 'none',
    margin: '9px 0 0',
    padding: 0,
  },
  adminAccountItem: {
    marginBottom: '4px',
  },
  adminAccountDisclosure: {
    backgroundColor: paperRaised,
  },
  // The trigger of one account: the whole row is the button, laid out in columns
  // so identity, state and the account action line up down the list.
  adminAccountSummary: {
    alignItems: 'center',
    backgroundColor: {default: 'transparent', ':hover': paper, '[aria-expanded="true"]': paper},
    borderRadius: radiusControl,
    borderStyle: 'none',
    color: ink,
    cursor: 'pointer',
    display: 'grid',
    fontFamily: 'inherit',
    gap: '12px',
    gridTemplateColumns: '32px minmax(0, 1fr) max-content max-content 138px',
    outline: {':focus-visible': `2px solid ${green}`},
    outlineOffset: '-2px',
    padding: '16px 14px',
    textAlign: 'left',
    width: '100%',
    '@media (max-width: 760px)': {
      gridTemplateColumns: '32px minmax(0, 1fr) max-content',
    },
  },
  adminAccountIcon: {
    alignItems: 'center',
    color: mutedInk,
    display: 'flex',
    height: '30px',
    justifyContent: 'center',
    width: '30px',
  },
  adminAccountIdentity: {
    display: 'flex',
    flexDirection: 'column',
    fontSize: typeBodySmall,
    gap: '4px',
    minWidth: 0,
    overflowWrap: 'anywhere',
  },
  adminAccountIdentityValue: {
    overflow: 'hidden',
    textOverflow: 'ellipsis',
    whiteSpace: 'nowrap',
  },
  adminStatusPill: {
    borderRadius: radiusPill,
    fontSize: typeCaption,
    fontWeight: 700,
    padding: '5px 8px',
  },
  adminStatusPillActive: {
    backgroundColor: successWash,
    color: ink,
  },
  adminStatusPillDisabled: {
    backgroundColor: redWash,
    color: red,
  },
  adminRolePill: {
    color: mutedInk,
    fontSize: typeCaption,
    fontWeight: 650,
    padding: '4px 8px',
    '@media (max-width: 760px)': {display: 'none'},
  },
  adminDisclosureAction: {
    alignItems: 'center',
    color: ink,
    display: 'flex',
    fontSize: typeLabel,
    fontWeight: 650,
    gap: '7px',
    justifyContent: 'flex-end',
    '@media (max-width: 760px)': {display: 'none'},
  },
  adminAccountBody: {
    padding: '20px 14px 28px 58px',
    '@media (max-width: 680px)': {padding: '18px 14px 20px'},
  },
  adminAccountControls: {
    alignItems: 'start',
    display: 'flex',
    gap: '24px',
    justifyContent: 'space-between',
  },
  adminSubheading: {
    fontFamily: display,
    fontSize: '17px',
    fontWeight: 600,
    margin: 0,
  },
  adminProviderList: {
    gap: '24px',
    display: 'grid',
    gridTemplateColumns: 'repeat(3, minmax(0, 1fr))',
    marginTop: '16px',
    '@media (max-width: 900px)': {
      gridTemplateColumns: '1fr',
    },
  },
  adminProviderRow: {
    display: 'flex',
    flexDirection: 'column',
    gap: '11px',
    minWidth: 0,
  },
  adminProviderIdentity: {
    display: 'flex',
    flexDirection: 'column',
    fontSize: typeLabel,
    gap: '4px',
  },
  adminProviderActions: {
    alignItems: 'center',
    display: 'grid',
    gap: '8px',
    gridTemplateColumns: '1fr 1fr',
    minWidth: 0,
  },
  adminProviderInput: {
    gridColumn: '1 / -1',
  },
  adminSearchEmpty: {
    backgroundColor: paper,
    color: mutedInk,
    fontSize: typeBodySmall,
    margin: '9px 0 0',
    padding: '24px 14px',
    textAlign: 'center',
  },
  adminAccountPrimaryActions: {
    alignItems: 'center',
    display: 'flex',
    gap: '10px',
    '@media (max-width: 680px)': {alignItems: 'stretch', flexDirection: 'column'},
  },
  adminViewThreadsLink: {
    alignItems: 'center',
    backgroundColor: {default: paper, ':hover': greenWash},
    borderRadius: radiusDialog,
    color: ink,
    display: 'inline-flex',
    fontSize: typeLabel,
    fontWeight: 700,
    gap: '7px',
    justifyContent: 'center',
    minHeight: '40px',
    padding: '0 14px',
    textDecoration: 'none',
  },
  adminThreadPage: {
    backgroundColor: paperMuted,
    color: ink,
    display: 'grid',
    gridTemplateRows: '64px minmax(0, 1fr)',
    height: '100dvh',
    minHeight: 0,
  },
  adminThreadMasthead: {
    alignItems: 'center',
    backgroundColor: paperRaised,
    color: ink,
    display: 'grid',
    gap: '20px',
    gridTemplateColumns: 'minmax(120px, 1fr) minmax(0, 2fr) minmax(120px, 1fr)',
    padding: '0 22px',
    '@media (max-width: 680px)': {gap: '10px', gridTemplateColumns: 'auto 1fr auto', padding: '0 12px'},
  },
  adminThreadBack: {
    alignItems: 'center',
    color: 'inherit',
    display: 'flex',
    fontSize: typeBodySmall,
    gap: '7px',
    textDecoration: 'none',
  },
  adminThreadIdentity: {
    alignItems: 'center',
    display: 'flex',
    flexDirection: 'column',
    fontSize: typeBody,
    gap: '2px',
    minWidth: 0,
    overflow: 'hidden',
    textAlign: 'center',
    textOverflow: 'ellipsis',
    whiteSpace: 'nowrap',
  },
  adminThreadEyebrow: {
    color: mutedInk,
    fontSize: typeCaption,
    '@media (max-width: 680px)': {display: 'none'},
  },
  adminThreadReadOnly: {
    backgroundColor: paper,
    borderRadius: radiusControl,
    fontSize: typeLabel,
    fontWeight: 600,
    justifySelf: 'end',
    padding: '5px 8px',
  },
  adminThreadLayout: {
    display: 'grid',
    gridTemplateColumns: `${threadRailWidthVar} minmax(0, 1fr)`,
    minHeight: 0,
    overflow: 'hidden',
    '@media (max-width: 760px)': {
      gridTemplateColumns: 'minmax(0, 1fr)',
      gridTemplateRows: '250px minmax(0, 1fr)',
    },
  },
  adminThreadRail: {
    backgroundColor: paperMuted,
    minHeight: 0,
    overflow: 'hidden',
  },
  adminThreadWorkspace: {
    backgroundColor: paperRaised,
    display: 'grid',
    gridTemplateRows: 'auto minmax(0, 1fr) auto',
    minHeight: 0,
    minWidth: 0,
  },
  adminThreadSheetHeader: {
    alignItems: 'baseline',
    display: 'flex',
    gap: '14px',
    justifyContent: 'space-between',
    padding: '16px 24px',
    '@media (max-width: 680px)': {alignItems: 'flex-start', flexDirection: 'column', padding: '12px 14px'},
  },
  adminThreadSheetTitle: {
    fontFamily: display,
    fontSize: '18px',
    margin: 0,
  },
  adminThreadSheetSubtitle: {
    color: mutedInk,
    fontSize: typeCaption,
  },
  adminThreadConversation: {
    display: 'contents',
    minHeight: 0,
  },
  adminThreadCentered: {
    alignItems: 'center',
    color: mutedInk,
    display: 'flex',
    justifyContent: 'center',
    minHeight: 0,
    padding: '32px',
  },
  adminThreadFooter: {
    alignItems: 'center',
    backgroundColor: paperMuted,
    color: mutedInk,
    display: 'flex',
    fontSize: typeCaption,
    gap: '7px',
    justifyContent: 'center',
    padding: '9px 14px',
  },
  adminThreadIndexFilters: {
    display: 'grid',
    gap: '12px',
    gridTemplateColumns: 'repeat(auto-fit, minmax(min(136px, 100%), 1fr))',
    padding: '18px 34px',
    '@media (max-width: 680px)': {padding: '18px 20px'},
  },
  adminThreadIndexField: {
    color: mutedInk,
    display: 'flex',
    flexDirection: 'column',
    fontSize: typeCaption,
    fontWeight: 700,
    gap: '6px',
    minWidth: 0,
  },
  adminThreadIndexFilterActions: {
    alignItems: 'end',
    display: 'flex',
    gap: '8px',
    gridColumn: '1 / -1',
  },
  adminThreadIndexState: {
    alignItems: 'center',
    color: mutedInk,
    display: 'flex',
    flex: 1,
    justifyContent: 'center',
    minHeight: '260px',
    padding: '34px',
  },
  adminThreadIndexTableWrap: {
    overflowX: 'auto',
  },
  adminThreadIndexTable: {
    borderCollapse: 'collapse',
    fontSize: typeBodySmall,
    minWidth: '900px',
    width: '100%',
  },
  adminThreadIndexTableHeader: {
    backgroundColor: paperMuted,
    borderBottomColor: ruleStrong,
    borderBottomStyle: 'solid',
    borderBottomWidth: '1px',
    color: mutedInk,
    fontSize: typeCaption,
    letterSpacing: '0.05em',
    padding: '11px 14px',
    textAlign: 'left',
    textTransform: 'uppercase',
  },
  adminThreadIndexTableCell: {
    borderBottomColor: rule,
    borderBottomStyle: 'solid',
    borderBottomWidth: '1px',
    padding: '13px 14px',
    verticalAlign: 'middle',
  },
  adminThreadIndexThreadLink: {
    color: ink,
    display: 'flex',
    flexDirection: 'column',
    gap: '4px',
    maxWidth: '420px',
    textDecoration: 'none',
  },
  adminThreadIndexAccount: {
    display: 'flex',
    flexDirection: 'column',
    gap: '4px',
    maxWidth: '240px',
    overflowWrap: 'anywhere',
  },
  adminThreadIndexPagination: {
    alignItems: 'center',
    color: mutedInk,
    display: 'flex',
    fontSize: typeCaption,
    gap: '14px',
    justifyContent: 'flex-end',
    padding: '16px 34px 20px',
  },
  adminThreadIndexTags: {
    display: 'flex',
    flexWrap: 'wrap',
    gap: '4px',
    marginTop: '5px',
  },
  adminThreadIndexTag: {
    backgroundColor: paper,
    borderRadius: radiusControl,
    color: mutedInk,
    fontSize: typeMicro,
    padding: '1px 6px',
  },
  adminThreadIndexTagFilters: {
    display: 'flex',
    flexWrap: 'wrap',
    gap: '5px',
  },
  adminThreadIndexTagFilter: {
    backgroundColor: paper,
    borderRadius: radiusControl,
    borderStyle: 'none',
    color: mutedInk,
    cursor: 'pointer',
    fontFamily: 'inherit',
    fontSize: typeMicro,
    padding: '3px 7px',
  },
  adminThreadIndexTagFilterSelected: {
    backgroundColor: greenWash,
    color: green,
  },
  adminThreadIndexTagOwner: {
    color: mutedInk,
    fontSize: typeMicro,
  },
  adminLabelSection: {
    alignItems: 'end',
    display: 'grid',
    gap: '24px',
    gridTemplateColumns: 'minmax(180px, 1fr) minmax(280px, 1.4fr)',
    marginBottom: '20px',
    '@media (max-width: 680px)': {
      alignItems: 'stretch',
      gap: '12px',
      gridTemplateColumns: '1fr',
    },
  },
  adminLabelActions: {
    alignItems: 'center',
    display: 'grid',
    gap: '10px',
    gridTemplateColumns: 'minmax(0, 1fr) max-content',
  },
  adminAccountControlsSeparated: {
    paddingTop: '20px',
  },
});
