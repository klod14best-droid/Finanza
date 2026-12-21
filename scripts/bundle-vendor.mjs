import fs from 'node:fs';
import path from 'node:path';

const vendorDir = path.resolve('www/vendor');
fs.mkdirSync(vendorDir, { recursive: true });

function copyFirst(candidates, destName) {
  for (const rel of candidates) {
    const src = path.resolve(rel);
    if (fs.existsSync(src)) {
      const dest = path.join(vendorDir, destName);
      fs.copyFileSync(src, dest);
      const kb = (fs.statSync(dest).size / 1024).toFixed(1);
      console.log(`✅ Bundled ${destName} (${kb} KB) from ${rel}`);
      return;
    }
  }
  throw new Error(`Missing vendor file for ${destName}. Tried: ${candidates.join(', ')}`);
}

copyFirst(
  ['node_modules/chart.js/dist/chart.umd.min.js', 'node_modules/chart.js/dist/chart.umd.js'],
  'chart.umd.min.js'
);
copyFirst(
  ['node_modules/pdfjs-dist/build/pdf.min.js', 'node_modules/pdfjs-dist/build/pdf.js'],
  'pdf.min.js'
);
copyFirst(
  ['node_modules/xlsx/dist/xlsx.full.min.js'],
  'xlsx.full.min.js'
);
