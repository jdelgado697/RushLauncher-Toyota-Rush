(function(root){
'use strict';
function finite(v){return typeof v==='number'&&Number.isFinite(v)}
function clamp(v,a,b){return Math.min(b,Math.max(a,v))}
function profile(route,along,total){
 if(!route||!finite(route.seconds)||route.seconds<=0||!finite(total)||total<=0)return null;
 var points=[{m:0,s:0}],steps=route.steps||[],lastM=0,lastS=0;
 if(route.provider==='TomTom Traffic'){
  for(var i=0;i<steps.length;i++){
   var p=steps[i],m=p.routeOffsetMeters/route.meters*total,s=p.elapsedSeconds;
   if(!finite(p.routeOffsetMeters)||!finite(s)||m<lastM||s<lastS||m>total+1||s>route.seconds+1)continue;
   if(m>lastM+1&&m<total-1){points.push({m:m,s:s});lastM=m;lastS=s}
  }
 }else if(/^OSRM|^Valhalla/.test(route.provider||'')){
  var sum=0,valid=true;
  for(var i=0;i<steps.length;i++){
   var p=steps[i],m=along[i],s=p.durationSeconds;
   if(!finite(s)||s<0||!finite(m)||m<lastM){valid=false;break}
   if(m>lastM+1&&m<total-1){points.push({m:m,s:sum});lastM=m}
   sum+=s;
  }
  if(!valid||Math.abs(sum-route.seconds)>Math.max(10,route.seconds*.05))points=[{m:0,s:0}];
  else points=points.map(function(p){return {m:p.m,s:p.s*route.seconds/Math.max(1,sum)}});
 }
 points.push({m:total,s:route.seconds});
 return {points:points,seconds:route.seconds,total:total,segmented:points.length>2};
}
function remaining(p,along){
 if(!p||!finite(along))return null;
 var x=clamp(along,0,p.total),a=p.points;
 for(var i=1;i<a.length;i++){if(x<=a[i].m){var f=(x-a[i-1].m)/Math.max(.001,a[i].m-a[i-1].m);return Math.max(0,p.seconds-(a[i-1].s+f*(a[i].s-a[i-1].s)))}}
 return 0;
}
function voiceThresholds(speed){
 var v=clamp(finite(speed)?speed:0,0,150)/3.6;
 return {early:clamp(v*20,120,650),near:clamp(v*6,30,220)};
}
function voiceStage(distance,speed,previous){
 if(!finite(distance)||distance<0)return null;
 var t=voiceThresholds(speed),stage=distance<=t.near?'short':distance<=t.early?'near':null;
 if(!stage||previous==='short'||previous===stage)return null;
 return stage;
}
function rank(routes){return routes.slice().sort(function(a,b){return a.seconds-b.seconds||a.meters-b.meters})}
function pointAt(coords,cum,d){
 var lo=1,hi=cum.length-1;
 while(lo<hi){var mid=(lo+hi)>>1;if(cum[mid]<d)lo=mid+1;else hi=mid}
 var i=lo,t=clamp((d-cum[i-1])/Math.max(.001,cum[i]-cum[i-1]),0,1);
 return {lon:coords[i-1][0]+(coords[i][0]-coords[i-1][0])*t,lat:coords[i-1][1]+(coords[i][1]-coords[i-1][1])*t};
}
// A traffic quote may update ETA only if its sampled geometry agrees with
// the remaining active path in both directions and preserves travel order.
function agrees(active,cum,from,candidate,g){
 if(!active||!candidate||!cum||!g||!finite(from))return false;
 var cc=g.cumulative(candidate),len=cc[cc.length-1],left=cum[cum.length-1]-from;
 if(left<300||len<=0||Math.abs(len-left)>Math.max(60,left*.06))return false;
 function check(a,ac,start,b,bc,bstart){
  var end=ac[ac.length-1],bend=bc[bc.length-1],prev=bstart;
  var count=Math.min(96,Math.max(8,Math.ceil((end-start)/120)));
  for(var i=0;i<=count;i++){
   var fraction=i/count,p=pointAt(a,ac,start+(end-start)*fraction),expected=bstart+(bend-bstart)*fraction;
   var span=Math.max(65,Math.min(400,(bend-bstart)*.025));
   var match=g.match(p,b,bc,Math.max(bstart,prev-15,expected-span),Math.min(bend,expected+span),-1,expected).best;
   if(!match||match.offset>35)return false;
   prev=Math.max(prev,match.along);
  }return true;
 }
 return check(active,cum,from,candidate,cc,0)&&check(candidate,cc,0,active,cum,from);
}
function quoteRemaining(p,along,quote,now){
 var base=remaining(p,along);
 if(base===null||!quote||now<quote.at||now-quote.at>360000||along<quote.from)return base;
 var initial=remaining(p,quote.from);
 if(!(initial>0)||!finite(quote.seconds)||quote.seconds<=0)return base;
 return base*quote.seconds/initial;
}
var api={profile:profile,remaining:remaining,voiceThresholds:voiceThresholds,voiceStage:voiceStage,rank:rank,agrees:agrees,quoteRemaining:quoteRemaining};
if(typeof module!=='undefined'&&module.exports)module.exports=api;else root.RushSmartRouting=api;
})(typeof window!=='undefined'?window:this);
