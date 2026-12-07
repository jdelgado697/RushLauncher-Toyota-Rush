(function(root){
'use strict';
function finite(x){return typeof x==='number'&&Number.isFinite(x)}
function limitAt(sections,cum,along,margin){
 if(!Array.isArray(sections)||!Array.isArray(cum)||!finite(along)||!finite(margin)||margin<0)return null;
 var hits=sections.filter(function(s){return s&&Number.isInteger(s.start)&&Number.isInteger(s.end)&&s.start>=0&&s.end<cum.length&&s.end>s.start&&Number.isInteger(s.kmh)&&s.kmh>=5&&s.kmh<=160&&along>=cum[s.start]+margin&&along<=cum[s.end]-margin});
 return hits.length&&hits.every(function(s){return s.kmh===hits[0].kmh})?hits[0].kmh:null;
}
function pointAt(coords,cum,d){
 var lo=1,hi=cum.length-1;
 while(lo<hi){var mid=(lo+hi)>>1;if(cum[mid]<d)lo=mid+1;else hi=mid}
 var i=lo,t=Math.max(0,Math.min(1,(d-cum[i-1])/Math.max(.001,cum[i]-cum[i-1])));
 return [coords[i-1][0]+(coords[i][0]-coords[i-1][0])*t,coords[i-1][1]+(coords[i][1]-coords[i-1][1])*t];
}
function angle(a,b){return Math.atan2((b[0]-a[0])*Math.cos((a[1]+b[1])*Math.PI/360),b[1]-a[1])*180/Math.PI}
function delta(a,b){return Math.abs(((b-a+540)%360)-180)}
function curve(coords,cum,along,speed,nextTurn){
 if(!finite(speed)||speed<40||!finite(along)||!finite(nextTurn)||nextTurn<300||coords.length<3)return null;
 var end=cum[cum.length-1],horizon=Math.min(250,Math.max(100,speed/3.6*8));
 for(var d=60;d<=horizon&&along+d+35<end;d+=20){
  var x=along+d,a=pointAt(coords,cum,x-35),b=pointAt(coords,cum,x),c=pointAt(coords,cum,x+35);
  if(delta(angle(a,b),angle(b,c))>=45)return Math.round(d/10)*10;
 }return null;
}
function Tracker(){this.reset()}
Tracker.prototype.reset=function(){this.last=null;this.moving=0;this.stopped=0;this.distance=0;this.overSince=null;this.over=false;this.lastLimit=null;this.warned=false};
Tracker.prototype.sample=function(now,speed,valid,limit,tolerance){
 var old=this.last,dt=old&&now>old.at&&now-old.at<=5000?(now-old.at)/1000:0;
 if(valid&&finite(speed)&&speed>=0&&speed<=250){
  if(dt&&old.valid&&old.speed>=5&&speed>=5){this.moving+=dt;this.distance+=(old.speed+speed)/7.2*dt;this.stopped=0}
  else if(dt&&old.valid&&old.speed<=1&&speed<=1){this.stopped+=dt;if(this.stopped>=900){this.moving=0;this.warned=false}}
  else this.stopped=0;
 }else this.stopped=0;
 this.last={at:now,speed:speed,valid:valid&&finite(speed)};
 if(!dt||!valid||!finite(speed)||!finite(limit)||limit!==this.lastLimit||speed<=limit+tolerance){this.overSince=null;this.over=false}
 this.lastLimit=limit;
 if(valid&&finite(speed)&&finite(limit)&&speed>limit+tolerance){
  if(this.overSince===null)this.overSince=now;
  this.over=now-this.overSince>=3000;
 }
 return {over:this.over,moving:this.moving,distance:this.distance};
};
Tracker.prototype.restDue=function(minutes){return this.moving>=minutes*60&&!this.warned};
function logEvent(rows,code,now){var out=rows.slice(-39);out.push({code:code,at:now});return out}
var api={limitAt:limitAt,curve:curve,Tracker:Tracker,logEvent:logEvent};
if(typeof module!=='undefined'&&module.exports)module.exports=api;else root.RushNavigationSafety=api;
})(typeof window!=='undefined'?window:this);
