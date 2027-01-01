// SPDX-License-Identifier: GPL-3.0-only
import { build } from 'esbuild';
import { readFile, writeFile } from 'node:fs/promises';
import { fileURLToPath } from 'node:url';
import { gzipSync } from 'node:zlib';

const root = new URL('./', import.meta.url);
const result = await build({
  absWorkingDir: fileURLToPath(root),
  entryPoints: ['queue.js'], format: 'iife', bundle: true, minify: true,
  target: 'chrome90', write: false, metafile: true, legalComments: 'none',
  define: { 'process.env.NODE_ENV': '"production"' },
  banner: { js: '/*! Ondia · GPL-3.0-only | Motion · MIT · LICENSE-motion.txt | tools/queue-motion/queue.js */' },
});
const js = result.outputFiles[0].text;
const size = gzipSync(js).length;
const inputs = Object.keys(Object.values(result.metafile.outputs)[0].inputs);
const modules = new Set(inputs.filter(p => p.startsWith('node_modules/')).map(p => p.split('/')[1]));
modules.add('motion');
const notices = new Map();
for (const name of [...modules].sort()) {
  if (!['motion', 'motion-utils', 'motion-dom', 'framer-motion'].includes(name)) throw Error('Dependencia inesperada ' + name);
  const dir = new URL('node_modules/' + name + '/', root);
  const pkg = JSON.parse(await readFile(new URL('package.json', dir)));
  const notice = (await readFile(new URL('LICENSE.md', dir), 'utf8')).trim();
  if (!notices.has(notice)) notices.set(notice, []);
  notices.get(notice).push(name + ' ' + pkg.version);
}
const license = [...notices].map(([notice, names]) => names.join(', ') + '\n\n' + notice + '\n').join('\n');
for (const target of ['Mac/ui', 'Ondia/app/src/main/assets']) {
  for (const [file, text] of [['queue-motion.js', js], ['LICENSE-motion.txt', license]]) {
    const dest = new URL('../../' + target + '/' + file, root);
    if (process.argv.includes('--check')) {
      if (await readFile(dest, 'utf8') !== text) throw Error('Vuelve a generar ' + target + '/' + file);
    } else await writeFile(dest, text);
  }
}
console.log('Cola de Android y Mac · ' + Buffer.byteLength(js) + ' bytes · ' + size + ' bytes gzip');
