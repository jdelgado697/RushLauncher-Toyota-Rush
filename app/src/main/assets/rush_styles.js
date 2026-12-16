(function(root){
'use strict';
var STYLES=[{"id":"premium","name":"Premium","desc":"Mapa protagonista · tarjetas sobrias","color":"blue","layout":["map map map gauge gauge","map map map music music"]},{"id":"sport","name":"Sport","desc":"Instrumentos amplios · vehículo y música","color":"amber","layout":["gauge gauge map map map","car car map map map","music music map map map"]},{"id":"modern","name":"Modern","desc":"Tarjetas limpias · información equilibrada","color":"teal","layout":["gauge gauge map map map","car car music music music"]},{"id":"cockpit","name":"Digital Cockpit","desc":"Instrumentación y Toyota visibles","color":"blue","layout":["gauge gauge gauge map map","car car car music music"]},{"id":"ultra","name":"Ultra","desc":"Vehículo arriba · mapa envolvente","color":"white","layout":["car car map map map","gauge gauge map map map","music music map map map"]},{"id":"carbon","name":"Carbon","desc":"Instrumentación deportiva · contraste alto","color":"red","layout":["map map map gauge gauge","car car car music music"]},{"id":"hybrid","name":"Hybrid","desc":"Mapa amplio a la derecha · panel compacto","color":"teal","layout":["gauge gauge map map map","music music map map map"]},{"id":"cockpit2","name":"Rush Cockpit 11.2","desc":"Mapa protagonista · Odín y Spotify a la vista","color":"teal","layout":["map map map map gauge gauge","map map map map music music"]},{"id":"viking","name":"Valhalla · Viking","desc":"Hierro forjado · madera ahumada · bronce","color":"bronze","layout":["gauge gauge map map map","car car map map map","music music map map map"]}],COLORS=[{"id":"default","name":"Original","dark":"","light":""},{"id":"blue","name":"Azul","dark":"#55bdf5","light":"#126b9b"},{"id":"teal","name":"Turquesa","dark":"#5cdec7","light":"#087c69"},{"id":"amber","name":"Ámbar","dark":"#ffbd66","light":"#9d520c"},{"id":"red","name":"Rojo","dark":"#ff7884","light":"#b02d40"},{"id":"white","name":"Blanco / grafito","dark":"#e3edf6","light":"#48596a"},{"id":"bronze","name":"Bronce nórdico","dark":"#e5bd78","light":"#79501c"},{"id":"copper","name":"Cobre","dark":"#eea77c","light":"#8b4120"},{"id":"steel","name":"Acero","dark":"#b5d0db","light":"#315968"}];
function normalizeStyle(v){return STYLES.some(function(x){return x.id===v})?v:'premium'}
function normalizeColor(v){return COLORS.some(function(x){return x.id===v})?v:'default'}
function getStyle(v){return STYLES.find(function(x){return x.id===normalizeStyle(v)})}
function resolveColor(style,choice){return COLORS.find(function(x){return x.id===(normalizeColor(choice)==='default'?getStyle(style).color:normalizeColor(choice))})}
var model={styles:STYLES,colors:COLORS,normalizeStyle:normalizeStyle,normalizeColor:normalizeColor,resolveColor:resolveColor};
if(typeof module!=='undefined'&&module.exports){module.exports=model;return}
var $=function(id){return document.getElementById(id)},screen=$('rushScreen'),grid=$('rushStyleGrid'),palette=$('rushStyleColors');
if(!screen||!grid||!palette)return;
var main=screen.querySelector('.main'),sizeSignature='';
function measure(){
 if(!main||document.hidden||!screen.classList.contains('drive-ui'))return;
 var w=main.clientWidth,h=main.clientHeight,layout=root.RushCockpit.layout(current,w,h);if(!layout)return;
 var key=[current,w,h].join('/');if(key===sizeSignature)return;sizeSignature=key;
 screen.setAttribute('data-cockpit-size',layout.tier);screen.setAttribute('data-cockpit-side',layout.mapSide);
 screen.setAttribute('data-cockpit-car',layout.car?'yes':'no');screen.setAttribute('data-cockpit-gauge',layout.gaugeLevel);screen.setAttribute('data-cockpit-music',layout.musicLevel);
 main.style.setProperty('--cockpit-columns',layout.columns.map(function(n){return 'minmax(0,'+n+'px)'}).join(' '));
 main.style.setProperty('--cockpit-rows',layout.rows.map(function(n){return 'minmax(0,'+n+'px)'}).join(' '));
 main.style.setProperty('--cockpit-areas',layout.areas.map(function(n){return '"'+n+'"'}).join(' '));
 main.style.setProperty('--cockpit-gap',layout.gap+'px');
 var status=$('rushCockpitSize');if(status)status.textContent='Tablero '+w+' × '+h+' px · '+(layout.tier==='wide'?'amplio':layout.tier==='compact'?'compacto':'mínimo')+(layout.car?' · Toyota visible':' · indicadores CAN compactos')+' · instrumentos '+layout.gaugeLevel+' · música '+layout.musicLevel;
 if(root.RushHomeMap)root.RushHomeMap.refresh();
}
var styleKey='rush_ui_style_v1',colorKey='rush_ui_accent_v1',current='premium',choice='default';
try{var prior=localStorage.getItem(styleKey);current=prior===null?'cockpit2':normalizeStyle(prior);if(localStorage.getItem('rush_cockpit_112_migrated')!=='yes'){if(!prior||prior==='premium'){current='cockpit2';localStorage.setItem(styleKey,current)}localStorage.setItem('rush_cockpit_112_migrated','yes')}choice=normalizeColor(localStorage.getItem(colorKey))}catch(e){}
function node(tag,cls,text){var n=document.createElement(tag);if(cls)n.className=cls;if(text)n.textContent=text;return n}
function apply(persist){
 var style=getStyle(current),color=resolveColor(current,choice);
 screen.setAttribute('data-rush-style',style.id);
 screen.style.setProperty('--rush-accent-dark',color.dark);screen.style.setProperty('--rush-accent-light',color.light);
 Array.prototype.forEach.call(grid.children,function(b){b.setAttribute('aria-pressed',String(b.dataset.style===current))});
 Array.prototype.forEach.call(palette.children,function(b){b.setAttribute('aria-pressed',String(b.dataset.color===choice))});
 var status='Diseño activo: '+style.name+' · color '+(choice==='default'?'original':color.name)+'.';
 if(persist){try{localStorage.setItem(styleKey,current);localStorage.setItem(colorKey,choice)}catch(e){status+=' No se pudo confirmar el guardado.'}}
 $('rushStyleStatus').textContent=status;
 requestAnimationFrame(function(){measure();if(!screen.classList.contains('drive-ui')&&root.RushHomeMap)root.RushHomeMap.refresh()});
}
STYLES.forEach(function(s){
 var b=node('button','rush-style-option');b.type='button';b.dataset.style=s.id;b.setAttribute('aria-pressed','false');
 var preview=node('span','rush-style-preview');preview.setAttribute('aria-hidden','true');
 preview.style.gridTemplateColumns='repeat('+s.layout[0].split(' ').length+',minmax(0,1fr))';
 preview.style.gridTemplateRows='repeat('+s.layout.length+',minmax(0,1fr))';
 preview.style.gridTemplateAreas=s.layout.map(function(r){return '"'+r+'"'}).join(' ');
 preview.style.setProperty('--preview-accent',resolveColor(s.id,'default').dark);
 [['map','MAPA'],['gauge','OBD'],['music','♫'],['car','RUSH']].forEach(function(a){
  if(!s.layout.some(function(r){return r.split(' ').indexOf(a[0])>=0}))return;
  var block=node('span','rush-preview-'+a[0],a[1]);block.style.gridArea=a[0];preview.appendChild(block);
 });
 b.appendChild(preview);b.appendChild(node('strong','',s.name));b.appendChild(node('small','',s.desc));
 b.onclick=function(){current=s.id;apply(true)};grid.appendChild(b);
});
COLORS.forEach(function(c){
 var b=node('button','rush-style-color',c.name);b.type='button';b.dataset.color=c.id;b.setAttribute('aria-pressed','false');
 b.style.setProperty('--swatch',c.dark||'#92a7b8');b.onclick=function(){choice=c.id;apply(true)};palette.appendChild(b);
});
$('rushStyleReset').onclick=function(){current='premium';choice='default';apply(true)};
$('rushStylePreview').onclick=function(){
 var home=document.querySelector('.dockbtn[data-action="home"]');if(home)home.click();
 if(!screen.classList.contains('drive-ui'))$('driveModeToggle').click();
};
apply(false);
if(main&&typeof ResizeObserver==='function')new ResizeObserver(measure).observe(main);else root.addEventListener('resize',measure);
if(typeof MutationObserver==='function')new MutationObserver(measure).observe(screen,{attributes:true,attributeFilter:['class']});
document.addEventListener('visibilitychange',function(){if(!document.hidden)measure()});
})(typeof window!=='undefined'?window:this);
