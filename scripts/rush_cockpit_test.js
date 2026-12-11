const assert=require('assert'),c=require('../app/src/main/assets/rush_cockpit.js'),s=require('../app/src/main/assets/rush_smart_dashboard.js');
for(const name of ['premium','sport','modern','cockpit','ultra','carbon','hybrid']){
 for(const [w,h,tier] of [[1240,570,'wide'],[776,350,'wide'],[775,300,'compact'],[480,180,'tiny']]){
  let x=c.layout(name,w,h);assert.equal(x.tier,tier);assert.equal(x.car,tier==='wide'&&!['premium','hybrid'].includes(name));assert.equal(x.mapSide,['premium','carbon'].includes(name)?'left':'right');
 }
}
assert.equal(c.tier(0,0),null);
let v={low:true,high:false,left:false},at={low:1000,high:1000,left:1000},p={left:800};
let a=c.lightState('obd',v,at,p,1500,false);assert.equal(a.states.low,'on');assert.equal(a.states.high,'off');assert.equal(a.states.left,'on');assert.equal(a.states.right,'unknown');
assert.equal(c.lightState('obd',v,at,p,3300,false).states.low,'unknown');assert.equal(c.lightState('obd',v,at,p,900,false).states.low,'unknown');assert.equal(c.lightState('night',v,at,p,1500,false).states.low,'unknown');assert.equal(c.lightState('obd',v,at,p,1500,true).source,'Prueba visual · no es CAN');assert.equal(c.lightState('obd',v,at,p,1500,true).states.low,'unknown');
assert(c.musicFresh({hasData:true,playing:true},2000,1000));assert(!c.musicFresh({hasData:true,playing:true},46000,1000));assert(!c.musicFresh({hasData:true,playing:false},2000,1000));
assert.equal(s.choose('auto',true,true,true),'navigation');assert.equal(s.choose('auto',false,true,true),'vehicle');assert.equal(s.choose('auto',false,false,true),'music');assert.equal(s.choose('music',true,true,false),'music');
console.log('Smart Cockpit: seven layouts, display tiers, CAN freshness and media priorities passed');
