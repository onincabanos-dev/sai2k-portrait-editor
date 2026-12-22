// SAI2K Portrait Engine — read-only player-code lookup and portrait decoding.
// It never modifies the selected PORTRAIT.CDF.
const I=[[2,8],[5,17],[9,29],[13,42],[18,60],[24,80],[33,106],[47,183]],D=[3,6,11,16,23,32,41,64];
const A="-3 -6 -9 -15 2 5 8 14|-3 -7 -10 -13 2 6 9 12|-2 -5 -8 -13 1 4 7 12|-2 -4 -6 -13 1 3 5 12|-3 -6 -8 -12 2 5 7 11|-3 -7 -9 -11 2 6 8 10|-4 -7 -8 -11 3 6 7 10|-3 -5 -8 -11 2 4 7 10|-2 -6 -8 -10 1 5 7 9|-2 -5 -8 -10 1 4 7 9|-2 -4 -8 -10 1 3 7 9|-2 -5 -7 -10 1 4 6 9|-3 -4 -7 -10 2 3 6 9|-1 -2 -3 -10 0 1 2 9|-4 -6 -8 -9 3 5 7 8|-3 -5 -7 -9 2 4 6 8".split('|').map(r=>r.split(' ').map(Number));
const c=v=>v<0?0:v>255?255:v,e4=v=>v*17,e5=v=>v<<3|v>>2,e6=v=>v<<2|v>>4,e7=v=>v<<1|v>>6;
function rgb(b,o){const w=k=>(b[k]<<24|b[k+1]<<16|b[k+2]<<8|b[k+3])>>>0,H=w(o),L=w(o+4);
 const g=(hi,n)=>{const lo=hi-n+1,m=(1<<n)-1;return (lo>=32?H>>>(lo-32):hi<32?L>>>lo:(H<<(32-lo))|(L>>>lo))&m};
 const px=i=>((L>>>(16+i))&1)<<1|((L>>>i)&1),pick=P=>Array.from({length:16},(_,i)=>P[px(i)]),add=(x,t)=>x.map(v=>c(v+t));let col;
 if(g(33,1)){const B=[g(63,5),g(55,5),g(47,5)],s=[g(58,3),g(50,3),g(42,3)].map((d,k)=>B[k]+(d>3?d-8:d));
  if(s[0]<0||s[0]>31){const p=[g(60,2)<<2|g(57,2),g(55,4),g(51,4)].map(e4),q=[g(47,4),g(43,4),g(39,4)].map(e4),t=D[g(35,2)<<1|g(32,1)];return pick([p,add(q,t),q,add(q,-t)])}
  if(s[1]<0||s[1]>31){let p=[g(62,4),g(58,3)<<1|g(52,1),g(51,1)<<3|g(49,3)],q=[g(46,4),g(42,4),g(38,4)];const n=a=>a[0]<<8|a[1]<<4|a[2],t=D[g(34,1)<<2|g(32,1)<<1|(n(p)>=n(q))];p=p.map(e4);q=q.map(e4);return pick([add(p,t),add(p,-t),add(q,t),add(q,-t)])}
  if(s[2]<0||s[2]>31){const O=[e6(g(62,6)),e7(g(56,1)<<6|g(54,6)),e6(g(48,1)<<5|g(44,2)<<3|g(41,3))],h=[e6(g(38,5)<<1|g(32,1)),e7(g(31,7)),e6(g(24,6))],V=[e6(g(18,6)),e7(g(12,7)),e6(g(5,6))];
   return Array.from({length:16},(_,i)=>O.map((o,k)=>c(((i>>2)*(h[k]-o)+(i&3)*(V[k]-o)+4*o+2)>>2)))}
  col=[B.map(e5),s.map(e5)]}
 else col=[[g(63,4),g(55,4),g(47,4)].map(e4),[g(59,4),g(51,4),g(43,4)].map(e4)];
 const tb=[g(39,3),g(36,3)],f=g(32,1);
 return Array.from({length:16},(_,i)=>{const s=(f?i&3:i>>2)>>1,p=px(i);return add(col[s],I[tb[s]][p&1]*(p&2?-1:1))})}
function alpha(b,o){let v=0;for(let k=2;k<8;k++)v=v*256+b[o+k];const t=A[b[o+1]&15],m=b[o+1]>>4;return Array.from({length:16},(_,i)=>c(b[o]+t[Math.floor(v/2**(45-3*i))&7]*m))}
function dec(d,off,s){const p=new Uint8Array(s*s*4),n=s/4;for(let k=0;k<n*n;k++){const C=rgb(d,off+k*16+8),a=alpha(d,off+k*16);for(let i=0;i<16;i++)p.set([...C[i],a[i]],(((k/n|0)*4+(i&3))*s+(k%n)*4+(i>>2))*4)}return p;}
const crcCodes=new Map();
{
 const table=new Uint32Array(256);
 for(let n=0;n<256;n++){let v=n;for(let k=0;k<8;k++)v=(v&1)?(0xEDB88320^(v>>>1)):(v>>>1);table[n]=v>>>0;}
 for(let i=0;i<20000;i++){const code=String(i).padStart(4,'0');let v=0xFFFFFFFF;for(const ch of code)v=table[(v^ch.charCodeAt(0))&255]^(v>>>8);crcCodes.set((v^0xFFFFFFFF)>>>0,code);}
}
const pe=id=>document.getElementById(id);
async function peInflate(bytes,expected){
 const ds=new DecompressionStream('deflate'),writer=ds.writable.getWriter(),reader=ds.readable.getReader(),chunks=[];let total=0;
 const reading=(async()=>{while(true){const r=await reader.read();if(r.done)break;chunks.push(r.value);total+=r.value.length;}})();
 await writer.write(bytes);await writer.close();await reading;const out=new Uint8Array(total);let at=0;for(const part of chunks){out.set(part,at);at+=part.length;}if(out.length!==expected)throw new Error('Unpacked-size mismatch');return out;
}
async function peInflatePadded(bytes,expected){
 try{return await peInflate(bytes,expected)}catch(first){let end=bytes.length-1;while(end>=0&&bytes[end]===0)end--;const zeros=bytes.length-1-end;if(!zeros)throw first;for(let extra=0;extra<=Math.min(3,zeros);extra++){try{return await peInflate(bytes.subarray(0,end+1+extra),expected)}catch(e){}}throw first;}
}
function peRender(bytes,canvas){
 if(bytes.length<65536)throw new Error('Texture data is shorter than expected.');const rgba=dec(bytes,0,256);canvas.width=canvas.height=256;const ctx=canvas.getContext('2d'),image=ctx.createImageData(256,256);image.data.set(rgba);ctx.putImageData(image,0,0);
}
let pePlayers=[];
let peFileBytes=null;
let peShowVersion=0;
let pePage=0;
const pePageSize=20;
let peThumbObserver=null;
async function peDecodeInto(p,canvas){
 const payload=await peInflatePadded(peFileBytes.subarray(p.offset+16,p.offset+p.size),87408);
 peRender(payload,canvas);
}
async function peShow(){
 const version=++peShowVersion;
 if(peThumbObserver){peThumbObserver.disconnect();peThumbObserver=null;}
 const query=(pe('playerCodeSearch').value||'').trim().toLowerCase(),matches=pePlayers.filter(p=>!query||p.code.includes(query));
 const pageCount=Math.max(1,Math.ceil(matches.length/pePageSize));pePage=Math.min(pePage,pageCount-1);
 const start=pePage*pePageSize,visible=matches.slice(start,start+pePageSize);
 pe('playerCodeCount').textContent=matches.length+' player portrait(s) · showing '+(matches.length?start+1:0)+'–'+Math.min(start+pePageSize,matches.length);
 const list=pe('playerPortraitList');list.replaceChildren();
 let nav=pe('portraitPagination');if(!nav){nav=document.createElement('div');nav.id='portraitPagination';nav.style.cssText='display:flex;align-items:center;justify-content:center;gap:12px;flex-wrap:wrap;margin:12px 0;';list.parentNode.insertBefore(nav,list);}
 nav.replaceChildren();
 const back=document.createElement('button');back.type='button';back.textContent='← Back';back.disabled=pePage===0;back.onclick=()=>{pePage--;peShow().catch(err=>pe('playerCodeStatus').textContent='Player list error: '+err.message);};
 const pageLabel=document.createElement('span');pageLabel.textContent='Page '+(pePage+1)+' of '+pageCount;
 const next=document.createElement('button');next.type='button';next.textContent='Next →';next.disabled=pePage>=pageCount-1;next.onclick=()=>{pePage++;peShow().catch(err=>pe('playerCodeStatus').textContent='Player list error: '+err.message);};
 nav.append(back,pageLabel,next);
 const cards=[];
 for(const p of visible){
  const card=document.createElement('button');card.type='button';card.className='portrait-result';
  const canvas=document.createElement('canvas');canvas.width=canvas.height=256;
  const label=document.createElement('span');label.textContent='LOADING · PLAYER CODE '+p.code;
  card.append(canvas,label);list.append(card);const item={p,canvas,card,label,promise:null,loaded:false};cards.push(item);
  card.onclick=async()=>{try{
   await loadThumb(item);
   const target=pe('selectedPlayerCanvas'),ctx=target.getContext('2d');target.width=target.height=256;ctx.clearRect(0,0,256,256);ctx.drawImage(canvas,0,0);
   pe('selectedPlayerCode').textContent='PLAYER CODE '+p.code;pe('selectedPlayerPreview').hidden=false;
   const recordStatus=pe('playerRecordStatus');if(recordStatus){recordStatus.textContent='TARGET PLAYER SELECTED · '+p.code+'. Choose an NBA team and import a jersey reference below.';recordStatus.dataset.playerCode=p.code;}
   const jerseyCanvas=pe('jerseyTargetCanvas'),jerseyTitle=pe('jerseyTargetTitle');if(jerseyCanvas){const jctx=jerseyCanvas.getContext('2d');jerseyCanvas.width=jerseyCanvas.height=256;jctx.clearRect(0,0,256,256);jctx.drawImage(canvas,0,0);}if(jerseyTitle)jerseyTitle.textContent='TARGET PLAYER · '+p.code;
   pe('selectedPlayerPreview').scrollIntoView({behavior:'smooth',block:'center'});
   pe('playerCodeStatus').textContent='Ready · '+pePlayers.length.toLocaleString()+' player-code portraits indexed. Original CDF unchanged.';
  }catch(err){pe('playerCodeStatus').textContent='Could not decode '+p.code+': '+err.message;}};
 }
 async function loadThumb(item){
  if(item.loaded)return;if(item.promise)return item.promise;
  item.promise=(async()=>{try{await peDecodeInto(item.p,item.canvas);item.loaded=true;item.label.textContent='PLAYER CODE '+item.p.code;}
   catch(err){item.label.textContent='PREVIEW ERROR · '+item.p.code;item.card.title=err.message;throw err;}})();
  return item.promise;
 }
 // Decode only cards near the viewport; tapping a card also loads it on demand.
 if('IntersectionObserver' in window){
  peThumbObserver=new IntersectionObserver(entries=>{
   for(const entry of entries){if(entry.isIntersecting&&version===peShowVersion){const item=cards.find(x=>x.card===entry.target);if(item){peThumbObserver.unobserve(item.card);loadThumb(item).catch(()=>{});}}}
  },{rootMargin:'320px 0px'});
  for(const item of cards)peThumbObserver.observe(item.card);
 }else{
  let cursor=0;
  async function worker(){while(cursor<cards.length&&version===peShowVersion){const item=cards[cursor++];try{await loadThumb(item);}catch(err){}}}
  await Promise.all(Array.from({length:Math.min(2,cards.length)},worker));
 }
 if(version!==peShowVersion)return;
}
pe('playerCodeSearch').addEventListener('input',()=>{pePage=0;peShow().catch(err=>{pe('playerCodeStatus').textContent='Player list error: '+err.message;});});
window.addEventListener('sai2k:cdf-ready',async ev=>{
 const file=ev.detail&&ev.detail.file;if(!file)return;pe('playerCodeStatus').textContent='Reading metadata and portrait textures…';pe('playerCodeSearch').disabled=true;pe('playerPortraitList').replaceChildren();pePlayers=[];
 try{
  const bytes=new Uint8Array(await file.arrayBuffer()),view=new DataView(bytes.buffer,bytes.byteOffset,bytes.byteLength);peFileBytes=bytes;let offset=0,metadata=null,record=0,matched=0;
  while(offset+16<=bytes.length){
   if(view.getUint32(offset,false)!==0x5A4C4942)throw new Error('Unknown CDF record signature at byte '+offset);
   const unpacked=view.getUint32(offset+4,false),size=view.getUint32(offset+8,false);if(size<17||offset+size>bytes.length)throw new Error('Invalid record size at byte '+offset);
   if(unpacked===240){metadata=await peInflatePadded(bytes.subarray(offset+16,offset+size),unpacked);}
   else if(unpacked===87408&&metadata){const hash=new DataView(metadata.buffer,metadata.byteOffset,metadata.byteLength).getUint32(0,true),code=crcCodes.get(hash);if(code){pePlayers.push({code,offset,size,record});matched++;}}
   offset+=size;record++;if(record%250===0){pe('playerCodeStatus').textContent='Decoded '+record.toLocaleString()+' records; found '+matched+' player codes…';await new Promise(r=>setTimeout(r,0));}
  }
  pe('playerCodeSearch').disabled=false;pe('playerCodeStatus').textContent='Ready · '+matched.toLocaleString()+' player-code portraits indexed. Original CDF unchanged.';peShow().catch(err=>{pe('playerCodeStatus').textContent='Player list error: '+err.message;});
 }catch(err){pe('playerCodeStatus').textContent='Portrait lookup failed safely: '+err.message;pe('playerCodeSearch').disabled=false;}
});
