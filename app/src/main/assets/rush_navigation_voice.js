(function(root){
'use strict';
function choice(v,values,fallback){return values.indexOf(v)>=0?v:fallback}
function road(s){return String(s||'').replace(/[\x00-\x1f\x7f<>]/g,' ').replace(/\bAv\.(?=\s|$)/gi,'Avenida').replace(/\bPje\.(?=\s|$)/gi,'Pasaje').replace(/\bGral\.(?=\s|$)/gi,'General').replace(/\s+/g,' ').trim().slice(0,80)}
function action(step){
 step=step||{};var t=String(step.type||'').toLowerCase(),m=String(step.modifier||'').toLowerCase(),side=m.includes('left')?'izquierda':m.includes('right')?'derecha':'',r=road(step.road);
 var exit=Number.isInteger(step.exit)&&step.exit>=1&&step.exit<=20?step.exit:null;
 var a=t==='arrive'?'llegarás a tu destino':t==='depart'?'inicia el recorrido':t.includes('exit roundabout')||t.includes('exit rotary')?'sal de la rotonda':t.includes('roundabout')||t.includes('rotary')?(exit?'entra a la rotonda y toma la salida número '+exit:'entra a la rotonda'):t==='uturn'||m.includes('uturn')||m.includes('u-turn')?'realiza un retorno':t==='off ramp'||t==='exit'?(side?'toma la salida a la '+side:'toma la salida'):t==='merge'?(side?'incorpórate por la '+side:'incorpórate a la vía'):t==='fork'||m.includes('slight')?(side?'mantente a la '+side:'continúa por la vía'):side?'gira a la '+side:'continúa por la vía';
 return a+(r&&t!=='arrive'&&t!=='depart'?' hacia '+r:'');
}
function phrase(step,d){
 var meters=Math.max(0,Math.round(d/10)*10);
 return (meters<30?'Ahora, ':meters>=1000?'En '+(Math.round(meters/100)/10).toFixed(1).replace('.',',')+' kilómetros, ':'En '+meters+' metros, ')+action(step)+'.';
}
function allowed(stage,frequency){return stage==='short'||(stage==='near'&&frequency!=='short')}
function adaptiveStage(distance,speed,previous,mode,frequency,wazeEarly){
 if(!Number.isFinite(distance)||distance<0||!Number.isFinite(speed)||speed<=1||previous==='short')return null;
 if(speed<=5)return distance<=35?'short':null;
 var v=Math.min(150,speed)/3.6,early=Math.min(500,Math.max(120,v*20)),near=Math.min(220,Math.max(35,v*8));
 if(mode==='waze'){
  if(distance<=85&&distance<=near)return 'short';
  if(wazeEarly&&frequency!=='short'&&previous!=='near'&&distance<=early&&((distance>=350&&distance<=450)||(speed<=80&&distance>=150&&distance<=250)))return 'near';
  return null;
 }
 if(distance<=near)return 'short';
 if(frequency!=='short'&&previous!=='near'&&distance<=early)return 'near';
 return null;
}
function Gate(){this.last=null}
Gate.prototype.accept=function(step,stage,now,d){
 if(!step||!stage)return false;
 var a=action(step),lat=Number(step.lat),lon=Number(step.lon),old=this.last;
 var same=old&&Number.isFinite(lat)&&Number.isFinite(lon)&&Math.hypot((lat-old.lat)*111320,(lon-old.lon)*111320*Math.cos(lat*Math.PI/180))<30&&a===old.action;
 if(same&&now-old.at>=0&&now-old.at<12000&&(stage===old.stage||old.stage==='short'))return false;
 if(old&&now-old.at>=0&&now-old.at<2500&&stage!=='short')return false;
 this.last={action:a,lat:lat,lon:lon,stage:stage,at:now};return true;
};
var api={choice:choice,road:road,action:action,phrase:phrase,allowed:allowed,adaptiveStage:adaptiveStage,Gate:Gate};
if(typeof module!=='undefined'&&module.exports)module.exports=api;else root.RushNavigationVoice=api;
})(typeof window!=='undefined'?window:this);
