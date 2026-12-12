const assert=require('assert'),t=require('../app/src/main/assets/rush_smart_traffic.js');
let route={seconds:1000,meters:10000},fast={seconds:800,meters:12000};assert.equal(t.suggestion(route,[fast]).saved,200);assert.equal(t.suggestion(route,[{seconds:850,meters:9000}]),null);assert.equal(t.suggestion(null,[fast]),null);assert.equal(t.suggestion({seconds:2000},[{seconds:1750,meters:1000}]),null);
assert(t.offerFresh({at:1000},90000,100,89));assert(!t.offerFresh({at:1000},91001,100,89));assert(!t.offerFresh({at:1000},2000,121,1));assert(!t.offerFresh({at:1000},2000,0,91));
let cum=[0,100,300,800],sections=[{category:'JAM',start:1,end:2,delay:180},{category:'ROAD_WORK',start:2,end:3,delay:60}];
assert.equal(t.incident(sections,cum,0,50,1000,2000).distance,100);assert(t.incident(sections,cum,150,50,1000,2000).inside);assert.equal(t.incident(sections,cum,300,50,1000,2000).label,'Trabajos viales');assert.equal(t.incident(sections,cum,800,50,1000,2000),null);assert.equal(t.incident(sections,cum,0,50,1000,361001),null);assert.equal(t.incident([{category:'JAM',start:1,end:4}],cum,0,50,1000,2000),null);
let q={from:100,cum:[0,900],route:{geometry:[[0,0],[.01,0]]}},g={match:(p,c,cu,lo,hi,h,e)=>({best:{along:e,offset:5,turn:0}})};
assert.equal(t.quotePosition(q,550,1000,{},90,g),450);assert.equal(t.quotePosition(q,550,1000,{},90,{match:()=>({ambiguous:true,best:{along:450,offset:5,turn:0}})}),null);
assert.equal(t.timeLeft(90,{},0,{remaining:()=>42}),42);
console.log('Smart Traffic: same-query savings, expiration, explicit incidents and quote geometry passed');

assert.equal(t.incident(sections,cum,0,50,1000,2000).category,'JAM');assert.equal(t.incident(sections,cum,0,50,1000,2000).start,1);
