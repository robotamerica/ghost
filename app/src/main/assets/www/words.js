(()=>{
const FILE='notes/ghost-words.md',R={},G=window.ghost;
let text=null,W={};
const parse=t=>{const o={};let k=null;for(const raw of String(t||'').split('\n')){const h=raw.match(/^#+\s+(\S+)\s*$/);if(h){k=h[1].toLowerCase();o[k]=[];continue}const l=raw.replace(/^\s*-\s+/,'').trim();if(k&&l)o[k].push(l)}return o};
const fill=n=>{const r=R[n],v=W[n];r.arr.splice(0,r.arr.length,...(v&&v.length?v:r.def))};
window.wl=(n,def)=>{if(!R[n]){R[n]={def,arr:def.slice()};fill(n)}return R[n].arr};
const swaps=()=>{const m=new Map();for(const l of W.swap||[]){const i=l.indexOf('=');if(i>0)m.set(l.slice(0,i).trim(),l.slice(i+1).trim())}const b=W.bar&&W.bar[0];if(b)m.set('boo:~$',b);return m};
let M=new Map();
const fix=n=>{if(n.nodeType===3){const p=n.parentNode;if(!p||p.nodeName==='SCRIPT'||p.nodeName==='STYLE'||p.nodeName==='TEXTAREA')return;if(n.__new!==n.nodeValue)n.__old=n.nodeValue;const o=n.__old,k=o.trim(),v=M.has(k)?o.replace(k,()=>M.get(k)):o;n.__new=v;if(n.nodeValue!==v)n.nodeValue=v}else for(const c of n.childNodes)fix(c)};
const load=()=>{let t='';try{t=G&&G.readDoc?G.readDoc(FILE)||'':''}catch(e){}if(t===text)return;text=t;W=parse(t);Object.keys(R).forEach(fill);M=swaps();if(document.body)fix(document.body)};
load();
document.addEventListener('DOMContentLoaded',()=>{fix(document.body);new MutationObserver(a=>{if(!M.size)return;for(const x of a){if(x.type==='characterData')fix(x.target);else x.addedNodes.forEach(fix)}}).observe(document.body,{childList:true,subtree:true,characterData:true})});
setInterval(()=>{if(!document.hidden)load()},3000);
document.addEventListener('visibilitychange',()=>{if(!document.hidden)load()});
})();
