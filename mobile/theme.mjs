// Mode clair / sombre automatique pour AutoPart. A lancer depuis le dossier mobile : node theme.mjs
import { readFileSync, writeFileSync, readdirSync, statSync } from 'node:fs';
import { join } from 'node:path';

// nom : [couleur claire (actuelle), couleur sombre]
const vars = {
  bg: ['#f4f7fd', '#0b1220'], soft: ['#eaf1ff', '#111c30'], card: ['#ffffff', '#17223a'],
  ink: ['#101c2e', '#eef3fb'], muted: ['#5a6779', '#a7b4c8'], line: ['#e3e9f4', '#2b3855'],
  chip: ['#eef2f9', '#222f4b'], pill: ['#dbe7ff', '#233a6b'], accent: ['#1652d9', '#8ab0ff'],
  ok: ['#0f6b37', '#7ee2a4'], 'ok-bg': ['#e3f5ea', '#12331f'],
  warn: ['#a8470a', '#ffb884'], 'warn-bg': ['#fff3e9', '#3a2414'],
  err: ['#b42318', '#ff9d94'], 'err-bg': ['#fdecec', '#3d1a1a']
};

const always = {
  '#f4f7fd': 'bg', '#eaf1ff': 'soft', '#101c2e': 'ink', '#5a6779': 'muted',
  '#dfe6f2': 'line', '#e8edf5': 'line', '#c5d3ec': 'line', '#b9c8e4': 'line',
  '#eef2f9': 'chip', '#dbe7ff': 'pill', '#e3f5ea': 'ok-bg', '#0f6b37': 'ok',
  '#fff0e5': 'warn-bg', '#fff6ef': 'warn-bg', '#a8470a': 'warn', '#a8380a': 'warn',
  '#7a3306': 'warn', '#7a5600': 'warn', '#fdecec': 'err-bg', '#9b1c1c': 'err', '#b42318': 'err'
};

const isText = p => ['color', '--color', '--color-selected', '--color-focused', '--icon-color'].includes(p);

function convert(source) {
  return source.replace(/(?<![\w-])(-{0,2}[a-z][a-z-]*)(\s*:\s*)([^;{}\n]+)/g, (all, prop, sep, value) => {
    let out = value.replace(/#[0-9a-fA-F]+/g, hex => {
      const h = hex.toLowerCase();
      if (always[h]) return `var(--ap-${always[h]})`;
      // blanc : seulement les fonds (le texte blanc sur bleu reste blanc)
      if ((h === '#fff' || h === '#ffffff') && /^(--)?background/.test(prop)) return 'var(--ap-card)';
      if (h === '#1652d9' && isText(prop)) return 'var(--ap-accent)';
      if (h === '#d92d20' && prop === 'color') return 'var(--ap-err)';
      return hex;
    });
    if (isText(prop)) out = out.replace('var(--blue)', 'var(--ap-accent)');
    return prop + sep + out;
  });
}

const walk = dir => readdirSync(dir).flatMap(name => {
  const path = join(dir, name);
  return statSync(path).isDirectory() ? walk(path) : [path];
});

const files = [...walk('src/app').filter(f => /\.(ts|scss)$/.test(f) && !f.endsWith('.spec.ts')), 'src/global.scss'];
for (const file of files) {
  const before = readFileSync(file, 'utf8');
  const after = convert(before);
  if (after !== before) { writeFileSync(file, after); console.log('modifie', file); }
}

const list = i => Object.entries(vars).map(([k, v]) => `  --ap-${k}: ${v[i]};`).join('\n');
const themeFile = 'src/theme/variables.scss';
const theme = readFileSync(themeFile, 'utf8');
if (!theme.includes('--ap-bg')) {
  writeFileSync(themeFile, `${theme}
/* AutoPart : theme clair / sombre */
:root {
  color-scheme: light dark;
${list(0)}
}

@media (prefers-color-scheme: dark) {
  :root {
${list(1)}
  }

  :root.ios, :root.md {
    --ion-background-color: var(--ap-bg);
    --ion-background-color-rgb: 11, 18, 32;
    --ion-text-color: var(--ap-ink);
    --ion-text-color-rgb: 238, 243, 251;
    --ion-toolbar-background: var(--ap-soft);
    --ion-item-background: var(--ap-card);
    --ion-card-background: var(--ap-card);
    --ion-tab-bar-background: var(--ap-card);
    --ion-overlay-background-color: var(--ap-card);
  }
}
`);
  console.log('modifie', themeFile);
}

const html = readFileSync('src/index.html', 'utf8')
  .replace(/<meta name="color-scheme"[^>]*>/, '<meta name="color-scheme" content="light dark" />')
  .replace(/<meta name="theme-color"[^>]*>(\s*<meta name="theme-color"[^>]*>)?/,
    '<meta name="theme-color" content="#eaf1ff" media="(prefers-color-scheme: light)" />\n' +
    '    <meta name="theme-color" content="#111c30" media="(prefers-color-scheme: dark)" />');
writeFileSync('src/index.html', html);
console.log('Theme applique.');