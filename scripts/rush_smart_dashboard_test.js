const assert=require('assert'),d=require('../app/src/main/assets/rush_smart_dashboard.js');
assert.deepStrictEqual(d.slots(null,null),['map','obdDashboard']);assert.deepStrictEqual(d.slots('spotify','spotify'),['spotify','obdDashboard']);
assert.deepStrictEqual(d.slots('__proto__','constructor'),['map','obdDashboard']);
assert.equal(d.choose('auto',true,false),'navigation');assert.equal(d.choose('auto',false,true),'vehicle');assert.equal(d.choose('auto',false,false),'trip');assert.equal(d.choose('trip',true,true),'trip');
let m=new d.Motion();m.sample(20,0);assert(!m.active(1000));m.sample(20,1600);assert(m.active(1600));assert(!m.active(12000));
m.sample(0,3000);m.sample(0,9000);m.sample(0,15000);assert(!m.active(15000));
m.sample(20,16000);m.sample(20,18000);assert(m.active(18000));m.sample(null,19000);assert(!m.active(19000));
assert.equal(d.recent({coolant:90},'coolant',20,10,100,-40,150),90);assert.equal(d.recent({coolant:90},'coolant',200,10,100,-40,150),null);
console.log('Smart Dashboard tests passed');

assert.equal(d.choose('auto',true,true,true,true),'guardian');assert.equal(d.choose('navigation',true,true,true,true),'navigation');assert(d.guardianFresh({fresh:true,alerts:['test']},1000,0));assert(!d.guardianFresh({fresh:true,alerts:['test']},16000,0));assert(!d.guardianFresh({fresh:false,alerts:['test']},1000,0));
