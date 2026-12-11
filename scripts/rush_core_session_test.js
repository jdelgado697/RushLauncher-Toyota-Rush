const assert=require('assert'),c=require('../app/src/main/assets/rush_core_session.js'),g=require('../app/src/main/assets/nav_geometry.js');
assert(c.shouldSave(31000,1000,200,50));assert(!c.shouldSave(30999,1000,200,50));assert(!c.shouldSave(31000,1000,199,50));assert(!c.shouldSave(0,1000,300,0));
const line=[[0,0],[0,.01],[0,.02],[0,.03]];
let m=c.resumeMatch({lat:.015,lon:0},line,1000,g);assert(m&&m.along>1600&&m.along<1700);
assert(!c.resumeMatch({lat:.029,lon:0},line,100,g));assert(!c.resumeMatch({lat:.015,lon:.002},line,1000,g));
const crossing=[[0,0],[0,.002],[.002,.002],[.002,0],[0,0],[0,-.002]];
assert(!c.resumeMatch({lat:0,lon:0},crossing,undefined,g));
assert(c.resumeMatch({lat:.001,lon:0},line,0,g));
console.log('Core session progress checkpoint and conservative route recovery passed');
