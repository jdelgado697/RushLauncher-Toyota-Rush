const assert=require('assert'),s=require('../app/src/main/assets/rush_navigation_stability.js'),g=require('../app/src/main/assets/nav_geometry.js'),u=require('../app/src/main/assets/rush_navigation_ultra.js'),o=require('../app/src/main/assets/rush_offline_policy.js'),f=require('../app/src/main/assets/rush_fluid_map.js'),t=require('../app/src/main/assets/rush_smart_traffic.js'),Gate=require('../app/src/main/assets/rush_recovery.js'),smart=require('../app/src/main/assets/rush_smart_routing.js');
for(const result of s.simulation())assert(result.ok,result.name);
// Isolated replay, same pure modules used by the live UI. Synthetic route never sent to the bridge.
const geometry=[[-70.4,-23.6],[-70.4,-23.599],[-70.399,-23.599],[-70.399,-23.598]],cum=g.cumulative(geometry),snap=new u.Snap(),health=new s.Health(),net=new o.Network(),recovery=new Gate(15000,45000,3),audit=new s.RasterAudit();let last=0,cut=0;
for(let i=0;i<10;i++){
 let now=1000+i*1000,fix={lat:-23.6+i*.00008,lon:-70.4},p=g.match(fix,geometry,cum,0,cum[3],0,cut).best;
 assert(p&&p.offset<2);last=now;assert(s.gps(now,last,8,false));health.sample(true,true);net.sample(true,now);cut=Math.max(cut,p.along);
 snap.sample({matched:true,actualAlong:p.along,index:p.index,offset:p.offset,turn:p.turn},now,32,8,false,true);
}
let before=cut;assert(f.cut(cum,cut).fraction>0);let loss=health.sample(s.gps(20000,last,8,false),false);assert(loss.lost&&loss.netLost);snap.reset();assert(!s.gps(20000,last,8,false));assert.equal(cut,before);assert(net.sample(false,20000));assert(!net.sample(false,22000));assert(!net.sample(true,23000));assert(net.sample(true,31000));assert(health.sample(true,true).returned);
let progress={matched:true,actualAlong:before+8,index:1,offset:3,turn:0};assert(!snap.sample(progress,31000,32,8,false,true));assert(snap.sample({...progress,actualAlong:before+16},32000,32,8,false,true));
assert(!t.fresh(1000,361001,360000));assert.equal(t.suggestion({seconds:1000},[{seconds:850,meters:1000}]),null);
assert(!recovery.update(0,true));assert(recovery.update(15000,true));assert(!recovery.update(20000,true));assert(recovery.update(60000,true));assert(recovery.update(105000,true));assert(!recovery.update(150000,true));recovery.update(155000,false);recovery.update(200000,false);assert(!recovery.update(201000,true));assert(recovery.update(216000,true));
for(let i=0;i<500;i++){let el={classList:{contains:k=>k==='rush-base-tile'}},stale={classList:{contains:k=>k==='rush-base-tile'}},list=[el,stale];let orphans=s.orphaned(list,{tile:el},{},[],{});assert.equal(orphans.length,1);audit.sample(list.length,orphans.length)}
assert.equal(audit.peak,2);assert.equal(audit.orphans,500);
console.log('Navigation Stability: isolated replay, GPS loss/recovery, network hysteresis, route cut, bounded recovery and 500 raster registry cycles passed');

assert(s.routeGps(3000,2000,20,'GPS',false));assert(!s.routeGps(3000,2000,20,'Red',false));assert(s.routeGps(3000,2000,Infinity,'iPhone NMEA',true));assert(!s.routeGps(3000,2000,20,'iPhone NMEA',false));assert(!s.routeGps(12000,2000,20,'GPS',false));assert(!s.routeGps(3000,2000,20,undefined,true));
