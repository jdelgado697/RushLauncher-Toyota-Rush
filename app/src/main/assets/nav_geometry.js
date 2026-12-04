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
var api={project:project,steps:steps,compatible:compatible};
if(typeof module!=='undefined'&&module.exports)module.exports=api;else root.RushNavGeometry=api;
})(typeof window!=='undefined'?window:this);
