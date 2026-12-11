(function(root){
'use strict';
var ids=['premium','sport','modern','cockpit','ultra','carbon','hybrid'];
function finite(n){return typeof n==='number'&&Number.isFinite(n)}
function tier(w,h){if(!finite(w)||!finite(h)||w<=0||h<=0)return null;return h<235||w<560?'tiny':h<345||w<760?'compact':'wide'}
function layout(style,w,h){style=ids.indexOf(style)>=0?style:'premium';var size=tier(w,h);if(!size)return null;
 var left=style==='premium'||style==='carbon',car=style!=='premium'&&style!=='hybrid'&&size==='wide';
 return {tier:size,mapSide:left?'left':'right',car:car};}
function recent(now,at,ttl){return finite(now)&&finite(at)&&now>=at&&now-at<ttl}
function lightState(mode,values,stamps,pulses,now,preview){
 var out={};['low','high','left','right','hazard'].forEach(function(k){
  var v=values[k],ttl=(k==='left'||k==='right'||k==='hazard')?2200:2200;
  var known=mode==='obd'&&typeof v==='boolean'&&recent(now,stamps[k],ttl);
  var pulse=known&&(k==='left'||k==='right'||k==='hazard')&&recent(now,pulses[k],1550);
  out[k]=known?(v||pulse?'on':'off'):'unknown';
 });
 return {states:out,source:preview?'Prueba visual · no es CAN':mode!=='obd'?'Modo visual · CAN no indicado':Object.keys(out).some(k=>out[k]!=='unknown')?'CAN calibrado':'CAN sin lectura reciente'};
}
function musicFresh(info,now,at){return !!(info&&info.hasData===true&&info.playing===true&&recent(now,at,45000))}
var api={tier:tier,layout:layout,lightState:lightState,musicFresh:musicFresh};
if(typeof module!=='undefined'&&module.exports){module.exports=api;return}
root.RushCockpit=api;
})(typeof window!=='undefined'?window:this);
