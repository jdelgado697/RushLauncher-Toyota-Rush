(function(root){
'use strict';
function finite(n){return typeof n==='number'&&Number.isFinite(n)}
function fresh(at,now,ttl){return finite(at)&&at>0&&finite(now)&&now>=at&&now-at<=ttl}
function suggestion(equivalent,alternatives){
 if(!equivalent||!finite(equivalent.seconds)||equivalent.seconds<=0||!Array.isArray(alternatives))return null;
 var best=alternatives.filter(a=>a&&finite(a.seconds)&&a.seconds>0&&finite(a.meters)&&a.meters>0).sort((a,b)=>a.seconds-b.seconds||a.meters-b.meters)[0];
 if(!best)return null;var saved=equivalent.seconds-best.seconds;
 if(saved<Math.max(180,equivalent.seconds*.15))return null;
 return {route:best,saved:saved};
}
function offerFresh(offer,now,delta,displacement){
 return !!(offer&&fresh(offer.at,now,90000)&&finite(delta)&&Math.abs(delta)<=120&&finite(displacement)&&displacement<=90);
}
var labels={JAM:'Congestión',ROAD_WORK:'Trabajos viales',ROAD_CLOSURE:'Cierre informado',OTHER:'Incidente vial'};
function incident(sections,cum,along,speed,at,now){
 if(!fresh(at,now,360000)||!Array.isArray(sections)||!Array.isArray(cum)||!finite(along))return null;
 var horizon=Math.max(350,Math.min(1600,(finite(speed)?Math.max(0,speed):0)/3.6*45));
 var best=null;
 for(var i=0;i<sections.length&&i<500;i++){
  var s=sections[i];if(!s||!Object.prototype.hasOwnProperty.call(labels,s.category)||!Number.isInteger(s.start)||!Number.isInteger(s.end)||s.start<0||s.end<=s.start||s.end>=cum.length)continue;
  var a=cum[s.start],b=cum[s.end];if(!finite(a)||!finite(b)||b<=along||b<=a)continue;
  var distance=Math.max(0,a-along);if(distance>horizon)continue;
  var event={category:s.category,start:s.start,end:s.end,label:labels[s.category],distance:distance,inside:along>=a,delay:finite(s.delay)&&s.delay>=0&&s.delay<=86400?s.delay:null};
  if(!best||event.distance<best.distance)best=event;
 }
 return best;
}
// A quote belongs to its own geometry. Use a fresh, direction-compatible
// match before displaying a traffic event or calculating the quoted ETA.
function quotePosition(quote,activeAlong,activeTotal,point,heading,g){
 if(!quote||!quote.cum||!quote.route||!finite(activeAlong)||!finite(activeTotal)||activeAlong<quote.from-15)return null;
 var total=quote.cum[quote.cum.length-1],left=activeTotal-quote.from;if(!(total>0&&left>0))return null;
 var expected=Math.max(0,Math.min(total,(activeAlong-quote.from)*total/left)),span=Math.max(80,Math.min(450,total*.06));
 var m=g.match(point,quote.route.geometry,quote.cum,Math.max(0,expected-span),Math.min(total,expected+span),heading,expected);
 return m.best&&!m.ambiguous&&m.best.offset<=35&&(heading<0||m.best.turn<=75)?m.best.along:null;
}
function timeLeft(base,profile,along,smart){if(profile&&finite(along)){var n=smart.remaining(profile,along);if(finite(n)&&n>=0)return n}return base}
var api={fresh:fresh,suggestion:suggestion,offerFresh:offerFresh,incident:incident,quotePosition:quotePosition,timeLeft:timeLeft};
if(typeof module!=='undefined'&&module.exports)module.exports=api;else root.RushSmartTraffic=api;
})(typeof window!=='undefined'?window:this);
