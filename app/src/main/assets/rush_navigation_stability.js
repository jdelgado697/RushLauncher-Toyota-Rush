(function(root){
'use strict';
function finite(x){return typeof x==='number'&&Number.isFinite(x)}
function recent(now,at,ttl){return finite(now)&&finite(at)&&at>0&&now>=at&&now-at<ttl}
function gps(now,at,accuracy,external){return recent(now,at,10000)&&((finite(accuracy)&&accuracy>=0&&accuracy<=120)||external===true)}
// Route guidance needs an accepted GNSS or NMEA fix, not Wi-Fi positioning.
function routeGps(now,at,accuracy,source,external){
 if(source==='Red')return false;
 if(source==='iPhone NMEA')return external===true&&recent(now,at,10000);
 if(source==='GPS')return gps(now,at,accuracy,false);
 return false;
}
// Tracks losses, recovery and clock rollback; never generates coordinates.
function Health(){this.gps=null;this.online=null;this.gaps=0;this.netLosses=0;this.recoveries=0}
Health.prototype.sample=function(hasGps,online){
 var lost=this.gps===true&&!hasGps,returned=this.gps===false&&hasGps,netLost=this.online===true&&!online,netReturned=this.online===false&&online;
 if(lost)this.gaps++;if(returned)this.recoveries++;if(netLost)this.netLosses++;
 this.gps=!!hasGps;this.online=!!online;return {lost:lost,returned:returned,netLost:netLost,netReturned:netReturned};
};
// Only remove managed, detached-from-registry raster elements. No arbitrary DOM cleanup.
function orphaned(children,active,overlays,retained,parents){
 var tracked=new Set();[active,overlays,parents].forEach(function(store){Object.keys(store||{}).forEach(function(k){tracked.add(store[k])})});(retained||[]).forEach(function(el){tracked.add(el)});
 return Array.prototype.filter.call(children||[],function(el){return el.classList&&(el.classList.contains('rush-base-tile')||el.classList.contains('rush-traffic-flow')||el.classList.contains('rush-traffic-incidents')||el.classList.contains('rush-hybrid-tile'))&&!tracked.has(el)});
}
function RasterAudit(){this.samples=0;this.peak=0;this.orphans=0}
RasterAudit.prototype.sample=function(count,orphans){if(!Number.isInteger(count)||count<0||!Number.isInteger(orphans)||orphans<0)return;this.samples++;this.peak=Math.max(this.peak,count);this.orphans+=orphans};
function simulation(){
 var results=[],check=function(name,fn){try{results.push({name:name,ok:!!fn()})}catch(e){results.push({name:name,ok:false})}};
 check('GPS caduca a 10 segundos',function(){return gps(10999,1000,8,false)&&!gps(11000,1000,8,false)&&!gps(999,1000,8,false)});
 check('NMEA sin precisión solo con fuente activa',function(){return gps(2000,1000,Infinity,true)&&!gps(2000,1000,Infinity,false)});
 check('Pérdida y recuperación GPS/Internet',function(){var h=new Health();h.sample(true,true);var a=h.sample(false,false),b=h.sample(true,true);return a.lost&&a.netLost&&b.returned&&b.netReturned&&h.gaps===1&&h.netLosses===1});
 check('Auditoría detecta raster huérfano sin borrar otros nodos',function(){var a={classList:{contains:k=>k==='rush-base-tile'}},b={classList:{contains:k=>k==='rush-traffic-flow'}},c={classList:{contains:()=>false}};var o=orphaned([a,b,c],{a:a},{},[],{});return o.length===1&&o[0]===b});
 return results;
}
var api={recent:recent,gps:gps,routeGps:routeGps,Health:Health,orphaned:orphaned,RasterAudit:RasterAudit,simulation:simulation};
if(typeof module!=='undefined'&&module.exports)module.exports=api;else root.RushNavigationStability=api;
})(typeof window!=='undefined'?window:this);
