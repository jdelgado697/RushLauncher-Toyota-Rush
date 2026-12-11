(function(root){
'use strict';
var MAX=24,TTL=90*86400000;
function clean(p){
 if(!p||typeof p.lat!=='number'||typeof p.lon!=='number'||!Number.isFinite(p.lat)||!Number.isFinite(p.lon)||Math.abs(p.lat)>90||Math.abs(p.lon)>180||typeof p.name!=='string'||!p.name.trim())return null;
 return {lat:p.lat,lon:p.lon,name:p.name.trim().slice(0,100)};
}
function id(p){return p.lat.toFixed(4)+','+p.lon.toFixed(4)}
function searchName(v){return String(v||'').normalize('NFD').replace(/[\u0300-\u036f]/g,'').toLowerCase().replace(/[^a-z0-9]+/g,' ').trim()}
function matches(name,q){var n=searchName(name),tokens=searchName(q).split(' ').filter(Boolean);return tokens.every(function(t){return n.indexOf(t)>=0})}
function closePlace(a,b){if(!a||!b)return false;return Math.hypot((a.lat-b.lat)*111320,(a.lon-b.lon)*111320*Math.cos(a.lat*Math.PI/180))<=25}
function samePlace(a,b){return !!(a&&b&&(id(a)===id(b)||searchName(a.name)===searchName(b.name)&&closePlace(a,b)))}
function migrateFavorites(raw,now){return normalize(raw,now).filter(function(r){return r.pin}).map(function(r){return {lat:r.lat,lon:r.lon,name:r.name,pin:true,last:0,total:0,counts:Array(8).fill(0)}})}
function bucket(date){return (date.getDay()===0||date.getDay()===6?4:0)+Math.floor(date.getHours()/6)}
function normalize(raw,now){
 var seen=new Set(),out=[];
 (Array.isArray(raw)?raw:[]).slice(0,MAX*2).forEach(function(r){
  var p=clean(r);if(!p||seen.has(id(p)))return;
  var pin=r.pin===true,last=Number.isFinite(r.last)&&r.last>=946684800000&&r.last<=now?r.last:0;
  if(!pin&&(!last||now-last>TTL))return;
  var counts=Array.isArray(r.counts)&&r.counts.length===8?r.counts.map(function(n){return Number.isInteger(n)&&n>=0&&n<=999?n:0}):Array(8).fill(0);
  var total=Number.isInteger(r.total)&&r.total>=0&&r.total<=999?r.total:0;
  seen.add(id(p));out.push({lat:p.lat,lon:p.lon,name:p.name,pin:pin,last:last,total:total,counts:counts});
 });
 return out.sort(function(a,b){return Number(b.pin)-Number(a.pin)||b.last-a.last}).slice(0,MAX);
}
function update(raw,place,date,kind){
 var now=date.getTime(),rows=normalize(raw,now),p=clean(place);if(!p||!Number.isFinite(now))return rows;
 var key=id(p),row=rows.find(function(r){return samePlace(r,p)});
 if(kind==='remove'){return rows.filter(function(r){return !samePlace(r,p)})}
 if(!row){row={lat:p.lat,lon:p.lon,name:p.name,pin:false,last:0,total:0,counts:Array(8).fill(0)};rows.unshift(row)}
 if(kind==='pin'){row.pin=true}
 if(kind==='route'){row.last=now;row.total=Math.min(999,row.total+1);var b=bucket(date);row.counts[b]=Math.min(999,row.counts[b]+1)}
 return normalize(rows,now);
}
function merge(local,other){var out=[];(local||[]).concat(other||[]).forEach(function(p){if(clean(p)&&!out.some(function(x){return samePlace(x,p)||closePlace(x,p)}))out.push(p)});return out.slice(0,6)}
function rank(raw,date,query){
 var now=date.getTime(),b=bucket(date),q=String(query||'').toLowerCase().trim();
 function score(r){return (r.pin?10000:0)+Math.min(r.total,100)*2+Math.min(r.counts[b],100)*4+(r.last?Math.max(0,14-(now-r.last)/86400000):0)}
 return normalize(raw,now).filter(function(r){return matches(r.name,q)&&(r.pin||r.total>=2)}).sort(function(a,b){return score(b)-score(a)||b.last-a.last}).slice(0,5);
}
if(typeof module!=='undefined'&&module.exports){module.exports={clean:clean,id:id,bucket:bucket,normalize:normalize,update:update,rank:rank,matches:matches,samePlace:samePlace,merge:merge,migrateFavorites:migrateFavorites};return}
var $=function(id){return document.getElementById(id)},R=root.Rush,enabled=$('driveIntelLearn'),box=$('driveIntelList'),key='rush_drive_intel_places_v2',toggleKey='rush_drive_intel_enabled_v1';
if(!enabled||!box)return;
var rows=[],learning=false,pending=null,confirmed=false;
try{var prior=localStorage.getItem(key);if(prior===null){rows=migrateFavorites(JSON.parse(localStorage.getItem('rush_drive_intel_places_v1')||'[]'),Date.now());localStorage.setItem(key,JSON.stringify(rows));if(localStorage.getItem(key)===JSON.stringify(rows))localStorage.removeItem('rush_drive_intel_places_v1')}else rows=normalize(JSON.parse(prior),Date.now());learning=localStorage.getItem(toggleKey)==='yes'}catch(e){}
enabled.checked=learning;
function status(s){$('driveIntelStatus').textContent=s}
function stopped(){try{return !!(R&&typeof R.voiceIsStopped==='function'&&R.voiceIsStopped())}catch(e){return false}}
function persist(next){
 try{var data=JSON.stringify(next);localStorage.setItem(key,data);if(localStorage.getItem(key)!==data)return false;rows=next;return true}catch(e){return false}
}
function nativePlace(kind){try{return clean(JSON.parse(R.voicePlace(kind)||'null'))}catch(e){return null}}
function suggestions(q){
 var found=[],seen=new Set(),query=String(q||'').trim().toLowerCase();
 function add(p,detail){if(!p||seen.has(id(p))||!matches(p.name,query))return;seen.add(id(p));found.push({lat:p.lat,lon:p.lon,name:p.name,detail:detail,intelligent:true})}
 add(nativePlace('home'),'Casa guardada');add(nativePlace('work'),'Trabajo guardado');
 rank(rows,new Date(),q).forEach(function(r){if(r.pin||learning)add(r,r.pin?'Favorito guardado':'Frecuente · llegadas registradas')});
 return found.slice(0,5);
}
function select(p){
 p=clean(p);if(!p||!stopped()){status('Estaciona con velocidad reciente.');return false}
 if(!root.confirm('¿Calcular ruta hacia '+p.name+'?')||!stopped())return false;
 var nav=root.RushHomeNavigation;if(!nav)return false;
 if(root.rushOpenEmbeddedMap)root.rushOpenEmbeddedMap('');
 nav.choose(p.lat,p.lon,p.name);return true;
}
function render(){
 box.textContent='';
 var list=suggestions('');
 if(!list.length){box.textContent='Sin favoritos o destinos frecuentes.';return}
 list.forEach(function(p){
  var row=document.createElement('div');row.className='tile-buttons';
  var go=document.createElement('button');go.type='button';go.className='actionbtn';go.textContent=p.name+' · '+p.detail;go.onclick=function(){select(p)};row.appendChild(go);
  if(rows.some(function(r){return id(r)===id(p)})){
   var remove=document.createElement('button');remove.type='button';remove.className='actionbtn';remove.textContent='Quitar';remove.onclick=function(){if(stopped()&&root.confirm('¿Quitar este destino del historial inteligente?')&&stopped()){if(persist(update(rows,p,new Date(),'remove'))){render();status('Destino eliminado.')}else status('No se confirmó el guardado.')}};row.appendChild(remove)
  }
  box.appendChild(row);
 });
}
enabled.onchange=function(){
 var value=enabled.checked;
 if(!stopped()){enabled.checked=learning;status('Estaciona con velocidad reciente.');return}
 if(!value&&!root.confirm('¿Desactivar aprendizaje y borrar frecuencias, conservando favoritos?')){enabled.checked=learning;return}
 if(!stopped()){enabled.checked=learning;return}
 try{
  localStorage.setItem(toggleKey,value?'yes':'no');if(localStorage.getItem(toggleKey)!==(value?'yes':'no'))throw Error('write');
  learning=value;pending=null;confirmed=false;
  if(!value&&!persist(rows.filter(function(r){return r.pin}).map(function(r){return {lat:r.lat,lon:r.lon,name:r.name,pin:true,last:0,total:0,counts:Array(8).fill(0)}}))){status('Aprendizaje desactivado; no se confirmó el borrado. Usa Borrar historial.');render();return}
  status(value?'Aprendizaje local activado.':'Aprendizaje desactivado.');render();
 }catch(e){enabled.checked=learning;status('No se confirmó el guardado.')}
};
$('driveIntelPin').onclick=function(){
 var nav=root.RushHomeNavigation,p=nav&&clean(nav.getDestination());
 if(!stopped()){status('Estaciona con velocidad reciente.');return}
 if(!p){status('Selecciona primero un destino en el mapa.');return}
 if(!root.confirm('¿Guardar '+p.name+' como favorito local?')||!stopped())return;
 if(persist(update(rows,p,new Date(),'pin'))){render();status('Favorito guardado.')}else status('No se confirmó el guardado.');
};
$('driveIntelClear').onclick=function(){
 if(!stopped()){status('Estaciona con velocidad reciente.');return}
 if(root.confirm('¿Borrar favoritos e historial de Drive Intelligence? Casa, Trabajo y destinos recientes anteriores no se modifican.')&&stopped()){
  pending=null;confirmed=false;if(persist([])){render();status('Historial inteligente borrado.')}else status('No se confirmó el borrado.')
 }
};
root.RushDriveIntelligence={
 suggestions:suggestions,select:select,merge:merge,
 selected:function(p){pending=learning?clean(p):null;confirmed=false},
 accepted:function(p){var q=clean(p);confirmed=!!(learning&&pending&&q&&samePlace(q,pending));},
 arrived:function(p){var q=clean(p);if(!learning||!confirmed||!pending||!q||!samePlace(q,pending))return;pending=null;confirmed=false;persist(update(rows,q,new Date(),'route'));},
 cancelled:function(){pending=null;confirmed=false}
};
var panel=$('settingsPanel');if(panel&&typeof MutationObserver==='function')new MutationObserver(function(){if(!panel.hidden)render()}).observe(panel,{attributes:true,attributeFilter:['hidden']});
render();
})(typeof window!=='undefined'?window:this);
