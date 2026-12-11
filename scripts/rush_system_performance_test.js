const assert=require('assert'),s=require('../app/src/main/assets/rush_system_performance.js');
let p=new s.SystemBudget(),low={sampleId:1,lowMemory:false,ramAvailableMiB:300,thermalStatus:0,processCpuPct:20};
assert(!p.sample(low));for(let i=0;i<20;i++)assert(!p.sample(low));assert(p.sample({...low,sampleId:2}));
let ok={lowMemory:false,ramAvailableMiB:700,thermalStatus:0,processCpuPct:20};
assert(p.sample({...ok,sampleId:3}));assert(p.sample({...ok,sampleId:4}));assert(!p.sample({...ok,sampleId:5}));assert(!p.sample({...low,sampleId:4}));
assert(p.sample({...ok,sampleId:6,thermalStatus:3}));assert.equal(p.reason,'Estado térmico elevado');
let c=new s.SystemBudget();assert(!c.sample({...ok,sampleId:1,processCpuPct:140}));assert(c.sample({...ok,sampleId:2,processCpuPct:140}));
assert.equal(s.cpuPct(2000,5000,1000,4000),100);assert.equal(s.cpuPct(2500,5000,1000,4000),150);assert.equal(s.cpuPct(1,1,2,2),null);assert.equal(s.cacheBytes(true),2097152);assert.equal(s.thermalLabel(-1),'Sin lectura');
console.log('System Performance: distinct sample hysteresis, CPU and thermal pressure, cache budget passed');
