const assert=require('assert'),v=require('../app/src/main/assets/rush_vehicle_pro.js');
assert.equal(v.recent({fuelLevelPct:0,fuelLevelAgeMs:0},'fuelLevelPct','fuelLevelAgeMs',10,0,100,65000),0);
assert.equal(v.recent({fuelLevelPct:50,fuelLevelAgeMs:64000},'fuelLevelPct','fuelLevelAgeMs',2000,0,100,65000),null);
assert.equal(v.recent({fuelLevelPct:null,fuelLevelAgeMs:0},'fuelLevelPct','fuelLevelAgeMs',0,0,100,65000),null);
let t={km:20,fuelKm:20,liters:2,observedSeconds:1200,fuelSeconds:1200,direct:true,estimated:false};
assert.equal(v.economy([t]),null);let e=v.economy([t,t]);assert.equal(e.kmL,10);
assert.equal(v.range(50,45,e),220);assert.equal(v.range(null,45,e),null);assert.equal(v.range(50,null,e),null);assert.equal(v.range(0,45,e),0);
assert.equal(v.economy([t,{...t,fuelSeconds:5}]),null);
assert.equal(v.manual({at:Date.now(),psi:{FL:32,FR:32,RL:33,RR:0}}),null);
assert(v.manual({at:Date.now(),psi:{FL:32,FR:32,RL:33,RR:33}}));console.log('Vehicle Pro tests passed');

const now=Date.now(),day=86400000,psi={FL:32,FR:32,RL:33,RR:33};
let old={at:now-31*day,psi},curr={at:now,psi:{...psi,FL:31.5}};
assert.equal(v.history([old,curr,null,curr]).length,2);
assert.equal(v.history([old,curr])[0].at,now);
assert.equal(v.history(Array.from({length:30},(_,i)=>({at:now-i*day,psi}))).length,24);
assert.equal(v.delta(curr,old,'FL'),-.5);
assert.equal(v.delta(curr,old,'bad'),null);
assert.equal(v.reviewState(old,now,30).due,true);
assert.equal(v.reviewState(curr,now,30).remaining,30);
assert.equal(v.reviewState(curr,now-1,30),null);
assert.equal(v.reviewDays(0),30);
assert.equal(v.reviewDays(14),14);
console.log('Vehicle Care tests passed');

assert.equal(v.recent({coolant:90,coolantAgeMs:14000},'coolant','coolantAgeMs',1500,-40,150,15000),null);
