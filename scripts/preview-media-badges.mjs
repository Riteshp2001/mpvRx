// SPDX-License-Identifier: AGPL-3.0-or-later
// Generate an offline browser QA gallery for every bundled media badge SVG:
//   node scripts/preview-media-badges.mjs <path-to-preview.html>
// The gallery checks real transparent bounds, aspect-preserving optical size,
// and both light/dark surfaces. AndroidSVG and Compose still need device testing.
import { readdirSync, readFileSync, writeFileSync } from "node:fs";
import { dirname, join, resolve } from "node:path";
import { fileURLToPath } from "node:url";

const root = resolve(dirname(fileURLToPath(import.meta.url)), "../app/src/main/assets/media_format_logos");
const output = process.argv[2];
if (!output) throw new Error("Pass the output HTML path");
const files = [];
function visit(dir, prefix = "") {
  for (const entry of readdirSync(dir, { withFileTypes: true })) {
    const name = prefix + entry.name;
    const path = join(dir, entry.name);
    if (entry.isDirectory()) visit(path, name + "/");
    else if (name.endsWith(".svg")) {
      files.push({ name, url: "data:image/svg+xml;base64," + readFileSync(path).toString("base64") });
    }
  }
}
visit(root);
writeFileSync(output, `<!doctype html>
<meta charset="utf-8">
<title>mpvRx media badge QA</title>
<style>
  * { box-sizing: border-box }
  body { font: 13px system-ui; margin: 20px; background: #d8dce1; color: #232323 }
  h1 { font-size: 20px; margin: 0 0 6px }
  #grid { display: grid; grid-template-columns: repeat(5,minmax(0,1fr)); gap: 6px; margin-top: 14px }
  article { background: #fff; border-radius: 6px; overflow: hidden }
  header { padding: 5px; overflow-wrap: anywhere; font: 10px system-ui; min-height: 29px }
  .samples { display: grid; grid-template-columns: repeat(2,minmax(0,1fr)); height: 54px }
  .samples > div { display: flex; align-items: center; justify-content: center; overflow: hidden }
  .light { background: #fafafa; color: #1b1b20 }
  .dark { background: #141418; color: #f6f6fa }
  canvas { max-width: 100%; object-fit: contain; image-rendering: auto }
  .failure { color: #b91c1c }
  .fallback { font-weight: 650; font-size: 12px }
  #examples { display: flex; gap: 8px; flex-wrap: wrap }
  .rail { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; padding: 6px 10px; min-height: 32px; max-width: 320px; border-radius: 12px; font-weight: 600; font-size: 14px }
</style>
<h1>mpvRx media badge QA</h1><p id="result">Rendering all assets…</p><div id="examples"></div><div id="grid"></div>
<script>
const files = ${JSON.stringify(files)};
const grid = document.querySelector('#grid');
const stacked = /(^symbols\\/(dolby-vision|dolby-atmos|av1-official(?:-dark)?)\\.svg$)|(^audio\\/(dolby-digital(?:-plus|-wordmark)?|dolby-truehd|dts-hd-master-audio(?:-dark)?)\\.svg$)/;
const original = /(-dark|original-color)\\.svg$|^(resolution\\/(4k|8k)|symbols\\/(3d|av1-official)|video\\/(avc|hevc|vvc)|audio\\/(mpeg-h|mqa|dts-hd-master-audio)|codecs\\/(vp[6789]|theora|flac|aac|ape|matroska|webm|3gp|musepack|vorbis|speex)|images\\/webp)\\.svg$/;
const framed = /^(resolution|channels)\\/|^video\\/\\d+-bit\\.svg$/;
function size(name, aspect) {
  const scale = framed.test(name) ? .83 : stacked.test(name) ? .91 : aspect < 1.5 ? .86 : aspect < 2.5 ? .86-(aspect-1.5)*.07 : aspect < 3.5 ? .79-(aspect-2.5)*.09 : aspect < 4.5 ? .70-(aspect-3.5)*.08 : .62;
  const height = Math.min(20 * scale, 82 / aspect);
  return height < 10.4 || height*aspect < 12 ? null : [aspect * height, height];
}
function linear(value) { const s=value/255; return s<=.04045?s/12.92:((s+.055)/1.055)**2.4; }
function score(pixels, lum) {
  let good=0, total=0;
  for(let i=0;i<pixels.length;i+=4) if(pixels[i+3]>=192) {
    const b=.2126*linear(pixels[i])+.7152*linear(pixels[i+1])+.0722*linear(pixels[i+2]);
    total++; if((Math.max(b,lum)+.05)/(Math.min(b,lum)+.05)>=3)good++;
  }
  return total?good/total:0;
}
async function render(file) {
  const img=new Image(); img.src=file.url; await img.decode();
  const svg = new DOMParser().parseFromString(atob(file.url.split(',')[1]), 'image/svg+xml').documentElement;
  if (svg.localName !== 'svg') throw new Error('Invalid SVG');
  const vb=svg.getAttribute('viewBox')?.trim().split(/[ ,]+/).map(Number);
  const w=vb?.[2]||img.naturalWidth,h=vb?.[3]||img.naturalHeight,scale=512/Math.max(w,h);
  const src=document.createElement('canvas'); src.width=Math.max(1,Math.ceil(w*scale));src.height=Math.max(1,Math.ceil(h*scale));
  const ctx=src.getContext('2d',{willReadFrequently:true});ctx.drawImage(img,0,0,src.width,src.height);
  const p=ctx.getImageData(0,0,src.width,src.height).data;
  let l=src.width,t=src.height,r=-1,b=-1;
  for(let y=0;y<src.height;y++) for(let x=0;x<src.width;x++) if(p[(y*src.width+x)*4+3]){
    l=Math.min(l,x);t=Math.min(t,y);r=Math.max(r,x);b=Math.max(b,y);
  }
  if(r<l||b<t)throw new Error('No visible ink');
  return {src,p,l,t,w:r-l+1,h:b-t+1};
}
function drawBadge(art, name, optical, dark){
  const canvas=document.createElement('canvas');
  canvas.width=Math.ceil(optical[0]*3);canvas.height=Math.ceil(optical[1]*3);
  canvas.style.width=optical[0]+'px';canvas.style.height=optical[1]+'px';
  const ctx=canvas.getContext('2d');
  ctx.drawImage(art.src,art.l,art.t,art.w,art.h,0,0,canvas.width,canvas.height);
  if(!original.test(name)){ctx.globalCompositeOperation='source-in';ctx.fillStyle=dark?'#f6f6fa':'#1b1b20';ctx.fillRect(0,0,canvas.width,canvas.height);}
  else if(score(art.p,dark ? .008 : .956)<.72){
    const plate=score(art.p,.008)>score(art.p,.98)?'#17171b':'#fdfdfd';
    canvas.style.background=plate;canvas.style.borderRadius='2px';
  }
  return canvas;
}
let passed=0, failed=0, textFallbacks=0;
const artwork=new Map();
for (const file of files) {
  const card=document.createElement('article'); const head=document.createElement('header');head.textContent=file.name;card.append(head);
  const samples=document.createElement('div');samples.className='samples';card.append(samples);grid.append(card);
  try {
    const art=await render(file), optical=size(file.name,art.w/art.h);
    artwork.set(file.name,{art,optical});
    for(const dark of [false,true]){
      const cell=document.createElement('div');cell.className=dark?'dark':'light';samples.append(cell);
      if(!optical){cell.classList.add('fallback');cell.textContent=file.name.split('/').pop().replace('.svg','');continue;}
      cell.append(drawBadge(art,file.name,optical,dark));
    }
    passed++;if(!optical)textFallbacks++;
  } catch(error){failed++;head.classList.add('failure');head.textContent+=' — '+error;}
}
const examples=[
  ['1080p','AVC','AAC'],
  [['resolution/4k.svg','resolution/4k-dark.svg'],'HEVC','symbols/dolby-vision.svg','symbols/dolby-atmos.svg','7.1'],
  [['resolution/4k.svg','resolution/4k-dark.svg'],['symbols/av1-official.svg','symbols/av1-official-dark.svg'],['video/alternates/hdr10-plus-original-color.svg','video/hdr10-plus-color-dark.svg'],['audio/dts-hd-master-audio.svg','audio/dts-hd-master-audio-dark.svg'],'5.1'],
  ['720p','VP8','audio/dolby-digital-wordmark.svg','5.1'],
];
for(const sample of examples)for(const dark of [false,true]){
  const rail=document.createElement('div');rail.className='rail '+(dark?'dark':'light');
  for(const entry of sample){
    const name=Array.isArray(entry)?entry[dark?1:0]:entry;
    const asset=artwork.get(name);
    if(asset?.optical)rail.append(drawBadge(asset.art,name,asset.optical,dark));
    else {const text=document.createElement('span');text.textContent=name;rail.append(text);}
  }
  document.querySelector('#examples').append(rail);
}
document.querySelector('#result').textContent=passed+' / '+files.length+' SVGs rendered; '+failed+' failed; '+textFallbacks+' long assets use text fallback. Artwork shown at 20px rail scale.';
document.body.dataset.qa=failed===0?'pass':'fail';
</script>`.replace("<script>", '<script type="module">'));
console.log(`Wrote ${files.length} SVGs to ${output}`);
