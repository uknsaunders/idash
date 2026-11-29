// i3D desk simulator: stands in for the phone and the car. Runs inside the car page, before its own script.
(function(){
const RealDate=Date;let off=0;
window.Date=class extends RealDate{constructor(...a){if(a.length)super(...a);else super(RealDate.now()+off)}static now(){return RealDate.now()+off}};
const post=(type,data)=>{try{parent.postMessage(Object.assign({i3sim:type},data||{}),'*')}catch(e){}};
const say=t=>post('log',{text:t});
const TRACKS=[['Arseblog Arsecast','Arseblog','Episode 412','#c2410c'],['Mr. Brightside','The Killers','Hot Fuss','#1d4ed8'],['Dreams','Fleetwood Mac','Rumours','#0f766e'],['Take On Me','a-ha','Hunting High and Low','#7e22ce']];
const APPS=['Spotify','Amazon Music','BBC Sounds','YouTube Music'],LISTS=['Liked Songs','Discover Weekly','Daily Mix 1','On Repeat','Release Radar','Jersey drive'];
const two=(a,b)=>[{number:a,label:'Mobile'},{number:b,label:'Work'}],one=a=>[{number:a,label:'Mobile'}];
const EVERYONE=[['Andy Le Brun','07700 900111'],['Garage (Bagot Road)','01534 000111'],['Mum','07700 900456'],['Sarah','07700 900123','01534 555010'],['Tom','07700 900789','01534 555020'],['Vet','01534 000222']]
  .map(p=>({name:p[0],number:p[1],numbers:p[2]?two(p[1],p[2]):one(p[1])}));
const sim={missed:1,soc:78,rangeKm:118,speedKmh:0,music:true,playing:true,track:0,app:0,posMs:60000,notes:[],call:null,access:true,contacts:true,ocmKey:true,lat:49.1885,lon:-2.0335,heading:10,route:null,along:0,level:0};
window.__sim=sim;window.__simPost=post;window.__simSay=say;window.__simTracks=TRACKS;window.__simApps=APPS;
// moves the clock to midday or late evening, and says by how much it moved
window.__simTime=day=>{const n=new RealDate();n.setUTCHours(day?12:22,30,0,0);const was=off;off=n.getTime()-RealDate.now();return off-was};
const hav=(a,b)=>{const R=6371000,r=Math.PI/180,dLat=(b[1]-a[1])*r,dLon=(b[0]-a[0])*r,x=Math.sin(dLat/2)**2+Math.cos(a[1]*r)*Math.cos(b[1]*r)*Math.sin(dLon/2)**2;return 2*R*Math.asin(Math.sqrt(x))};
window.__simHav=hav;
// the internet, as far as the car page is concerned: a made-up route, weather and one charger. Map pictures are not loaded.
window.fetch=async function(u){u=String(u);
  const ok=j=>({ok:true,status:200,json:async()=>j,text:async()=>JSON.stringify(j)});
  if(u.includes('router.project-osrm.org')){
    const m=u.match(/driving\/([-\d.]+),([-\d.]+);([-\d.]+),([-\d.]+)/),a=[+m[1],+m[2]],b=[+m[3],+m[4]],corner=[a[0],b[1]],coords=[];
    for(let i=0;i<=10;i++)coords.push([a[0],a[1]+(corner[1]-a[1])*i/10]);
    for(let i=1;i<=10;i++)coords.push([corner[0]+(b[0]-corner[0])*i/10,b[1]]);
    const d1=Math.max(60,hav(a,corner)),d2=Math.max(60,hav(corner,b)),north=b[1]>=a[1],east=b[0]>=a[0];
    sim.pending=coords;
    return ok({routes:[{geometry:{type:'LineString',coordinates:coords},duration:(d1+d2)/11,legs:[{steps:[
      {distance:d1,name:'Rue du Parc',maneuver:{type:'depart',modifier:'straight'}},
      {distance:d2,name:'La Grande Route de Faldouet',maneuver:{type:'turn',modifier:north===east?'right':'left'}},
      {distance:0,name:'',maneuver:{type:'arrive'}}]}]}]})}
  if(u.includes('open-meteo'))return ok({current:{weather_code:2,is_day:1}});
  if(u.includes('overpass')&&decodeURIComponent(u).includes('toilets'))return ok({elements:[
    {type:'node',lat:sim.lat+0.009,lon:sim.lon+0.012,tags:{amenity:'toilets',name:'Gorey Pier toilets',fee:'no',wheelchair:'yes',changing_table:'yes'}},
    {type:'way',center:{lat:sim.lat-0.006,lon:sim.lon-0.004},tags:{amenity:'toilets','addr:street':'La Rue a Don',fee:'no',opening_hours:'24/7'}},
    {type:'node',lat:sim.lat+0.002,lon:sim.lon-0.03,tags:{amenity:'toilets',access:'customers',name:'Cafe (customers only)'}},
    {type:'node',lat:sim.lat-0.02,lon:sim.lon-0.05,tags:{amenity:'toilets',name:'Green Island',wheelchair:'yes'}}]});
  if(u.includes('overpass')){const q=decodeURIComponent(u);return ok({elements:q.includes('charging')?[{lat:sim.lat+0.012,lon:sim.lon+0.01,tags:{name:'Gorey Pier',capacity:'2'}},{lat:sim.lat-0.004,lon:sim.lon-0.006,tags:{name:'Grouville Parish Hall',capacity:'1'}},{lat:sim.lat+0.003,lon:sim.lon-0.07,tags:{operator:'Evolve',capacity:'6'}},{lat:sim.lat-0.01,lon:sim.lon-0.03,tags:{name:'Longueville Waitrose',capacity:'4'}},{lat:sim.lat+0.02,lon:sim.lon-0.09,tags:{name:'Sand Street car park',capacity:'8'}},{lat:sim.lat+0.04,lon:sim.lon-0.1,tags:{}}]:[]})}
  if(u.includes('openchargemap')){
    const poi=(title,lat,lon,points,kw,statuses)=>({AddressInfo:{Title:title,Latitude:lat,Longitude:lon},NumberOfPoints:points,
      // like the real compact answer: status ids only, no StatusType objects
      Connections:statuses.map(s=>({PowerKW:kw,StatusTypeID:{Operational:50,'Not operational':100,Unknown:0}[s]}))});
    return ok([
      poi('Gorey Pier',sim.lat+0.012,sim.lon+0.01,2,22,['Operational','Operational']),
      poi('Grouville Parish Hall',sim.lat-0.004,sim.lon-0.006,1,7,['Unknown']),
      poi('Longueville Waitrose',sim.lat-0.01,sim.lon-0.03,4,50,['Operational','Operational','Not operational','Operational']),
      poi('Sand Street car park',sim.lat+0.02,sim.lon-0.09,8,7,['Operational','Operational','Operational','Operational','Operational','Operational','Operational','Not operational'])
    ])}
  throw new Error('not loaded in the simulator');
};
const people=()=>sim.contacts?{contacts:EVERYONE.filter(p=>p.name==='Sarah'||p.name==='Mum'),everyone:EVERYONE,recentCalls:[{name:'Tom',number:'07700 900789',missed:sim.missed>0},{name:'Sarah',number:'+441534555010'},{name:'Garage (Bagot Road)',number:'01534 000111'},{name:'01534 000333',number:'01534 000333'}]}:{contacts:[],everyone:[],recentCalls:[]};
// radio and podcasts for the in-car music: made-up stations and shows with drawn artwork
// (the published simulator can't load pictures from the web, so each one is a small SVG)
const ART=(t,c)=>'data:image/svg+xml;utf8,'+encodeURIComponent(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 200 200"><rect width="200" height="200" fill="${c}"/><circle cx="160" cy="40" r="70" fill="rgba(255,255,255,.12)"/><text x="16" y="178" font-family="Arial" font-weight="700" font-size="34" fill="#fff">${t}</text></svg>`);
const ST=(id,title,sub,c)=>({kind:'station',id,title,sub,art:ART(title.split(' ').slice(0,2).join(' '),c),url:'https://stream.example/'+id});
const STATIONS={near:[ST('ch103','Channel 103','Jersey · Pop','#e11d48'),ST('bbcrj','BBC Radio Jersey','News · Talk','#0f172a'),ST('bail','Bailiwick Radio','Jersey · Hits','#0e7490'),ST('isl','Island FM','Guernsey · Pop','#7c3aed')],
  uk:[ST('r2','BBC Radio 2','Pop · Adult','#ea580c'),ST('r4','BBC Radio 4','Talk · News','#1e3a8a'),ST('cap','Capital FM','Pop · Dance','#be123c'),ST('abs','Absolute 80s','80s · Rock','#9333ea'),ST('cfm','Classic FM','Classical','#0f766e'),ST('lbc','LBC','Talk · News','#334155'),ST('heart','Heart UK','Pop','#dc2626'),ST('r6','BBC 6 Music','Alternative','#16a34a')]};
const SHOW=(id,title,sub,c)=>({kind:'podcast',id,title,sub,art:ART(title.split(' ').slice(0,2).join(' '),c),feed:'https://feeds.example/'+id});
const SHOWS=[SHOW('rih','The Rest Is History','Goalhanger','#b45309'),SHOW('arse','Arseblog Arsecast','Arseblog','#c2410c'),SHOW('dic','Desert Island Discs','BBC Radio 4','#0369a1'),SHOW('tnd','The News Agents','Global','#be123c'),SHOW('hgw','How to Fail','Elizabeth Day','#7c3aed'),SHOW('fcb','Football Weekly','The Guardian','#15803d')];
const EPS=show=>[1,2,3,4,5,6].map(n=>({kind:'episode',id:show.feed+'/'+n,title:['The Great Fire of London','Into the Wild West','Episode '+(500-n),'Live from Jersey','The Big Interview','Q&A special'][n-1],sub:(n+6)+' Nov · '+(30+n*7)+' min',art:show.art,url:show.feed+'/'+n+'.mp3',show:show.title,feed:show.feed}));
const musicTop=()=>window.i3music({rows:APPS.map((a,i)=>a+(i===sim.app&&sim.music?' (playing)':'')),top:true,played:false});
// the phone's route helper, answering the way Valhalla does: two-stretch routes with speed limits,
// lanes for the turn, spoken directions, and one other way round
function simValhalla(ask){
  const a=ask.from,b=ask.to,mk=(corner,road1,road2,lim1,lim2)=>{
    const coords=[];for(let i=0;i<=10;i++)coords.push([a[0],a[1]+(corner[1]-a[1])*i/10]);
    for(let i=1;i<=10;i++)coords.push([corner[0]+(b[0]-corner[0])*i/10,corner[1]+(b[1]-corner[1])*i/10]);
    const d1=Math.max(60,hav(a,corner)),d2=Math.max(60,hav(corner,b));
    const turn=(Math.atan2(corner[0]-a[0],corner[1]-a[1])-Math.atan2(b[0]-corner[0],b[1]-corner[1])+3*Math.PI)%(2*Math.PI)-Math.PI>0?'left':'right';
    const yd=m=>m>1609?Math.round(m/1609*10)/10+' miles':Math.round(m*1.0936/10)*10+' yards';
    return {geometry:{type:'LineString',coordinates:coords},distance:d1+d2,duration:(d1+d2)/11,legs:[{summary:road1+', '+road2,
      annotation:{maxspeed:coords.slice(1).map((c,i)=>i<10?lim1:lim2)},steps:[
      {distance:d1,name:road1,maneuver:{type:'depart',modifier:'straight',instruction:'Drive north on '+road1+'.'},
        voiceInstructions:[{distanceAlongGeometry:d1,announcement:'Drive along '+road1+'. Then, in '+yd(d1)+', turn '+turn+' onto '+road2+'.'},
          {distanceAlongGeometry:Math.min(400,d1*0.6),announcement:'In '+yd(Math.min(400,d1*0.6))+', turn '+turn+' onto '+road2+'.'},
          {distanceAlongGeometry:50,announcement:'Turn '+turn+' onto '+road2+'.'}],
        bannerInstructions:[{distanceAlongGeometry:d1,primary:{text:road2,type:'turn',modifier:turn},
          sub:{text:'',components:[{type:'lane',directions:['left'],active:turn==='left'},{type:'lane',directions:['straight'],active:false},{type:'lane',directions:['right'],active:turn==='right',active_direction:turn==='right'?'right':undefined}]}}]},
      {distance:d2,name:road2,maneuver:{type:'turn',modifier:turn,instruction:'Turn '+turn+' onto '+road2+'.'},
        voiceInstructions:[{distanceAlongGeometry:d2,announcement:'Continue for '+yd(d2)+'.'},{distanceAlongGeometry:40,announcement:'You have arrived at your destination.'}],
        bannerInstructions:[{distanceAlongGeometry:d2,primary:{text:'You have arrived',type:'arrive'}}]},
      {distance:0,name:'',maneuver:{type:'arrive'}}]}]};
  };
  // Jersey: the first road tagged properly (30 mph), the second only "40", which the server reads as 40 km/h, i.e. 25 mph
  return {source:'valhalla',routes:[mk([a[0],b[1]],'Rue du Parc','La Grande Route de Faldouet',{speed:30,unit:'mph'},{speed:25,unit:'mph'}),
    Object.assign(mk([b[0],a[1]],'La Rue a Don','Gorey Coast Road',{speed:30,unit:'mph'},{speed:40,unit:'mph'}),{})].map((r,i)=>{if(i)r.duration*=1.6;return r})};
}
window.I3Native={
  log(){},
  searchHighlighted(on){sim.searchLit=on},
  route(id,ask){ask=JSON.parse(ask);sim.lastRouteAsk=ask;setTimeout(()=>window.i3route(id,sim.routeFails?null:simValhalla(ask),sim.routeFails?'Valhalla: HTTP 503':''),300)},
  speak(t){say('Spoken aloud: "'+t+'"')},
  menu(){const p=people();return JSON.stringify(Object.assign({places:[{name:'Home',lat:49.1772,lon:-2.0201},{name:'Work',lat:49.1840,lon:-2.1070}],recents:[{name:'Waitrose St Helier',lat:49.1890,lon:-2.1120},{name:'Gorey Castle',lat:49.1995,lon:-2.0195}],
    videos:[{id:'abc12345678',list:'',title:'Arsenal highlights'}],canSeeContacts:sim.contacts,canCall:sim.contacts},p))},
  navStarted(lat,lon,name){say('Route started to '+(name||'the chosen place'))},
  navigationEnded(){say('Route ended');sim.route=null},
  search(){say('The car\'s own letter wheel would open here. It is the car\'s screen, so it is not in the simulator.')},
  answer(){if(sim.call){sim.call.ongoing=true;sim.call.since=Date.now();say('Answered the call')}},
  hangup(){if(sim.call){say(sim.call.ongoing?'Hung up':'Declined the call');sim.call=null}},
  dial(number,name){sim.call={name:name||number,text:'',number:number,outgoing:true,ongoing:true,since:Date.now()};say('Dialled '+(name?name+' on ':'')+number)},
  // i3D's own player for radio and podcasts
  audioList(kind,arg){setTimeout(()=>{
    let items=[];
    if(kind==='near')items=STATIONS.near.concat(STATIONS.uk.slice(0,4));
    else if(kind==='uk')items=STATIONS.uk;
    else if(kind==='genre')items=STATIONS.uk.filter((x,i)=>i%2===0);
    else if(kind==='radiosearch')items=STATIONS.near.concat(STATIONS.uk).filter(x=>x.title.toLowerCase().includes(String(arg).toLowerCase().split(' ')[0]));
    else if(kind==='charts')items=SHOWS;
    else if(kind==='podsearch')items=SHOWS.filter(x=>x.title.toLowerCase().includes(String(arg).toLowerCase().split(' ').pop()));
    else if(kind==='episodes'){let s={};try{s=JSON.parse(arg)}catch(e){}const show=SHOWS.find(x=>x.id===s.id||x.feed===s.feed)||SHOWS[0];items=EPS(show);items[1].resume=600000}
    say('Loaded '+items.length+' '+(kind==='episodes'?'episodes':kind==='charts'||kind==='podsearch'?'podcasts':'stations'));
    window.i3audio({kind,arg,items})},400)},
  audioPlay(json){const item=JSON.parse(json);sim.own={item,playing:true,pos:item.kind==='episode'?(item.resume||0):0};sim.music=false;say('i3D is playing '+item.title+(item.kind==='station'?' (radio)':' (podcast)'))},
  audioStop(){if(sim.own)say('Stopped '+sim.own.item.title);sim.own=null},
  audioCommand(c){if(!sim.own)return;if(c==='toggle'){sim.own.playing=!sim.own.playing;say(sim.own.playing?'Radio/podcast: play':'Radio/podcast: pause')}else if(c==='fwd'||c==='back'){sim.own.pos=Math.max(0,sim.own.pos+(c==='fwd'?30000:-15000));say(c==='fwd'?'Forward 30 seconds':'Back 15 seconds')}},
  media(c){if(sim.own){this.audioCommand(c);return}if(!sim.music)return;if(c==='fwd'||c==='back'){sim.posMs=Math.max(0,sim.posMs+(c==='fwd'?30000:-15000));say(c==='fwd'?'Music: forward 30 seconds':'Music: back 15 seconds');return}if(c==='toggle'){sim.playing=!sim.playing;say(sim.playing?'Music: play':'Music: pause')}else{sim.track=(sim.track+(c==='next'?1:TRACKS.length-1))%TRACKS.length;sim.posMs=0;say('Music: '+(c==='next'?'next':'previous')+' track')}},
  // voice: the simulator "hears" a set phrase after a moment
  listen(kind){say('Listening through the phone\'s microphone ('+kind+')');const heard={place:'cheeky monkies nursery',name:'Sarah',reply:'Running ten minutes late',radio:'Channel 103',podcast:'the rest is history',music:'BBC history'}[kind]||'';
    setTimeout(()=>{say('Heard: "'+heard+'"');window.i3heard(kind,heard,null)},1500)},
  lookup(text){say('Looked up "'+text+'"');setTimeout(()=>window.i3found({error:null,items:[{name:/cheeky/i.test(text)?'Cheeky Monkeys Nursery':text.split(',')[0],detail:'La Rue de la Croix, Grouville',lat:49.1802,lon:-2.0489},{name:'Cheeky Monkeys Day Nursery',detail:'St Saviour',lat:49.1935,lon:-2.0841}]}),700)},
  reply(key,text){const n=sim.notes.find(x=>x.key===key);if(!n)return false;say('Replied to '+n.title+': "'+text+'"');sim.notes=sim.notes.filter(x=>x.key!==key);return true},
  clearNote(key){sim.notes=sim.notes.filter(x=>x.key!==key);say('Cleared an alert from the phone')},
  musicOpen(){sim.level=0;setTimeout(musicTop,350)},
  musicPick(i){if(sim.level===0&&sim.own){sim.own.playing=false}setTimeout(()=>{
    if(sim.level===0){sim.level=1;sim.pickApp=i;window.i3music({rows:['‹ Back'].concat(LISTS),top:false,played:false})}
    else if(i===0){sim.level=0;musicTop()}
    else{sim.app=sim.pickApp;sim.music=true;sim.playing=true;sim.track=i%TRACKS.length;sim.posMs=0;say('Playing "'+LISTS[i-1]+'" on '+APPS[sim.app]);window.i3music({rows:[],top:false,played:true})}},350)},
  video(id){if(sim.speedKmh>0){say('Video refused: the car is moving');return 'moving'}say('The video would take over the screen here (not shown in the simulator)');return 'sent'}
};
})();
