// Generates multi-resolution Windows .ico, macOS .icns and .png application icons for Hello Music Desktop
// from the logo, branding/logo.png.
import { mkdirSync, writeFileSync } from 'node:fs';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { logoPng } from './logo-png.mjs';

const iconsDir = fileURLToPath(new URL('../src-tauri/icons', import.meta.url));
mkdirSync(iconsDir, { recursive: true });

/** Packs PNG buffers into a standard Windows Vista+ multi-resolution ICO file. */
function buildIco(sizes) {
  const images = sizes.map((size) => ({ size, png: logoPng(size) }));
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

writeFileSync(join(iconsDir, '32x32.png'), logoPng(32));
writeFileSync(join(iconsDir, '128x128.png'), logoPng(128));
writeFileSync(join(iconsDir, '128x128@2x.png'), logoPng(256));
writeFileSync(join(iconsDir, 'icon.png'), logoPng(512));
writeFileSync(join(iconsDir, 'icon.ico'), buildIco([16, 24, 32, 48, 64, 128, 256]));

/** macOS draws an app's icon on 824 of its 1024, so that every icon in the Dock is one size. */
const MAC_MARGIN = 100 / 1024;

/** Packs PNG buffers into an Apple .icns file: 'icns', the total length, then a type and length before each image. */
function buildIcns(entries) {
  const chunk = (type, data) => {
    const header = Buffer.alloc(8);
    header.write(type, 0, 'latin1');
    header.writeUInt32BE(data.length + 8, 4);
    return Buffer.concat([header, data]);
  };
  return chunk('icns', Buffer.concat(entries.map(([type, size]) => chunk(type, logoPng(size, MAC_MARGIN)))));
}

writeFileSync(
  join(iconsDir, 'icon.icns'),
  buildIcns([['icp4', 16], ['icp5', 32], ['ic07', 128], ['ic08', 256], ['ic09', 512], ['ic10', 1024], ['ic11', 32], ['ic12', 64], ['ic13', 256], ['ic14', 512]]),
);

console.log('Generated Hello Music Desktop icons in web/src-tauri/icons');
