// Generate the offline Rings atlas with Node 22+, @dicebear/core and @dicebear/styles 11.2.0, @resvg/resvg-js 2.6.2, and sharp 0.34.5.
// Usage: node tools/generate-rings.mjs app/src/main/assets/dicebear/rings-11.2.0.pack
import { writeFileSync } from 'node:fs';
import { Style, Avatar } from '@dicebear/core/lite';
import rings from '@dicebear/styles/rings.json' with { type: 'json' };
import { Resvg } from '@resvg/resvg-js';
import sharp from 'sharp';

const count = 1024;
const offsets = Buffer.alloc((count + 1) * 4);
const images = [];
const style = new Style(rings);
let offset = 0;
for (let index = 0; index < count; index++) {
  const avatar = new Avatar(style, { seed: 'qitie-rings-' + index, size: 96, scale: 0.92 });
  const png = new Resvg(avatar.toString(), { font: { loadSystemFonts: false } }).render().asPng();
  const image = await sharp(png).webp({ quality: 91, alphaQuality: 95, effort: 2 }).toBuffer();
  offsets.writeUInt32BE(offset, index * 4);
  images.push(image);
  offset += image.length;
}
offsets.writeUInt32BE(offset, count * 4);
writeFileSync(process.argv[2], Buffer.concat([offsets, ...images]));
