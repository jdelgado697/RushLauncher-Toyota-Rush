const assert=require('assert'),d=require('../app/src/main/assets/rush_navigation_diagnostic.js');
let h=new d.Histogram();for(let i=0;i<95;i++)h.add(20);for(let i=0;i<5;i++)h.add(800);h.add(-1);h.add(NaN);assert.equal(h.n,100);assert.equal(h.p95(),33);
let s=new d.Session();s.frame(600,30,'full');s.frame(10,2,'visual');s.frame(700,5,'error');assert.equal(s.stalls,2);assert.equal(s.renderErrors,1);assert.equal(s.render.n,1);
s.coverage(4,8);s.coverage(0,8);s.coverage(-1,-1);assert.equal(s.partialSamples,2);assert.equal(s.emptySamples,1);
s.gps(1000,'GPS',300,10,2);s.gps(2000,'GPS',400,11,3);s.gps(13000,'GPS',200,12,4);s.gps(14000,'iPhone NMEA',null,13,4);s.gps(15000,'iPhone NMEA',null,14,4);assert.equal(s.gpsGaps,1);assert.equal(s.androidAge.n,3);assert.equal(s.nmeaInterval.n,1);assert.equal(s.gpsRejected,2);s.pauseGps();s.gps(90000,'iPhone NMEA',null,15,4);assert.equal(s.gpsGaps,1);
s.begin(1,0,false);s.begin(2,200,true);s.finish(1,500,'success');s.finish(2,800,'rejected');assert.equal(s.routeCancelled,1);assert.equal(s.routeRejected,1);assert.equal(s.routeSuccess,0);assert.equal(s.routeTime.n,1);
s.tile('invalidTiles');s.tile('unknown');assert.equal(s.invalidTiles,1);assert(Object.values(s.snapshot()).every(Number.isFinite));s.reset();assert.equal(s.routeRequests,0);
console.log('Navigation Diagnostic: bounded histograms, GPS gaps, coverage and request outcomes passed');
