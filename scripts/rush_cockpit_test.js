const assert=require('assert'),c=require('../app/src/main/assets/rush_cockpit.js'),s=require('../app/src/main/assets/rush_smart_dashboard.js');
for(const name of ['premium','sport','modern','cockpit','ultra','carbon','hybrid','viking']){
 for(const [w,h,tier] of [[1240,570,'wide'],[800,420,'wide'],[776,350,'wide'],[775,300,'compact'],[480,180,'tiny'],[320,120,'tiny'],[1024,400,'wide'],[1920,960,'wide']]){
  let x=c.layout(name,w,h);assert.equal(x.tier,tier);
  assert.equal(x.car,tier==='wide'&&w>=800&&h>=420&&!['premium','hybrid'].includes(name));
  assert.equal(x.mapSide,['premium','carbon'].includes(name)?'left':'right');
  assert.equal(x.columns.reduce((a,b)=>a+b,0)+x.gap,w);
  assert.equal(x.rows.reduce((a,b)=>a+b,0)+x.gap*(x.rows.length-1),h);
  assert(x.rows.every(n=>n>=0));assert(x.columns.every(n=>n>=0));
  assert(x.areas.join(' ').includes('map'));assert(x.areas.join(' ').includes('gauge'));assert(x.areas.join(' ').includes('music'));
  assert.equal(x.areas.join(' ').includes('car'),x.car);
  if(x.car)assert(x.carH>=88);
  if(x.musicLevel==='full')assert(x.musicH>=105&&x.musicW>=300);
  if(x.gaugeLevel==='full')assert(x.gaugeH>=225);
 }
}
assert.equal(c.tier(0,0),null);
let v={low:true,high:false,left:false},at={low:1000,high:1000,left:1000},p={left:800};
let a=c.lightState('obd',v,at,p,1500,false);assert.equal(a.states.low,'on');assert.equal(a.states.high,'off');assert.equal(a.states.left,'on');assert.equal(a.states.right,'unknown');
assert.equal(c.lightState('obd',v,at,p,3300,false).states.low,'unknown');assert.equal(c.lightState('obd',v,at,p,900,false).states.low,'unknown');assert.equal(c.lightState('night',v,at,p,1500,false).states.low,'unknown');assert.equal(c.lightState('obd',v,at,p,1500,true).source,'Prueba visual · no es CAN');assert.equal(c.lightState('obd',v,at,p,1500,true).states.low,'unknown');
assert(c.musicFresh({hasData:true,playing:true},2000,1000));assert(!c.musicFresh({hasData:true,playing:true},46000,1000));assert(!c.musicFresh({hasData:true,playing:false},2000,1000));
assert.equal(s.choose('auto',true,true,true),'navigation');assert.equal(s.choose('auto',false,true,true),'vehicle');assert.equal(s.choose('auto',false,false,true),'music');assert.equal(s.choose('music',true,true,false),'music');
console.log('Smart Cockpit: eight original layouts plus Cockpit 11.2, display tiers, CAN freshness and media priorities passed');

let viking=c.layout('viking',1024,480);assert(viking.car);assert.equal(viking.rows.length,3);assert.equal(viking.areas[0],'gauge map');assert.equal(viking.areas[1],'car map');assert.equal(viking.areas[2],'music map');assert(!c.layout('viking',800,340).car);

let minimum=c.layout('viking',2,2);assert(minimum.rows.every(n=>n>=0)&&minimum.columns.every(n=>n>=0));

for(const [w,h] of [[800,420],[775,300],[480,180],[1024,400],[1920,960]]){let x=c.layout('cockpit2',w,h);assert(!x.car&&x.mapSide==='left');assert(x.columns[0]>x.columns[1]);assert(x.columns.reduce((a,b)=>a+b,0)+x.gap===w);assert(x.rows.reduce((a,b)=>a+b,0)+x.gap===h);assert.equal(x.areas.join('|'),'map gauge|map music')}
