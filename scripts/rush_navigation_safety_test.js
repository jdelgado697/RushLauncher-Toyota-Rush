const assert=require('assert'),s=require('../app/src/main/assets/rush_navigation_safety.js');
let cum=[0,100,200,300],sec=[{start:0,end:2,kmh:50},{start:2,end:3,kmh:80}];
assert.equal(s.limitAt(sec,cum,100,20),50);assert.equal(s.limitAt(sec,cum,200,20),null);assert.equal(s.limitAt(sec,cum,250,20),80);
assert.equal(s.limitAt(sec.concat([{start:0,end:2,kmh:60}]),cum,100,20),null);assert.equal(s.limitAt([{start:0,end:2,kmh:0}],cum,100,20),null);
let t=new s.Tracker();for(let i=0;i<=5;i++)t.sample(i*1000,60,true,50,5);assert(t.over);assert(t.distance>80);t.sample(20000,60,true,50,5);assert(!t.over);assert(t.distance<90);t.sample(21000,0,false,null,5);assert(!t.over);
let rest=new s.Tracker();for(let i=0;i<=3600;i++)rest.sample(i*1000,60,true,null,5);assert(rest.restDue(60));for(let i=3601;i<=4502;i++)rest.sample(i*1000,0,true,null,5);assert(!rest.restDue(60));
let a=[[0,0],[0,.001],[.001,.001],[.002,.001]],c=[0,111,222,333];assert(s.curve(a,c,0,70,400)!==null);assert.equal(s.curve(a,c,0,70,100),null);
let rows=[];for(let i=0;i<60;i++)rows=s.logEvent(rows,'gps',i);assert.equal(rows.length,40);assert.equal(rows[0].at,20);
console.log('Navigation Safety: verified limit, stale speed, curve, rest and bounded event tests passed');
