(function(root){
'use strict';
var ids=['premium','sport','modern','cockpit','ultra','carbon','hybrid','viking','cockpit2'];
function finite(n){return typeof n==='number'&&Number.isFinite(n)}
function tier(w,h){if(!finite(w)||!finite(h)||w<=0||h<=0)return null;return h<235||w<560?'tiny':h<345||w<760?'compact':'wide'}
// The grid and visibility budget have one source of truth. Sizes are CSS px.
function layout(style,w,h){
 style=ids.indexOf(style)>=0?style:'premium';var size=tier(w,h);if(!size)return null;
 var left=style==='premium'||style==='carbon'||style==='cockpit2',gap=Math.max(0,Math.min(size==='wide'?6:4,Math.floor(Math.min(w,h)/4)));
 var car=size==='wide'&&style!=='premium'&&style!=='hybrid'&&style!=='cockpit2'&&h>=420&&w>=800;
 var col=style==='cockpit2'?(size==='tiny'?0.42:size==='compact'?.37:.33):size==='wide'?(style==='cockpit'?0.49:style==='modern'?0.38:style==='sport'?0.43:style==='ultra'?0.39:style==='carbon'?0.42:style==='hybrid'?0.35:style==='viking'?0.43:0.37):0.42;
 var panel=Math.floor((w-gap)*col),mapW=Math.max(0,w-gap-panel);
 var rows,areas,gaugeH,musicH,carH=0,musicW=panel;
 if(car&&(style==='sport'||style==='ultra'||style==='viking')){
  carH=Math.floor((h-2*gap)*.22);musicH=Math.floor((h-2*gap)*.27);gaugeH=h-2*gap-carH-musicH;
  rows=style!=='ultra'?[gaugeH,carH,musicH]:[carH,gaugeH,musicH];
  areas=style!=='ultra'?['gauge map','car map','music map']:['car map','gauge map','music map'];
 }else if(car){
  gaugeH=Math.floor((h-gap)*.70);musicH=h-gap-gaugeH;carH=musicH;musicW=mapW;
  rows=[gaugeH,musicH];areas=left?['map gauge','car music']:['gauge map','car music'];
  if(left){musicW=panel;}
 }else{
  musicH=Math.floor((h-gap)*(style==='cockpit2'?.40:size==='tiny'?.36:.33));gaugeH=h-gap-musicH;
  rows=[gaugeH,musicH];areas=left?['map gauge','map music']:['gauge map','music map'];
 }
 var gaugeLevel=gaugeH>=270&&panel>=250?'full':gaugeH>=190&&panel>=170?'medium':gaugeH>=120&&panel>=115?'small':'minimal';
 var musicLevel=musicH>=105&&musicW>=300?'full':musicH>=70&&musicW>=160?'stacked':'controls';
 return {tier:size,mapSide:left?'left':'right',car:car,gap:gap,columns:left?[mapW,panel]:[panel,mapW],rows:rows,areas:areas,gaugeLevel:gaugeLevel,musicLevel:musicLevel,carH:carH,musicW:musicW,gaugeH:gaugeH,musicH:musicH};
}
function recent(now,at,ttl){return finite(now)&&finite(at)&&now>=at&&now-at<ttl}
function lightState(mode,values,stamps,pulses,now,preview){
 var out={};['low','high','left','right','hazard'].forEach(function(k){
  var v=values[k];
  var known=!preview&&mode==='obd'&&typeof v==='boolean'&&recent(now,stamps[k],2200);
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

