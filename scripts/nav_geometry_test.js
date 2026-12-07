const assert=require('assert'),g=require('../app/src/main/assets/nav_geometry.js');
let q=g.project({lat:0,lon:0.005},[0,0],[0.01,0]);assert(Math.abs(q.fraction-.5)<1e-6&&q.offset<.01);
let coords=[[0,0],[.01,0],[.01,.01]],steps=g.steps([{lat:0,lon:.005},{lat:.005,lon:.01}],coords,[0,1113.2,2226.4]);assert(Math.abs(steps[0]-556.6)<1&&steps[1]>steps[0]);
assert(Number.isNaN(g.steps([{lat:2,lon:2}],coords,[0,1113.2,2226.4])[0]));
console.log('Navigation geometry tests passed');

assert(g.compatible({lat:0,lon:.005},[[0,0],[.01,0]],90));
assert(!g.compatible({lat:0,lon:.005},[[.01,0],[0,0]],90));
assert(!g.compatible({lat:1,lon:1},[[0,0],[.01,0]],90));

assert.equal(g.knownAccuracy(-1),Infinity);assert.equal(g.knownAccuracy(null),Infinity);assert.equal(g.knownAccuracy(10),10);
assert(!g.validRoute({ok:true,geometry:[[0,0],[null,0]],steps:[],meters:10,seconds:1}));
assert(g.validRoute({ok:true,geometry:[[0,0],[.01,0]],steps:[],meters:1000,seconds:60}));
const loop=[[0,0],[.01,0],[.01,.01],[0,.01],[0,0],[.01,0]],cum=g.cumulative(loop);
const crossing=g.match({lat:0,lon:.001},loop,cum,0,500,90,100);
assert(crossing.best.along<500);
const late=g.match({lat:0,lon:.001},loop,cum,cum[4]-20,cum[4]+500,90,cum[4]+100);
assert(late.best.along>cum[4]);
assert(!g.entry({lat:0,lon:0},[ [0,0],[-.004,0],[-.004,.001],[0,.001],[0,0],[.01,0]],90,{lat:0,lon:0},30,1));
assert(g.entry({lat:0,lon:.0005},[[0,0],[.01,0]],90,{lat:0,lon:0},30,4));
assert(g.advanceLimit(80,40)>g.advanceLimit(80,1));assert(g.deviation(10,false)<g.deviation(50,false));assert.equal(g.deviation(null,true),65);
console.log('Navigation Engine Pro regression tests passed');

assert.equal(g.nextTileSource('tomtom',true,false),'osm');assert.equal(g.nextTileSource('osm',true,false),'offline');assert.equal(g.nextTileSource('offline',true,false),null);assert.equal(g.nextTileSource('osm',false,false),null);assert.equal(g.nextTileSource('tomtom',true,true),'offline');
console.log('Tile fallback regression tests passed');
