(function(root){
'use strict';
function norm(v){return String(v||'').normalize('NFD').replace(/[\u0300-\u036f]/g,'').toLowerCase().replace(/[^a-z0-9]+/g,' ').trim()}
function matches(p,q){var hay=norm((p.name||'')+' '+(p.detail||''));return norm(q).split(' ').filter(Boolean).every(function(t){return hay.includes(t)})}
function point(p){return !!(p&&Number.isFinite(p.lat)&&Number.isFinite(p.lon)&&Math.abs(p.lat)<=90&&Math.abs(p.lon)<=180)}
function distance(a,b){if(!point(a)||!point(b))return Infinity;var r=Math.PI/180,x=(b.lat-a.lat)*r,y=(b.lon-a.lon)*r,h=Math.sin(x/2)**2+Math.cos(a.lat*r)*Math.cos(b.lat*r)*Math.sin(y/2)**2;return 12742*Math.asin(Math.sqrt(Math.min(1,Math.max(0,h))))}
function parts(q){q=String(q||'').trim();var re=/(?:^|\s)(\d{1,6}[a-z]?)(?=\s|,|$)/ig,m,last=null;while((m=re.exec(q))!==null){var at=m.index+m[0].length-m[1].length,before=norm(q.slice(0,at)),after=norm(q.slice(at+m[1].length));if(!before||/(?:^| )(?:ruta|carretera|calle|avenida|pasaje|pje)$/.test(before)||/^de (?:enero|febrero|marzo|abril|mayo|junio|julio|agosto|septiembre|setiembre|octubre|noviembre|diciembre)(?: .*|$)/.test(after))continue;last=m;}if(!last)return {number:'',street:'',locality:''};var start=last.index+last[0].length-last[1].length;return {number:last[1].toLowerCase(),street:q.slice(0,start),locality:q.slice(start+last[1].length)}}
function requestedNumber(q){return parts(q).number}
function words(s,street){return norm(String(s||'').replace(/\bav\.?\b/gi,'avenida')).split(' ').filter(w=>w&&!['de','del','la','las','el','los','en','chile','comuna'].includes(w)&&(!street||!['calle','avenida','pasaje','pje','av','camino'].includes(w)))}
function covers(a,b){return a.length>0&&a.every(w=>b.includes(w))}
function typo(a,b){if(a===b)return true;if(Math.min(a.length,b.length)<5||Math.abs(a.length-b.length)>1)return false;if(a.length===b.length){var d=[];for(var i=0;i<a.length;i++)if(a[i]!==b[i])d.push(i);return d.length===1||d.length===2&&d[1]===d[0]+1&&a[d[0]]===b[d[1]]&&a[d[1]]===b[d[0]]}var x=a.length>b.length?a:b,y=a.length>b.length?b:a;for(var j=0;j<x.length;j++)if(x.slice(0,j)+x.slice(j+1)===y)return true;return false}
function fuzzyCovers(a,b){return a.length>0&&a.every(w=>b.some(v=>typo(w,v)))}
function isStreet(p){return !!(p&&(p.precision==='street'||/tramo aproximado$/.test(norm(p.name))))}
function destinationName(p){var name=String(p.name||'Destino').slice(0,100);if(p.precision==='area')return /punto aproximado$/.test(norm(name))?name:name.slice(0,75)+' · punto aproximado';if(!isStreet(p)||/tramo aproximado$/.test(norm(name)))return name;return name.slice(0,75)+' · tramo aproximado'}
function rank(p,q){
 var part=parts(q);
 if(isStreet(p))return covers(words(part.number?part.street:q,true),words((p.street||p.name||"")+" "+(p.detail||""),true))?2:3;
 if(part.number){var want=words(part.street,true),actual=words(p.street,true),place=words(part.locality,false),provided=words(p.locality,false),n=String(p.houseNumber||'').trim().toLowerCase()===part.number,s=covers(want,actual)&&covers(actual,want),l=!place.length||covers(place,provided);
  if(n&&s&&l){if(p.precision==='address')return 0;if(p.precision==='interpolated')return 1}
  if(n&&fuzzyCovers(want,actual)&&fuzzyCovers(actual,want)&&(!place.length||fuzzyCovers(place,provided)))return 2;
  return 3
 }
 var wanted=words(q,false),names=words(p.name,false),all=words((p.name||'')+' '+(p.locality||''),false),shared=wanted.some(w=>names.includes(w));
 if(!wanted.length)return 0;
 if(shared&&covers(wanted,all))return 0;
 if(fuzzyCovers(wanted,all)||shared&&covers(wanted,words((p.name||'')+' '+(p.detail||'')+' '+(p.locality||''),false)))return 2;
 return 3
}
function precision(p,q){
 var n=requestedNumber(q),r=rank(p,q);
 if(isStreet(p))return 'Calle aproximada · sin número confirmado';
 if(p.precision==='area')return 'Punto aproximado del área · entrada no confirmada';
 if(!String(q||'').trim())return '';
 if(n){if(r===0)return 'Dirección registrada';if(r===1)return 'Número aproximado';if(String(p.houseNumber||'').trim().toLowerCase()!==n)return 'Número no confirmado';return 'Calle o comuna no confirmada'}
 return r===0?'':r===2?'Coincidencia aproximada':'Nombre o zona no confirmados';
}
function prioritize(items,q){return (items||[]).slice().sort((a,b)=>rank(a,q)-rank(b,q))}
function rankedMerge(local,remote,origin,q){
 var all=(local||[]).concat(remote||[]).filter(point);
 all.sort((a,b)=>rank(a,q)-rank(b,q)||(point(origin)?distance(origin,a)-distance(origin,b):0));
 var out=[];for(var i=0;i<all.length&&out.length<5;i++){var p=all[i];if(typeof p.name!=='string')continue;
 if(!out.some(x=>distance(x,p)<.025&&norm(x.name)===norm(p.name)))out.push(p)}
 return out;
}
function allowed(stopped,passenger,native){return !!(native&&(stopped||passenger))}
function merge(local,remote,origin){
 var out=[];function add(p){if(point(p)&&typeof p.name==='string'&&!out.some(function(x){return distance(x,p)<.025&&norm(x.name)===norm(p.name)}))out.push(p)}
 (local||[]).forEach(add);
 // Retain provider text relevance; proximity resolves ordering within each
 // group of three results rather than promoting unrelated distant matches.
 var list=(remote||[]).filter(point);for(var i=0;i<list.length;i+=3){var group=list.slice(i,i+3);if(point(origin))group.sort(function(a,b){return distance(origin,a)-distance(origin,b)});group.forEach(add)}
 return out.slice(0,5);
}
function Cache(){this.rows=[];this.request=null}
Cache.prototype.valid=function(row,origin,now,online){return Number.isFinite(now)&&now>=row.at&&now-row.at<=120000&&row.online===online&&((!point(row.origin)&&!point(origin))||distance(row.origin,origin)<=2)};
Cache.prototype.put=function(q,origin,now,online,items){var key=norm(q);if(!key||!Array.isArray(items)||!items.length)return;this.rows=this.rows.filter(function(r){return r.key!==key});this.rows.unshift({key:key,origin:point(origin)?{lat:origin.lat,lon:origin.lon}:null,at:now,online:online,items:items.slice(0,10)});this.rows=this.rows.slice(0,24)};
Cache.prototype.get=function(q,origin,now,online){var row=this.rows.find(r=>r.key===norm(q)&&this.valid(r,origin,now,online));return row?row.items:null};
Cache.prototype.prefix=function(q,origin,now,online){var key=norm(q);if(key.length<3)return null;var row=this.rows.find(r=>r.key.length>=3&&key.startsWith(r.key)&&this.valid(r,origin,now,online));return row?row.items.filter(p=>matches(p,q)):null};
// WebView timers are Window methods. Calling them as Watchdog methods can
// throw Illegal invocation and prevent the native query from ever starting.
function Watchdog(set,clear){this.set=set||function(fn,ms){return setTimeout(fn,ms)};this.clear=clear||function(id){clearTimeout(id)};this.timer=null;this.id=null}
function towns(rows,q,origin){
 var wanted=norm(q).split(' ').filter(w=>w&&w!=='chile'&&w!=='comuna');
 if(!wanted.length||norm(q).length<3||!Array.isArray(rows))return [];
 var full=wanted.join(' '),found=[];
 for(var i=0;i<rows.length;i++){
  var r=rows[i];if(!r||typeof r[0]!=='string'||typeof r[4]!=='string')continue;
  var name=r[4],words=name.split(' ');
  var rank=name===full?0:name.startsWith(full)?1:wanted.every(w=>words.some(v=>v===w||(w.length>=3&&v.startsWith(w))))?2:-1;
  if(rank<0)continue;
  var p={name:r[0],lat:r[1],lon:r[2],detail:'Centro cartográfico de población · Chile',precision:'place',source:'OSM local',locality:r[0]};
  if(point(p))found.push({p:p,rank:rank,kind:r[3]||0,d:point(origin)?distance(origin,p):0});
 }
 found.sort((a,b)=>a.rank-b.rank||a.kind-b.kind||a.d-b.d);
 var out=[];for(var j=0;j<found.length&&out.length<5;j++){var p=found[j].p;if(!out.some(x=>norm(x.name)===norm(p.name)&&distance(x,p)<1))out.push(p)}
 return out;
}
Watchdog.prototype.cancel=function(){var timer=this.timer;this.timer=null;this.id=null;if(timer!==null)this.clear(timer)};
Watchdog.prototype.start=function(id,timeout,expired){this.cancel();this.id=id;var self=this;this.timer=this.set(function(){if(self.id!==id)return;self.cancel();expired(id)},timeout)};
Watchdog.prototype.accept=function(id,partial){if(this.id!==id)return false;if(!partial)this.cancel();return true};
var api={isStreet:isStreet,destinationName:destinationName,Watchdog:Watchdog,towns:towns,norm:norm,matches:matches,distance:distance,allowed:allowed,merge:merge,Cache:Cache,requestedNumber:requestedNumber,precision:precision,prioritize:prioritize,rank:rank,rankedMerge:rankedMerge,typo:typo};if(typeof module!=='undefined'&&module.exports)module.exports=api;else root.RushSearchPolicy=api;
})(typeof window!=='undefined'?window:this);
