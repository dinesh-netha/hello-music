// The Hello Music logo (branding/logo.png) as a PNG of any size, for the icon scripts.
import { readFileSync } from 'node:fs';
import { createRequire } from 'node:module';

const requireFromExt = createRequire(new URL('../extension/package.json', import.meta.url));
const { Resvg } = requireFromExt('@resvg/resvg-js');

const LOGO_SIZE = 1024;
const logo = readFileSync(new URL('../../branding/logo.png', import.meta.url));

function draw(png, size, margin = 0) {
  const side = size - margin * 2;
  const href = `data:image/png;base64,${png.toString('base64')}`;
  const svg = `<svg xmlns="http://www.w3.org/2000/svg" width="${size}" height="${size}"><image x="${margin}" y="${margin}" width="${side}" height="${side}" href="${href}"/></svg>`;
  return Buffer.from(new Resvg(svg).render().asPng());
}

/** `margin` is the clear space on each side, as a share of the size. */
export function logoPng(size, margin = 0) {
  const inset = Math.round(size * margin);
  let png = logo;
  // Halved step by step: shrunk in one go, the small sizes would skip most of the picture and come out jagged.
  for (let side = LOGO_SIZE / 2; side >= size - inset * 2; side /= 2) png = draw(png, side);
  return draw(png, size, inset);
}
