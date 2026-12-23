// Opens the desk simulator in a headless browser. Needs Playwright (npm i -g playwright, with NODE_PATH set to `npm root -g`).
const {chromium}=require('playwright');const {execFileSync}=require('child_process');const fs=require('fs'),os=require('os'),path=require('path');
exports.open=async()=>{
  const dir=fs.mkdtempSync(path.join(os.tmpdir(),'i3d-')),sim=path.join(dir,'sim.html'),page=path.join(dir,'page.html');
  execFileSync('python3',[path.join(__dirname,'..','build.py'),sim]);
  fs.writeFileSync(page,'<!doctype html><html><head><meta charset="utf-8"><style>body{margin:0}[hidden]{display:none!important}</style></head><body>'+fs.readFileSync(sim,'utf8')+'</body></html>');
  const b=await chromium.launch(),p=await b.newPage({viewport:{width:1500,height:1000}}),errs=[];p.on('pageerror',e=>errs.push(e.message));
  await p.goto('file://'+page);await p.waitForTimeout(3000);
  const f=p.frames()[1],out=[],wait=ms=>p.waitForTimeout(ms||250);
  const t={b,p,f,errs,wait,el:p.locator('#screen'),
    ok:(n,c)=>{out.push(!!c);if(!c)console.log('FAIL '+n)},
    title:()=>f.evaluate(()=>menu&&menu.title),
    rows:()=>f.evaluate(()=>menu?menu.items.map(it=>it.label+' ['+(it.note||it.sub||it.right||'')+']'):[]),
    turn:n=>f.evaluate(n=>{for(let i=0;i<Math.abs(n);i++)window.i3knob(n>0?1:-1)},n),
    press:async()=>{await f.evaluate(()=>window.i3press());await wait()},
    pick:async label=>{const at=await f.evaluate(l=>[menu.items.findIndex(x=>x.label.includes(l)),menu.sel],label);if(at[0]<0)throw new Error('no "'+label+'" in '+(await t.rows()).join(' / '));await t.turn(at[0]-at[1]);await t.press()},
    card:async k=>{await f.evaluate(k=>{goHome();homeSel=CARDS.indexOf(k);window.i3press()},k);await wait(700)},
    done:async()=>{t.ok('no errors: '+errs.join(' | '),!errs.length);console.log(out.filter(Boolean).length+' of '+out.length+' pass');await b.close();process.exit(out.every(Boolean)?0:1)}};
  return t;
};
