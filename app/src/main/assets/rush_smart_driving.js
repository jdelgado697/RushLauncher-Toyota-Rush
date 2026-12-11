(function(root){
'use strict';
var arrows={'left':'↰','slight left':'↖','sharp left':'↰','straight':'↑','slight right':'↗','right':'↱','sharp right':'↱','uturn':'↶'};
function finite(n){return typeof n==='number'&&Number.isFinite(n)}
function kind(step){var t=String(step&&step.type||'').toLowerCase();return t.includes('roundabout')||t.includes('rotary')?'roundabout':t==='off ramp'||t==='exit'?'exit':t==='on ramp'||t==='merge'?'merge':t==='depart'||t==='arrive'||t==='continue'||t==='notification'||t==='new name'?'none':'turn'}
function lanes(raw){
 if(!Array.isArray(raw)||!raw.length||raw.length>10)return [];
 var out=[];for(var i=0;i<raw.length;i++){var l=raw[i];if(!l||typeof l.valid!=='boolean'||!Array.isArray(l.indications)||!l.indications.length||l.indications.length>5||l.indications.some(x=>!Object.prototype.hasOwnProperty.call(arrows,x)))return [];out.push({valid:l.valid,arrows:l.indications.map(x=>arrows[x]).filter((x,i,a)=>a.indexOf(x)===i).join(' '),label:l.indications.join(', ')})}
 return out.some(l=>l.valid)?out:[];
}
function horizon(speed){return Math.max(140,Math.min(550,(finite(speed)?Math.max(0,speed):0)/3.6*18))}
function details(step,d,speed,confident){
 if(!confident||!step||!finite(d)||d<0||d>horizon(speed))return {label:'',lanes:[]};
 var k=kind(step),exit=Number.isInteger(step.exit)&&step.exit>=1&&step.exit<=20?step.exit:null;
 var highway=typeof step.highwayExit==='string'&&/^[0-9A-Za-z, -]{1,24}$/.test(step.highwayExit)?step.highwayExit:'';
 var label=k==='roundabout'?(exit?'Rotonda · salida '+exit:'Rotonda próxima'):k==='exit'?(highway?'Salida de autopista '+highway:'Salida próxima'):k==='merge'?'Incorporación próxima':'';
 return {label:label,lanes:d<=Math.min(350,horizon(speed))&&k!=='none'?lanes(step.lanes):[]};
}
function zoomFor(distance,speed,type,current,near){
 var k=kind({type:type}),v=finite(speed)?Math.max(0,speed):0;
 if(!finite(distance)||distance<0||k==='none')return null;
 var enter=k==='exit'||k==='roundabout'||k==='merge'?Math.max(160,Math.min(500,v/3.6*16)):Math.max(100,Math.min(300,v/3.6*12));
 if(distance>enter+(near?100:0))return null;
 return v>=75&&distance>130?17:18;
}
function ambiguous(best,candidates){
 return !!(best&&best.offset<=20&&best.turn<=55&&candidates.some(c=>c!==best&&Math.abs(c.along-best.along)>70&&c.offset<=20&&c.turn<=55&&c.score-best.score<=5));
}
var api={kind:kind,lanes:lanes,horizon:horizon,details:details,zoomFor:zoomFor,ambiguous:ambiguous};
if(typeof module!=='undefined'&&module.exports)module.exports=api;else root.RushSmartDriving=api;
})(typeof window!=='undefined'?window:this);
