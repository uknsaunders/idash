// every section opens from Home, reads properly and does what it says
const {open}=require('./lib');
(async()=>{const t=await open(),{f,ok,rows,title,pick,press,turn,card,wait}=t;let r;
const text=s=>f.evaluate(s=>document.querySelector(s).innerText,s);
// range: Home and the Car page agree
await f.evaluate(()=>goHome());await wait();
const home=(await text('#home .carc')).match(/Range\s+(\d+)/)[1];ok('Home and Car page show the same range',home===(await text('#rCar')).match(/\d+/)[0]);
await f.evaluate(()=>window.i3feed({avgConsumption:14.3,avgConsumptionUnit:'KWH_100KM'}));
// Navigate
await card('Places');r=await rows();ok('Navigate starts on Home',(await f.evaluate(()=>menu.items[menu.sel].label))==='Home');
ok('the header does not tell you to press for options while they are open',!/Press the knob/.test(await text('#tabs')));
await turn(20);ok('the knob reaches the last button and it is on screen',await f.evaluate(()=>{const g=document.querySelector('#menu .btns').getBoundingClientRect(),o=document.querySelector('#menu .on').getBoundingClientRect();return menu.sel===menu.items.length-1&&o.bottom<=g.bottom+3}));
// Call
await card('Call');ok('Call does not start on a person',(await f.evaluate(()=>menu.items[menu.sel].label))==='Speak a name');
r=await rows();ok('Call offers people directly: '+r.join(' / '),r.some(x=>/missed call/.test(x))&&r.some(x=>/^Mum/.test(x)));
await pick('Recents');ok('Recents opens',(await title())==='Recents');
await f.evaluate(()=>callMenu());await pick('All contacts');ok('All contacts opens',(await title())==='All contacts');
await f.evaluate(()=>callMenu());await turn(20);ok('typing a name uses the knob press',await f.evaluate(()=>searchLit===true));
// Alerts
const notes=`[{app:'WhatsApp',title:'Sarah',text:'Tea?',when:Date.now()-6e5,key:'a',reply:true},{app:'Messages',title:'Dentist',text:'14:30',when:Date.now()-9e6,key:'',earlier:true}]`;
await f.evaluate(`window.__feed=window.i3feed;window.i3feed=d=>{d=Object.assign({},d);if(window.__n)d.notes=window.__n;window.__feed(d)};window.__n=${notes};D.notes=window.__n;banner=null;seenNotes=new Set(window.__n.map(noteId))`);await wait();
await card('Alerts');r=await rows();ok('Alerts opens on the messages: '+r.join(' / '),(await f.evaluate(()=>menu.items[menu.sel].label))==='Sarah');
await press();ok('a message opens with reply choices',(await rows()).some(x=>/Reply by voice/.test(x)));
await f.evaluate(()=>{goHome();window.__n=window.__n.map(x=>Object.assign({},x,{key:'',earlier:true,reply:false}));D.notes=window.__n;drawBanner();drawHome()});await wait(400);
ok('a message cleared on the phone does not pop up again as new',await f.evaluate(()=>document.querySelector('#banner').hidden));
ok('old messages do not count on the Alerts badge',!(await f.evaluate(()=>[...document.querySelectorAll('#home .card')][3].querySelector('.cb'))));
await f.evaluate(()=>{window.__n=[{app:'WhatsApp',title:'Tom',text:'Hi',when:Date.now(),key:'z'},...window.__n];D.notes=window.__n;drawBanner()});await wait();
ok('a new message does pop up',await f.evaluate(()=>!document.querySelector('#banner').hidden));await f.evaluate(()=>{banner=null;window.__n=[]});
// Music
await f.evaluate(()=>{store.set('music.recent',[{kind:'station',id:'a',title:'Channel 103'},{kind:'episode',id:'b',title:'Ep 1',show:'Show'}]);D.media=null;goPage('Music');musicMenu()});await wait(800);
r=await rows();ok('Music: eight at most, last two played: '+r.join(' / '),r.length<=8&&r.some(x=>/Channel 103/.test(x))&&r.some(x=>/Ep 1/.test(x)));
ok('all of Music is on screen',await f.evaluate(()=>{const g=document.querySelector('#msc .btns');return g.scrollHeight<=g.clientHeight+3}));
await pick('Radio');await wait(900);ok('Radio opens on a station, back button beside the heading',await f.evaluate(()=>menu.sel===1&&!!document.querySelector('.thead .tb')&&!!document.querySelector('.thead .glabel')));
await press();ok('a station plays',await f.evaluate(()=>menu.kind==='now'));
await f.evaluate(()=>musicMenu());await pick('Podcasts');await wait(900);await press();await wait(900);ok('a show lists its episodes',await f.evaluate(()=>menu.rows===true&&menu.items.length>2));
await f.evaluate(()=>musicMenu());await pick('Speak');ok('listening can be cancelled',(await rows()).some(x=>/Cancel/.test(x)));
await wait(3000);r=await rows();ok('Speak finds stations and shows: '+r.join(' / '),r.length>2);
// Journey
await card('Journey');await turn(1);ok('a turn changes the Journey view',await f.evaluate(()=>jView===1));
// Settings and checks
await card('Settings');await pick('Car checks');ok('Car checks opens',(await title())==='Car checks');
const checks=d=>f.evaluate(d=>{const was={};for(const k in d){was[k]=D[k];D[k]=d[k]}const w=carChecks().filter(x=>x.warn).map(x=>x.label);Object.assign(D,was);for(const k in d)if(was[k]===undefined)delete D[k];return w},d);
ok('normal i3 tyre pressures are not a warning',!(await checks({'tyre:X':{frontLeft:230,frontRight:230,rearLeft:280,rearRight:280}})).includes('Tyres'));
ok('a soft tyre is',(await checks({'tyre:X':{frontLeft:180,frontRight:230,rearLeft:280,rearRight:280}})).includes('Tyres'));
ok('a cold battery is not a fault',!(await checks({batteryC:2})).length);
await f.evaluate(()=>{warned.clear();window.__s=D.soc;settingsMenu();D.soc=10;checkWarnings()});ok('a warning waits while a list is open',await f.evaluate(()=>warned.size===0));
await f.evaluate(()=>{closeMenu();goHome();D.soc=10;checkWarnings()});ok('then shows, on top of Home',await f.evaluate(()=>!document.querySelector('#toast').hidden&&+getComputedStyle(document.querySelector('#toast')).zIndex>+getComputedStyle(document.querySelector('#home')).zIndex));
await f.evaluate(()=>{D.soc=window.__s;document.querySelector('#toast').hidden=true});
// a slow lookup isn't thrown away after 20 seconds: the wait screen has its own, longer limit
await f.evaluate(()=>{goPage('Map');window.__ms=0;const st=window.setTimeout;window.setTimeout=(fn,ms)=>{if(fn===closeMenu)window.__ms=ms;return st(fn,ms)};waiting('Public toilets');window.setTimeout=st});
ok('a slow lookup is given time',await f.evaluate(()=>window.__ms>=90000));
await t.done()})().catch(e=>{console.log('STOPPED',e.message);process.exit(1)});
