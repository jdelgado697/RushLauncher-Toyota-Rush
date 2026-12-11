const assert=require('assert'),u=require('../app/src/main/assets/rush_navigation_ultra.js');
assert.deepStrictEqual(u.parent(18,17,19),{z:17,x:8,y:9});assert.equal(u.parent(3,0,0),null);assert.equal(u.parent(18,-1,0),null);
assert(u.retainedValid(100,30100));assert(!u.retainedValid(100,30101));assert(!u.retainedValid(100,99));
let b=new u.FrameBudget();for(let j=0;j<2;j++){for(let i=0;i<10;i++)b.add(90,30);b.sample()}assert(b.slow);assert.equal(b.interval('auto',33,false),67);assert.equal(b.interval('fluid',33,false),33);for(let j=0;j<3;j++){for(let i=0;i<10;i++)b.add(10,5);b.sample()}assert(!b.slow);
let s=new u.Snap(),p={matched:true,actualAlong:20,index:2,offset:5,turn:10};
assert(!s.sample(p,1000,36,10,false,true));assert(s.sample({...p,actualAlong:30},2000,36,10,false,true));assert(!s.sample({...p,actualAlong:400},3000,36,10,false,true));assert(!s.sample(p,4000,36,Infinity,false,true));assert(!s.sample(p,5000,36,Infinity,true,true));assert(s.sample({...p,actualAlong:30},6000,36,Infinity,true,true));assert(!s.sample(p,7000,36,Infinity,true,false));
let d=new u.Deviation();for(let i=0;i<6;i++)assert(!d.sample(i*1000,{lat:-33,lon:-70},true,36,true));d.reset();for(let i=0;i<3;i++)assert(!d.sample(i*1000,{lat:-33+i*.00009,lon:-70},true,36,true));assert(d.sample(3000,{lat:-33+.00027,lon:-70},true,36,true));assert(!d.sample(4000,{lat:-33,lon:-70},false,36,true));
console.log('Navigation Ultra: local parent, expiry, adaptive budget, GPS confidence and sustained deviation passed');
