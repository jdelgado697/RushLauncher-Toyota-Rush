(function(root){
'use strict';
// Visual camera only. Neither projected coordinates nor interpolated poses
// are sent back to the router, GPS, voice, OBD or trip history.
function interval(base,perspective){return perspective?base:base>=100?67:33}
function shortest(from,to){return ((to-(from%360)+540)%360+360)%360-180}
function transform(bearing,offset,dx,dy){
 return 'translate3d(0,'+offset+'px,0) rotate('+(-bearing)+'deg) translate3d('+dx.toFixed(2)+'px,'+dy.toFixed(2)+'px,0)';
}
function canReuse(anchor,frame){
 if(!anchor||!frame||frame.perspective||anchor.perspective||!frame.following||!anchor.following||!frame.live||!anchor.live)return false;
 if(anchor.zoom!==frame.zoom||anchor.w!==frame.w||anchor.h!==frame.h||anchor.vw!==frame.vw||anchor.vh!==frame.vh||anchor.offset!==frame.offset)return false;
 var dx=anchor.x-frame.x,dy=anchor.y-frame.y;
 return Number.isFinite(dx)&&Number.isFinite(dy)&&Math.hypot(dx,dy)<=Math.min(64,Math.max(0,(frame.w-frame.vw)/2-4),Math.max(0,(frame.h-frame.vh)/2-4))&&frame.now-anchor.now<=1200;
}
// Forward preference only breaks near-equal distance ties inside the
// existing interactive coverage budget; never fetch an extra region.
function priority(x,y,cx,cy,heading){
 var dx=x-cx,dy=y-cy,d=dx*dx+dy*dy;
 if(!Number.isFinite(heading))return d;
 var a=heading*Math.PI/180,forward=dx*Math.sin(a)-dy*Math.cos(a);
 return d-.24*Math.max(-1,Math.min(1,forward));
}
function reusable(tile,key,generation,source,now){
 return !!(tile&&tile.key===key&&tile.generation===generation&&tile.source===source&&tile.ready&&Number.isFinite(tile.at)&&now>=tile.at&&now-tile.at<=30000);
}
var api={interval:interval,shortest:shortest,transform:transform,canReuse:canReuse,priority:priority,reusable:reusable};
if(typeof module!=='undefined'&&module.exports)module.exports=api;else root.RushFluidMap=api;
})(typeof window!=='undefined'?window:this);
