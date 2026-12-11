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
 return Number.isFinite(dx)&&Number.isFinite(dy)&&Math.hypot(dx,dy)<=Math.min(64,Math.max(0,(frame.w-frame.vw)/2-4),Math.max(0,(frame.h-frame.vh)/2-4))&&Number.isFinite(frame.now)&&Number.isFinite(anchor.now)&&frame.now>=anchor.now&&frame.now-anchor.now<=1200;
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
// Inverse rotate the viewport around the translated camera. Cover every
// possible angle, plus the maximum 64 px camera-only movement and a seam guard.
function coverage(w,h,offset,rotating){
 if(rotating){var r=Math.ceil(Math.hypot(w/2,h/2+Math.abs(offset))+68);return {width:2*r,height:2*r,halfW:r,halfH:r}}
 return {width:Math.ceil(w+8),height:Math.ceil(h+8),halfW:w/2+4,halfH:h/2+4};
}
function cells(center,n,tile,halfW,halfH){
 var out=[],minX=Math.floor((center.x-halfW)/tile),maxX=Math.floor((center.x+halfW)/tile),minY=Math.floor((center.y-halfH)/tile),maxY=Math.floor((center.y+halfH)/tile);
 for(var y=minY;y<=maxY;y++){if(y<0||y>=n)continue;for(var x=minX;x<=maxX;x++)out.push({x:x,y:y})}return out;
}
// Cut in the interior of a segment instead of deleting the entire segment.
// Cumulative metres belong to the original unmodified navigation geometry.
function cut(cum,along){
 if(!Array.isArray(cum)||cum.length<2||!Number.isFinite(along)||along<=0)return {index:1,fraction:0};
 var end=cum[cum.length-1];if(along>=end)return {index:cum.length-1,fraction:1};
 var lo=1,hi=cum.length-1;while(lo<hi){var mid=(lo+hi)>>1;if(cum[mid]<along)lo=mid+1;else hi=mid}
 return {index:lo,fraction:Math.max(0,Math.min(1,(along-cum[lo-1])/Math.max(.000001,cum[lo]-cum[lo-1])))};
}
// The cut never moves backwards and ignores tiny changes except at arrival.
function progressCut(cum,along,previous){
 if(!Array.isArray(cum)||cum.length<2||!Number.isFinite(along)||!Number.isFinite(previous)||previous<0)return null;
 var end=cum[cum.length-1];if(!Number.isFinite(end)||end<=0)return null;
 var next=Math.min(end,along);return next>previous&&(next-previous>=2||next===end)?next:null;
}
// No probes without validated internet, no traffic on fallback, and no bursts.
function fallbackProbe(d,offline,online,primary,now,last){
 if(!d||offline||!online||d.ready!=='yes'||!d.fallback||d.source===primary)return false;
 var at=Number(d.fallbackAt);return Number.isFinite(at)&&at>0&&Number.isFinite(now)&&Number.isFinite(last)&&now>=at&&now-at>=60000&&now>=last&&now-last>=5000;
}
var api={progressCut:progressCut,fallbackProbe:fallbackProbe,interval:interval,shortest:shortest,transform:transform,canReuse:canReuse,priority:priority,reusable:reusable,coverage:coverage,cells:cells,cut:cut};
if(typeof module!=='undefined'&&module.exports)module.exports=api;else root.RushFluidMap=api;
})(typeof window!=='undefined'?window:this);
