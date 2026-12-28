import * as stylex from '@stylexjs/stylex';
import {controlStyles} from '../../../components/design-system/stylex/controls.js';
import {composerStyles as classicComposer} from '../../../components/my-agent-classic-ui/stylex/composer.js';
import {styles as classicStyles} from '../../../components/my-agent-classic-ui/stylex/recipes.js';
import {controlsStyles as classicControls} from '../../../components/my-agent-classic-ui/stylex/controls.js';
import {settingsStyles as classicSettings} from '../../../components/my-agent-classic-ui/stylex/settings.js';
import {adminStyles as classicAdmin} from '../../../components/my-agent-classic-ui/stylex/admin.js';
import {shellStyles as classicShell} from '../../../components/my-agent-classic-ui/stylex/shell.js';
import {composerStyles as graphiteComposer} from '../../../components/my-agent-graphite-ui/stylex/composer.js';
import {styles as graphiteStyles} from '../../../components/my-agent-graphite-ui/stylex/recipes.js';
import {controlsStyles as graphiteControls} from '../../../components/my-agent-graphite-ui/stylex/controls.js';
import {settingsStyles as graphiteSettings} from '../../../components/my-agent-graphite-ui/stylex/settings.js';
import {adminStyles as graphiteAdmin} from '../../../components/my-agent-graphite-ui/stylex/admin.js';
import {shellStyles as graphiteShell} from '../../../components/my-agent-graphite-ui/stylex/shell.js';
import {composerStyles as minimalComposer} from '../../../components/my-agent-minimal-ui/stylex/composer.js';
import {styles as minimalStyles} from '../../../components/my-agent-minimal-ui/stylex/recipes.js';
import {controlsStyles as minimalControls} from '../../../components/my-agent-minimal-ui/stylex/controls.js';
import {settingsStyles as minimalSettings} from '../../../components/my-agent-minimal-ui/stylex/settings.js';
import {adminStyles as minimalAdmin} from '../../../components/my-agent-minimal-ui/stylex/admin.js';
import {shellStyles as minimalShell} from '../../../components/my-agent-minimal-ui/stylex/shell.js';
import {styles as baseStyles} from './base.js';

function recipes(styles) {
  return Object.freeze({
    attrs(name, variants = []) {
      return stylex.props(styles[name], ...variants.map(key => styles[key]).filter(Boolean));
    },
  });
}

// Unmigrated pages and neutral primitives use the base bridge.
const base = recipes({...baseStyles, ...controlStyles});
const classic = recipes({...classicStyles, ...classicComposer, ...classicShell, ...classicControls, ...classicSettings, ...classicAdmin});
const graphite = recipes({...graphiteStyles, ...graphiteComposer, ...graphiteShell, ...graphiteControls, ...graphiteSettings, ...graphiteAdmin});
const minimal = recipes({...minimalStyles, ...minimalComposer, ...minimalShell, ...minimalControls, ...minimalSettings, ...minimalAdmin});

export function markdownPresentation() {
  return Object.fromEntries(Object.keys(classicStyles)
    .filter((name) => name.startsWith('folioMarkdown'))
    .map((name) => [name.slice('folio'.length).replace(/[A-Z]|\d+/g, (part) => `-${part.toLowerCase()}`)
      .slice(1), classic.attrs(name)]));
}

const bridge = Object.freeze({ ...base, classic, graphite, minimal, markdownPresentation });
globalThis.MyAgentStylex = bridge;
globalThis.WebUiStylex = base;
