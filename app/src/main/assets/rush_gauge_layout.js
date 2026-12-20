(function(root){
'use strict';
// Layout uses the actual card dimensions in CSS pixels, including on old WebViews.
function clamp(n,min,max){return Math.max(min,Math.min(max,n));}
function compute(width,height,kind,details,digits){
 var w=Math.floor(width),h=Math.floor(height);
 if(!Number.isFinite(w)||!Number.isFinite(h)||w<1||h<1)return null;
 var pad=h<42?1:h<70?2:4;
 var innerW=Math.max(1,w-2*pad),innerH=Math.max(1,h-2*pad);
 var micro=innerH<40,short=kind==='speed'&&innerW<65;
 var titleRow=micro?0:clamp(Math.floor(innerH*.15),9,17);
 var unitRow=clamp(Math.floor(innerH*.15),8,16);
 // A very small card retains number and unit before any secondary detail.
 unitRow=Math.min(unitRow,Math.max(0,innerH-titleRow-1));
 var sourceRow=details&&innerH>=76?clamp(Math.floor(innerH*.12),9,14):0;
 var face=Math.max(1,innerH-titleRow-unitRow-sourceRow);
 var arc=Math.min(innerW,face),mode=micro?'micro':arc>=120?'arc':'digital';
 var count=Math.max(kind==='rpm'?4:3,Math.min(18,Number(digits)||0));
 var factor=count*.72;
 // The arc's clear interior is ~68% of its SVG square. Reserve clearance
 // for the whole text, including the corner radius of the numeric glyphs.
 var font=mode==='arc'?Math.min(52,Math.floor(arc*.56/factor),Math.floor(arc*.31)):
    Math.min(52,Math.floor(face*.80),Math.floor(innerW/factor));
 font=Math.max(1,font);
 var titleChars=kind==='speed'?(short?4:9):3;
 var unitChars=micro&&kind==='rpm'?9:kind==='rpm'?5:4;
 var titleFont=Math.max(1,Math.min(12,Math.max(1,titleRow-2),Math.floor(innerW/(titleChars*.76))));
 var unitFont=Math.max(1,Math.min(13,Math.max(1,unitRow-2),Math.floor(innerW/(unitChars*.76))));
 return {mode:mode,pad:pad,titleRow:titleRow,unitRow:unitRow,sourceRow:sourceRow,face:face,arc:mode==='arc'?arc:0,font:font,titleFont:titleFont,unitFont:unitFont,sourceFont:Math.max(1,Math.min(10,Math.max(1,sourceRow-2),Math.floor(innerW/8))),short:short};
}
var api={compute:compute};
if(typeof module!=='undefined'&&module.exports){module.exports=api;return;}
root.RushGaugeLayout=api;
var cards=Array.prototype.slice.call(document.querySelectorAll('.rush-dial.rush-dial-fit'));
var scheduled=false,signatures=typeof WeakMap==='function'?new WeakMap():null;
function refresh(){
 scheduled=false;
 cards.forEach(function(card){
  var kind=card.getAttribute('data-gauge-kind'),number=card.querySelector('.dial-number');
  var text=number?number.textContent:'',w=card.clientWidth,h=card.clientHeight,details=!!card.closest('.obd-gauge-row');
  var sig=[w,h,kind,details,text.length].join('/');
  if(signatures&&signatures.get(card)===sig)return;
  var x=compute(w,h,kind,details,text.length);if(!x)return;
  if(signatures)signatures.set(card,sig);
  card.setAttribute('data-gauge-mode',x.mode);
  card.setAttribute('data-gauge-source',x.sourceRow>0?'yes':'no');
  card.setAttribute('data-gauge-unit',x.unitRow>0?'yes':'no');
  var title=card.querySelector('.dial-title'),unit=card.querySelector('.dial-unit');
  var label=kind==='speed'?(x.short?'VEL.':'VELOCIDAD'):'RPM';
  var unitText=kind==='speed'?'km/h':x.mode==='micro'?'RPM ×1000':'×1000';
  if(title&&title.textContent!==label)title.textContent=label;
  if(unit&&unit.textContent!==unitText)unit.textContent=unitText;
  var props={pad:x.pad,title:x.titleRow,unit:x.unitRow,source:x.sourceRow,arc:x.arc,number:x.font,'title-font':x.titleFont,'unit-font':x.unitFont,'source-font':x.sourceFont};
  Object.keys(props).forEach(function(k){card.style.setProperty('--gauge-'+k,props[k]+'px');});
 });
}
function request(){if(scheduled)return;scheduled=true;root.requestAnimationFrame(refresh);}
api.refresh=refresh;
if(typeof ResizeObserver==='function'){
 var observer=new ResizeObserver(request);cards.forEach(function(card){observer.observe(card);});
}
if(typeof MutationObserver==='function'){
 var mutations=new MutationObserver(request);
 cards.forEach(function(card){var number=card.querySelector('.dial-number');if(number)mutations.observe(number,{childList:true,characterData:true,subtree:true});});
 ['rushScreen','obdDashboardPanel'].forEach(function(id){var el=document.getElementById(id);if(el)mutations.observe(el,{attributes:true,attributeFilter:['hidden','class','data-rush-style','data-cockpit-gauge']});});
}
root.addEventListener('resize',request);
document.addEventListener('visibilitychange',function(){if(!document.hidden)request();});
refresh();request();
})(typeof window!=='undefined'?window:this);
