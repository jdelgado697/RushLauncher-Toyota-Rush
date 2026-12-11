(function(root){
'use strict';
function finite(x){return typeof x==='number'&&Number.isFinite(x)}
// Bounded local-only parent raster. Coordinates are not sent to network.
function parent(z,x,y){if(!Number.isInteger(z)||z<=3||z>19||!Number.isInteger(x)||!Number.isInteger(y)||x<0||y<0||x>=2**z||y>=2**z)return null;return {z:z-1,x:Math.floor(x/2),y:Math.floor(y/2)}}
function retainedValid(at,now){return finite(at)&&now>=at&&now-at<=30000}
function FrameBudget(){this.slow=false;this.bad=0;this.good=0;this.resetWindow()}
FrameBudget.prototype.resetWindow=function(){this.n=0;this.cost=0;this.waits=0};
FrameBudget.prototype.add=function(wait,work){if(!finite(wait)||!finite(work)||wait<0||work<0)return;this.n++;this.cost+=Math.min(work,1000);if(wait>=80)this.waits++};
FrameBudget.prototype.sample=function(){if(this.n>=8){var bad=this.cost/this.n>=24||this.waits/this.n>=.25,good=this.cost/this.n<=12&&this.waits/this.n<=.05;this.bad=bad?this.bad+1:0;this.good=good?this.good+1:0;if(this.bad>=2)this.slow=true;if(this.good>=3)this.slow=false;}else{this.bad=0;this.good=0}this.resetWindow();return this.slow};
FrameBudget.prototype.interval=function(mode,base,perspective){return mode==='auto'&&this.slow?Math.max(base,perspective?100:67):base};
// Require coherent projected progress before visual snapping. Never feed it to GPS.
function Snap(){this.reset()}
Snap.prototype.reset=function(){this.previous=null;this.confirmed=null};
Snap.prototype.sample=function(p,now,speed,acc,external,headingFresh){
 var ok=p&&p.matched&&finite(p.actualAlong)&&p.index>=1&&finite(p.offset)&&p.turn<=30&&headingFresh&&finite(speed)&&speed>=8&&(external?p.offset<=12:finite(acc)&&acc>=0&&acc<=20&&p.offset<=Math.min(12,Math.max(4,acc)));
 if(!ok){this.reset();return false}
 var old=this.previous;this.previous={at:now,along:p.actualAlong};
 var dt=old?(now-old.at)/1000:0;
 if(!old||dt<.4||dt>4||p.actualAlong<old.along-5||p.actualAlong-old.along>speed/3.6*dt*1.8+15){this.confirmed=null;return false}
 this.confirmed={at:now,along:p.actualAlong};return true;
};
// Require sustained deviation AND displacement, not just repeated identical fixes.
function Deviation(){this.reset()}
Deviation.prototype.reset=function(){this.first=null;this.last=null;this.count=0;this.travel=0};
Deviation.prototype.sample=function(now,point,off,speed,headingFresh){
 if(!off||!point||!finite(speed)||speed<5||!headingFresh){this.reset();return false}
 if(this.last&&now-this.last.at<650)return false;
 if(!this.last||now-this.last.at>4000||now<=this.last.at){this.reset();this.first=now}
 if(this.last){var d=Math.hypot((point.lat-this.last.lat)*111320,(point.lon-this.last.lon)*111320*Math.cos(point.lat*Math.PI/180));if(d>speed/3.6*(now-this.last.at)/1000*2+25){this.reset();this.first=now}else this.travel+=d}
 this.last={at:now,lat:point.lat,lon:point.lon};this.count++;
 return this.count>=4&&now-this.first>=3000&&this.travel>=Math.min(25,Math.max(8,speed/3.6*2));
};
var api={parent:parent,retainedValid:retainedValid,FrameBudget:FrameBudget,Snap:Snap,Deviation:Deviation};
if(typeof module!=='undefined'&&module.exports)module.exports=api;else root.RushNavigationUltra=api;
})(typeof window!=='undefined'?window:this);
