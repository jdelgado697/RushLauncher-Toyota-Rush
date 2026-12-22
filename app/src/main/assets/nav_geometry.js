(function(root){
'use strict';
function project(point,a,b){
 var cos=Math.cos(point.lat*Math.PI/180),ax=(a[0]-point.lon)*111320*cos,ay=(a[1]-point.lat)*111320,bx=(b[0]-point.lon)*111320*cos,by=(b[1]-point.lat)*111320;
 var x=bx-ax,y=by-ay,len=x*x+y*y,t=len>.01?Math.max(0,Math.min(1,-(ax*x+ay*y)/len)):0;
 return {fraction:t,offset:Math.hypot(ax+x*t,ay+y*t)};
}
function steps(items,coords,cumulative){
 var out=[],minimum=0;
 items.forEach(function(step){
  var best=Infinity,along=NaN;
  for(var i=1;i<coords.length;i++){
   if(cumulative[i]<minimum-15)continue;
   var q=project(step,coords[i-1],coords[i]),p=cumulative[i-1]+q.fraction*(cumulative[i]-cumulative[i-1]);
   if(p<minimum-15)continue;
   if(q.offset<best){best=q.offset;along=p;}
  }
  if(best>100||!Number.isFinite(along)){out.push(NaN);return;}
  minimum=Math.max(minimum,along);out.push(minimum);
 });
 return out;
}
function compatible(point,coords,heading){
 var best=Infinity,aligned=Infinity;
 for(var i=1;i<coords.length;i++){
  var a=coords[i-1],b=coords[i],q=project(point,a,b);
  best=Math.min(best,q.offset);
  var dx=(b[0]-a[0])*Math.cos(point.lat*Math.PI/180),dy=b[1]-a[1];
  if(Math.hypot(dx,dy)<1e-8)continue;
  var bearing=(Math.atan2(dx,dy)*180/Math.PI+360)%360;
  if(heading<0||Math.abs(((bearing-heading+540)%360)-180)<=85)aligned=Math.min(aligned,q.offset);
 }
 return best<=65&&aligned<=Math.min(65,best+25);
}
function knownAccuracy(value){return typeof value==='number'&&Number.isFinite(value)&&value>=0?value:Infinity}
function coord(p){return Array.isArray(p)&&p.length>=2&&Number.isFinite(p[0])&&Number.isFinite(p[1])&&Math.abs(p[0])<=180&&Math.abs(p[1])<=90}
function validRoute(r){return !!(r&&r.ok&&Array.isArray(r.geometry)&&r.geometry.length>=2&&r.geometry.length<=200000&&r.geometry.every(coord)&&Array.isArray(r.steps)&&Number.isFinite(r.meters)&&r.meters>0&&Number.isFinite(r.seconds)&&r.seconds>=0)}
function cumulative(coords){
 var out=[0];for(var i=1;i<coords.length;i++){
  var a=coords[i-1],b=coords[i],dx=(b[0]-a[0])*111320*Math.cos((a[1]+b[1])*Math.PI/360),dy=(b[1]-a[1])*111320;
  out.push(out[i-1]+Math.hypot(dx,dy));
 }return out;
}
function angle(a,b,lat){
 return (Math.atan2((b[0]-a[0])*Math.cos(lat*Math.PI/180),b[1]-a[1])*180/Math.PI+360)%360;
}
function difference(a,b){return Math.abs(((a-b+540)%360)-180)}
function lowerBound(a,value){var lo=0,hi=a.length;while(lo<hi){var mid=(lo+hi)>>1;if(a[mid]<value)lo=mid+1;else hi=mid}return lo}
// Search only the physically plausible corridor along the route. Never jump
// to a distant crossing simply because its perpendicular distance is smaller.
function match(point,coords,cum,lo,hi,heading,expected){
 var best=null,nearest=Infinity,candidates=[];
 for(var i=Math.max(1,lowerBound(cum,lo));i<coords.length&&cum[i-1]<=hi;i++){
  if(cum[i]-cum[i-1]<.01)continue;
  var q=project(point,coords[i-1],coords[i]),along=cum[i-1]+q.fraction*(cum[i]-cum[i-1]);
  if(along<lo-1||along>hi+1)continue;
  nearest=Math.min(nearest,q.offset);
  var turn=Number.isFinite(heading)&&heading>=0?difference(angle(coords[i-1],coords[i],point.lat),heading):0;
  var score=q.offset+Math.max(0,turn-35)*.40+(Number.isFinite(expected)?Math.min(35,Math.abs(along-expected)*.035):0);
  var candidate={along:along,offset:q.offset,index:i,turn:turn,score:score};
  if(Number.isFinite(heading)&&heading>=0&&q.offset<=20&&turn<=55)candidates.push(candidate);
  if(!best||score<best.score)best=candidate;
 }return {best:best,nearest:nearest,ambiguous:!!(root.RushSmartDriving&&root.RushSmartDriving.ambiguous(best,candidates))};
}
function advanceLimit(speed,seconds){return Math.min(1600,Math.max(110,Math.max(0,Number.isFinite(speed)?speed:0)/3.6*Math.max(1,Math.min(90,seconds))*1.8+85))}
function entry(point,coords,heading,origin,speed,elapsed){
 var cum=cumulative(coords),start=coords[0];
 if(origin&&project(origin,start,start).offset>120)return null;
 var moved=origin?project(point,[origin.lon,origin.lat],[origin.lon,origin.lat]).offset:0;
 var hi=Math.min(cum[cum.length-1],Math.max(150,advanceLimit(speed,elapsed),Math.min(1600,moved*1.5+85)));
 var result=match(point,coords,cum,0,hi,heading,null),b=result.best;
 return b&&b.offset<=65&&(heading<0||!Number.isFinite(heading)||b.turn<=85)?b:null;
}
function nextTileSource(source,offlineAvailable,offlineMode){if((source==='tomtom'||source==='satellite')&&!offlineMode)return 'osm';if(source!=='offline'&&offlineAvailable)return 'offline';return null}
function deviation(accuracy,external){return external?65:Math.max(35,Math.min(85,knownAccuracy(accuracy)*1.5+15))}
var api={project:project,steps:steps,compatible:compatible,knownAccuracy:knownAccuracy,validRoute:validRoute,cumulative:cumulative,match:match,entry:entry,advanceLimit:advanceLimit,deviation:deviation,nextTileSource:nextTileSource};
if(typeof module!=='undefined'&&module.exports)module.exports=api;else root.RushNavGeometry=api;
})(typeof window!=='undefined'?window:this);
