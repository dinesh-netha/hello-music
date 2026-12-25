// Generates multi-resolution Windows .ico, macOS .icns and .png application icons for Hello Music Desktop
// from web/app/public/favicon.svg using @resvg/resvg-js.
import { mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import { join } from 'node:path';
import { createRequire } from 'node:module';
import { fileURLToPath } from 'node:url';

const requireFromExt = createRequire(new URL('../extension/package.json', import.meta.url));
const { Resvg } = requireFromExt('@resvg/resvg-js');

const svgPath = fileURLToPath(new URL('../app/public/favicon.svg', import.meta.url));
const iconsDir = fileURLToPath(new URL('../src-tauri/icons', import.meta.url));
mkdirSync(iconsDir, { recursive: true });

const svg = readFileSync(svgPath, 'utf8');

function renderPng(size) {
  const resvg = new Resvg(svg, {
    fitTo: { mode: 'width', value: size },
  });
  return Buffer.from(resvg.render().asPng());
}

/** Packs PNG buffers into a standard Windows Vista+ multi-resolution ICO file. */
function buildIco(sizes) {
  const images = sizes.map((size) => ({ size, png: renderPng(size) }));
  const headerSize = 6;
  const dirEntrySize = 16;
  let dataOffset = headerSize + dirEntrySize * images.length;

  const header = Buffer.alloc(headerSize);
  header.writeUInt16LE(0, 0); // Reserved
  header.writeUInt16LE(1, 2); // Type 1 = ICO
  header.writeUInt16LE(images.length, 4);

  const dirEntries = [];
  for (const { size, png } of images) {
    const entry = Buffer.alloc(dirEntrySize);
    entry.writeUInt8(size >= 256 ? 0 : size, 0); // Width (0 = 256)
    entry.writeUInt8(size >= 256 ? 0 : size, 1); // Height (0 = 256)
    entry.writeUInt8(0, 2); // Palette
    entry.writeUInt8(0, 3); // Reserved
    entry.writeUInt16LE(1, 4); // Color planes
    entry.writeUInt16LE(32, 6); // Bits per pixel
    entry.writeUInt32LE(png.length, 8);
    entry.writeUInt32LE(dataOffset, 12);
    dirEntries.push(entry);
    dataOffset += png.length;
  }

  return Buffer.concat([header, ...dirEntries, ...images.map((i) => i.png)]);
}

writeFileSync(join(iconsDir, '32x32.png'), renderPng(32));
writeFileSync(join(iconsDir, '128x128.png'), renderPng(128));
writeFileSync(join(iconsDir, '128x128@2x.png'), renderPng(256));
writeFileSync(join(iconsDir, 'icon.png'), renderPng(512));
writeFileSync(join(iconsDir, 'icon.ico'), buildIco([16, 24, 32, 48, 64, 128, 256]));

/** Packs PNG buffers into an Apple .icns file: 'icns', the total length, then a type and length before each image. */
function buildIcns(entries) {
  const chunk = (type, data) => {
    const header = Buffer.alloc(8);
    header.write(type, 0, 'latin1');
    header.writeUInt32BE(data.length + 8, 4);
    return Buffer.concat([header, data]);
  };
  return chunk('icns', Buffer.concat(entries.map(([type, size]) => chunk(type, renderPng(size)))));
}

writeFileSync(
  join(iconsDir, 'icon.icns'),
  buildIcns([['icp4', 16], ['icp5', 32], ['ic07', 128], ['ic08', 256], ['ic09', 512], ['ic10', 1024], ['ic11', 32], ['ic12', 64], ['ic13', 256], ['ic14', 512]]),
);

console.log('Generated Hello Music Desktop icons in web/src-tauri/icons');
