(function(root){
'use strict';
function theme(v){return ['auto','day','night'].indexOf(v)>=0?v:'auto'}
function effective(v,dark){v=theme(v);return v==='night'||v==='auto'&&dark?'dark':'light'}
function metric(eta,state,online,local){
 if(state==='arrived')return {distance:'0 m',minutes:'0 min',time:'—',status:'Destino alcanzado'};
 if(state!=='active'||!eta||!Number.isFinite(eta.meters)||eta.meters<0||!Number.isFinite(eta.minutes)||eta.minutes<0||!/^\d{2}:\d{2}$/.test(eta.time||''))return {distance:'—',minutes:'—',time:'—',status:state==='gps'?'GPS sin actualizar':state==='offroute'?'Fuera de ruta':'Calculando'};
 return {distance:eta.meters<950?Math.round(eta.meters/10)*10+' m':(eta.meters/1000).toFixed(1)+' km',minutes:eta.minutes+' min',time:eta.time,status:!online?'OFFLINE · estimado':local?'BRouter · estimado':'Llegada estimada'};
}
var api={theme:theme,effective:effective,metric:metric};
if(typeof module!=='undefined'&&module.exports){module.exports=api;return}
var key='rush_nav_map_theme',mode='auto';try{mode=theme(root.localStorage.getItem(key))}catch(e){}
var host=document.querySelector('.home-map'),select=document.getElementById('rushNavMapTheme');
 var socialSelect=document.getElementById('rushMapSocialStyle'),styleKey='rush_map_visual_style',visual='social';
 try{visual=localStorage.getItem(styleKey)==='classic'?'classic':'social'}catch(e){}
 if(host)host.classList.toggle('rush-map-social',visual==='social');
 if(socialSelect){socialSelect.value=visual;socialSelect.onchange=function(){
  try{if(!root.Rush||!root.Rush.voiceIsStopped||!root.Rush.voiceIsStopped()){socialSelect.value=visual;return}
   var v=socialSelect.value==='classic'?'classic':'social';localStorage.setItem(styleKey,v);if(localStorage.getItem(styleKey)!==v)throw Error('save');visual=v;if(host)host.classList.toggle('rush-map-social',visual==='social');if(root.RushHomeMap)root.RushHomeMap.refresh();
  }catch(e){socialSelect.value=visual}
 };}
function apply(){var value=effective(mode,document.documentElement.getAttribute('data-theme')==='dark');if(host)host.classList.toggle('rush-nav-night',value==='dark');return value}
if(select){select.value=mode;select.onchange=function(){
 try{if(!root.Rush||!root.Rush.voiceIsStopped||!root.Rush.voiceIsStopped()){select.value=mode;return}
 var next=theme(select.value);root.localStorage.setItem(key,next);if(root.localStorage.getItem(key)!==next)throw Error('save');mode=next;apply();if(root.RushHomeMap)root.RushHomeMap.refresh();
 }catch(e){select.value=mode}
}}
api.mapTheme=apply;root.RushNavigationInterface=api;apply();
if(typeof MutationObserver==='function')new MutationObserver(function(){apply();if(root.RushHomeMap)root.RushHomeMap.refresh()}).observe(document.documentElement,{attributes:true,attributeFilter:['data-theme']});
})(typeof window!=='undefined'?window:this);
