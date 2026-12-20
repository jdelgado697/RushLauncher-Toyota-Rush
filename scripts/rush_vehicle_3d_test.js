'use strict';
const assert=require('assert'),fs=require('fs'),P=require('../app/src/main/assets/rush_vehicle_3d.js');
const raw=fs.readFileSync('app/src/main/assets/rush_vehicle_3d.glb');
const parts=P.parse(raw),names=parts.map(p=>p.name);
assert.equal(parts.length,11);
for(const n of ['body','glass','rubber','rim','trim','head_low','head_high','tail_low','left_signal','right_signal'])assert(names.includes(n));
let triangles=0;
for(const p of parts){assert.equal(p.pos.length,p.norm.length);triangles+=p.pos.length/9;for(let i=0;i<p.norm.length;i+=3)assert(Math.abs(Math.hypot(...p.norm.slice(i,i+3))-1)<1e-5)}
assert(triangles>500&&triangles<3000);assert(raw.length<200000);
let bad=Buffer.from(raw);bad.writeUInt32LE(1,4);assert.throws(()=>P.parse(bad));assert.throws(()=>P.parse(raw.subarray(0,128)));
assert.equal(P.decode(raw.toString('base64')).length,parts.length);
const gate=new P.Gate;assert(!gate.update(true,100));assert(!gate.update(true,2099));assert(gate.update(true,2100));assert(!gate.update(false,2101));assert(!gate.update(true,2200));assert(!gate.update(true,100));assert(gate.update(true,2100));
const api=(mode,r)=>({getMode:()=>mode,realStatus:()=>r});
assert.deepEqual(P.confirmed(api('night',{low:true,hazard:true})),{head_low:false,head_high:false,tail_low:false,left_signal:false,right_signal:false});
assert.deepEqual(P.confirmed(api('obd',{low:true,high:null,left:1,right:false,hazard:true})),{head_low:true,head_high:false,tail_low:false,left_signal:true,right_signal:true});
assert(!P.confirmed(api('obd',{low:null,high:true})).head_low);assert(!P.confirmed(null).head_high);
for(const [w,h,d] of [[800,480,3],[1280,720,2],[480,320,1],[120,100,1.25],[1,1,1]]){const [x,y]=P.budget(w,h,d);assert(x>0&&y>0&&x<=640&&y<=400&&x*y<=220000)}
console.log('Rush 3D: GLB validated, '+triangles+' triangles; motion gate, CAN states, render budget and corrupt asset cases passed.');
