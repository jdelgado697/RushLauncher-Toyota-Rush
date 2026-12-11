const assert=require('assert'),f=require('../app/src/main/assets/rush_fluid_map.js');
assert.equal(f.interval(50,false),33);assert.equal(f.interval(100,false),67);assert.equal(f.interval(50,true),50);
assert.equal(f.shortest(359,1),2);assert.equal(f.shortest(1,359),-2);assert.equal(f.shortest(721,359),-2);
const a={x:1000,y:2000,zoom:18,w:1400,h:840,vw:800,vh:480,offset:55,following:true,live:true,perspective:false,now:1000};
assert(f.canReuse(a,{...a,x:1040,y:2010,now:1500}));assert(!f.canReuse(a,{...a,x:1070,now:1500}));
for(const change of [{zoom:17},{perspective:true},{following:false},{live:false},{vw:900},{offset:0},{now:2201}])assert(!f.canReuse(a,{...a,...change}));
assert(!f.canReuse(null,a));assert(!f.canReuse(a,{...a,x:NaN}));
assert.equal(f.transform(90,55,-40,-10),'translate3d(0,55px,0) rotate(-90deg) translate3d(-40.00px,-10.00px,0)');
assert(f.priority(1,0,0,0,90)<f.priority(-1,0,0,0,90));assert(f.priority(0,-1,0,0,0)<f.priority(0,1,0,0,0));assert(f.priority(0,0,0,0,90)<f.priority(1,0,0,0,90));
const t={key:'18/1/2',generation:3,source:'osm',ready:true,at:1000};
assert(f.reusable(t,t.key,3,'osm',1001));assert(!f.reusable(t,t.key,4,'osm',1001));assert(!f.reusable(t,t.key,3,'tomtom',1001));assert(!f.reusable(t,t.key,3,'osm',31001));
console.log('Fluid camera, coverage, short rotation and tile reuse tests passed');

// 7.9: route cut is monotonic, clamped and permits exact arrival.
assert.equal(f.progressCut([0,100,200],22,20),22);assert.equal(f.progressCut([0,100,200],21,20),null);assert.equal(f.progressCut([0,100,200],19,20),null);assert.equal(f.progressCut([0,100,200],250,199),200);assert.equal(f.progressCut([0,100,200],250,200),null);assert.equal(f.progressCut([0,NaN],20,0),null);assert.equal(f.progressCut([0],20,0),null);
assert(!f.canReuse(a,{...a,now:999}));
const fallback={ready:'yes',source:'offline',fallback:'offline',fallbackAt:'1000'};
assert(f.fallbackProbe(fallback,false,true,'osm',61000,0));assert(!f.fallbackProbe(fallback,false,true,'osm',60999,0));assert(!f.fallbackProbe(fallback,false,true,'osm',61000,60000));assert(!f.fallbackProbe(fallback,true,true,'osm',61000,0));assert(!f.fallbackProbe(fallback,false,false,'osm',61000,0));assert(!f.fallbackProbe(fallback,false,true,'offline',61000,0));assert(!f.fallbackProbe({...fallback,fallbackAt:'bad'},false,true,'osm',61000,0));assert(!f.fallbackProbe({...fallback,ready:'no'},false,true,'osm',61000,0));
console.log('7.9 monotonic route cut and bounded raster fallback recovery passed');
