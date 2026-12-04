const assert=require('assert'),g=require('../app/src/main/assets/nav_geometry.js');
let q=g.project({lat:0,lon:0.005},[0,0],[0.01,0]);assert(Math.abs(q.fraction-.5)<1e-6&&q.offset<.01);
let coords=[[0,0],[.01,0],[.01,.01]],steps=g.steps([{lat:0,lon:.005},{lat:.005,lon:.01}],coords,[0,1113.2,2226.4]);assert(Math.abs(steps[0]-556.6)<1&&steps[1]>steps[0]);
assert(Number.isNaN(g.steps([{lat:2,lon:2}],coords,[0,1113.2,2226.4])[0]));
console.log('Navigation geometry tests passed');

assert(g.compatible({lat:0,lon:.005},[[0,0],[.01,0]],90));
assert(!g.compatible({lat:0,lon:.005},[[.01,0],[0,0]],90));
assert(!g.compatible({lat:1,lon:1},[[0,0],[.01,0]],90));
