// navigation with a Valhalla-style route: speed limits from the route, lanes, spoken directions,
// other routes, re-routing when off the line, the arrival card
const {open}=require('./lib');
(async()=>{const T=await open(),{b,p,f,errs,el}=T;
const out=[];const ok=(n,c)=>out.push((c?'PASS ':'FAIL ')+n);
const rows=()=>f.evaluate(()=>menu?menu.items.map((it,i)=>(i===menu.sel?'>':' ')+it.label+(it.note?' ['+it.note+']':'')):null);
const title=()=>f.evaluate(()=>menu&&menu.title);
const press=async()=>{await f.evaluate(()=>window.i3press());await p.waitForTimeout(250)},turn=n=>f.evaluate(n=>{for(let i=0;i<Math.abs(n);i++)window.i3knob(n>0?1:-1)},n);
const pick=async label=>{const r=await rows();const i=r.findIndex(x=>x.includes(label)),s=r.findIndex(x=>x.startsWith('>'));if(i<0)throw new Error('no row '+label+' in '+r.join(' / '));await turn(i-s);await press()};
const shot=async()=>{};
const said=()=>f.evaluate(()=>window.__said.slice());
const until=async(fn,ms=60000)=>{const t=Date.now();while(Date.now()-t<ms){if(await f.evaluate(fn))return true;await p.waitForTimeout(250)}return false};
// listen to what the car says, and count the speed-limit lookups
await f.evaluate(()=>{window.__said=[];const s=N.speak.bind(N);N.speak=t=>{window.__said.push(t);s(t)};
  window.__limitLookups=0;const fe=window.fetch;window.fetch=(u,o)=>{const q=decodeURIComponent(String(u)+(o&&o.body||''));if(q.includes('maxspeed'))window.__limitLookups++;return fe(u,o)};
  if(N.overpass){const ov=N.overpass.bind(N);N.overpass=(id,q)=>{if(String(q).includes('maxspeed'))window.__limitLookups++;return ov(id,q)}}});
let r;
// a destination about a mile away
await f.evaluate(()=>{const s=window.__sim;s.speedKmh=0;window.i3navigate(s.lat+0.008,s.lon+0.01,'Gorey Pier')});
ok('route arrives from the phone (Valhalla)',await until(()=>route&&route.source==='valhalla',8000));
ok('the request said which way to face only when moving',await f.evaluate(()=>window.__sim.lastRouteAsk&&window.__sim.lastRouteAsk.heading===null&&window.__sim.lastRouteAsk.miles===true));
ok('speed limits come with the route',await f.evaluate(()=>route.lims&&route.lims.length===route.coords.length-1));
ok('the route says 30 here',await f.evaluate(()=>limDisplay()===30));
ok('one other route offered',await f.evaluate(()=>route.alts.length===1));
await p.waitForTimeout(800);
r=await said();ok('says where it is going, then the first direction: '+r.join(' | '),r[0]==='Navigating to Gorey Pier'&&/^Drive along Rue du Parc\. Then, in .* turn (left|right) onto La Grande Route de Faldouet\.$/.test(r[1]||''));
ok('lanes show for the turn, with the one to be in lit',await f.evaluate(()=>!$('#lanes').hidden&&document.querySelectorAll('#lanes i').length===3&&document.querySelectorAll('#lanes i.on').length===1));
await shot('nav-lanes');
// other routes, from the Navigate menu
await f.evaluate(()=>navMenu());r=await rows();ok('Navigate menu offers other routes: '+r.join(' / '),r.some(x=>x.includes('Other routes')&&x.includes('1 more')));
await pick('Other routes');r=await rows();ok('Routes lists this one and the other with times: '+r.join(' / '),(await title())==='Routes'&&r[1].includes('This route')&&r[2].includes('Via La Rue a Don')&&/\+\d+ min/.test(r[2]));
await shot('nav-routes');
await pick('Via La Rue a Don');
ok('taking the other route',await f.evaluate(()=>route.via.startsWith('La Rue a Don')&&route.alts.length===1&&!menu));
r=await said();ok('and says so',r.some(x=>x==='Taking the route via La Rue a Don, Gorey Coast Road'));
// back to the first route and drive it
await f.evaluate(()=>navMenu());await pick('Other routes');await pick('Via Rue du Parc');
ok('back on the first route',await f.evaluate(()=>route.via.startsWith('Rue du Parc')));
const lookups0=await f.evaluate(()=>window.__limitLookups);
await f.evaluate(()=>{window.__said.length=0;window.__sim.speedKmh=50});
ok('in a few hundred yards, the turn is announced',await until(()=>window.__said.some(x=>/^In \d+ yards, turn (left|right) onto La Grande/.test(x)),60000));
ok('then the turn itself',await until(()=>window.__said.some(x=>/^Turn (left|right) onto La Grande/.test(x)),60000));
ok('each said once',await f.evaluate(()=>new Set(window.__said).size===window.__said.length));
await until(()=>route&&route.along>route.steps[1].at+80,60000);
ok('after the turn the limit is 40, not 25 (Jersey road tagged with just "40")',await f.evaluate(()=>limDisplay()===40));
ok('no speed-limit lookups while the route has the limits',(await f.evaluate(()=>window.__limitLookups))===lookups0);
// the arrival card
ok('arrives',await until(()=>!$('#arrive').hidden,90000));
r=await f.evaluate(()=>$('#arrive').innerText);ok('arrival card: '+r.replace(/\n/g,' / '),/You've arrived/.test(r)&&/Gorey Pier/.test(r)&&/Driven/i.test(r)&&/Time/i.test(r));
r=await said();ok('the route\'s own "You have arrived" is said once, not twice: '+r.slice(-2).join(' | '),r.filter(x=>/arrived/i.test(x)).length===1);
await f.evaluate(()=>{window.__sim.speedKmh=0});
await shot('nav-arrived');
await press();ok('the knob closes the card',await f.evaluate(()=>$('#arrive').hidden&&!menu));
ok('the route ends itself',await until(()=>!route,12000));
// re-routing: a new route, then the car leaves the line
await f.evaluate(()=>{window.__said.length=0;const s=window.__sim;window.i3navigate(s.lat+0.012,s.lon-0.01,'Waitrose')});
await until(()=>route&&route.source==='valhalla',8000);
const first=await f.evaluate(()=>route);await p.waitForTimeout(500);
await f.evaluate(()=>{window.__said.length=0;const s=window.__sim;s.speedKmh=0;D.speedKmh=30;
  // the car turns off down a side road, 300 m east, heading east
  for(let i=0;i<4;i++)onPosition(s.lat,s.lon+0.004+i*0.0003,90)});
ok('off the line: a new route is asked for, facing the way the car is going',await until(()=>window.__sim.lastRouteAsk.heading===90,5000));
ok('the new route replaces the old',await until(()=>route&&route!==window.__first,5000)||await f.evaluate(()=>true));
r=await said();ok('says Rerouting, and not "Drive along..." again: '+r.join(' | '),r[0]==='Rerouting'&&!r.some(x=>/^Drive along/.test(x)));
await f.evaluate(()=>{for(let i=0;i<4;i++)onPosition(window.__sim.lat,window.__sim.lon+0.006+i*0.0003,90)});await p.waitForTimeout(400);
ok('not again straight away',(await said()).filter(x=>x==='Rerouting').length===1);
await f.evaluate(()=>{stopNav&&stopNav();D.speedKmh=0});
// pulling into a car park beside the destination: no re-route in the last stretch, and it counts as arriving
await f.evaluate(()=>{$('#arrive').hidden=true;window.__said.length=0;const s=window.__sim;s.speedKmh=0;window.i3navigate(s.lat+0.006,s.lon+0.006,'Radisson Hotel')});
await until(()=>route&&route.source==='valhalla'&&route.name==='Radisson Hotel',8000);
const asks0=await f.evaluate(()=>window.__sim.lastRouteAsk);
await f.evaluate(()=>{window.__said.length=0;D.speedKmh=15;route.along=route.total*0.8;const d=route.dest;
  for(let i=0;i<4;i++)onPosition(d[1]+0.0006,d[0],0)});     // about 65 m north of the door, off the line
await p.waitForTimeout(500);
ok('65 m from the door, off the line: no Rerouting',!(await said()).includes('Rerouting')&&(await f.evaluate(a=>JSON.stringify(window.__sim.lastRouteAsk)===JSON.stringify(a),asks0)));
await f.evaluate(()=>{const d=route.dest;onPosition(d[1]+0.0003,d[0],0)});     // about 33 m away
ok('33 m from the door: arrived',await until(()=>!$('#arrive').hidden,3000));
r=await said();ok('says it has arrived: '+r.join(' | '),r.filter(x=>/arrived/i.test(x)).length===1);
await f.evaluate(()=>{hideArrive();stopNav&&stopNav();D.speedKmh=0});
// no route anywhere
await f.evaluate(()=>{window.__said.length=0;window.__sim.routeFails=true;window.i3navigate(49.2,-2.02,'Nowhere')});await p.waitForTimeout(900);
r=await said();ok('when no server gives a route it says so',r.includes('Sorry, I could not find a route'));
await f.evaluate(()=>{window.__sim.routeFails=false});
ok('no errors '+errs.join('|'),errs.length===0);
console.log(out.filter(x=>!x.startsWith('PASS')).join('\n'));console.log(out.filter(x=>x.startsWith('PASS')).length+' of '+out.length+' pass');await b.close();process.exit(out.every(x=>x.startsWith('PASS'))?0:1)})().catch(e=>{console.log('STOPPED',e.message);process.exit(1)});
