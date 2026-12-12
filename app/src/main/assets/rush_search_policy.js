(function(root){
'use strict';
function norm(v){return String(v||'').normalize('NFD').replace(/[\u0300-\u036f]/g,'').toLowerCase().replace(/[^a-z0-9]+/g,' ').trim()}
function matches(p,q){var hay=norm((p.name||'')+' '+(p.detail||''));return norm(q).split(' ').filter(Boolean).every(function(t){return hay.includes(t)})}
function point(p){return !!(p&&Number.isFinite(p.lat)&&Number.isFinite(p.lon)&&Math.abs(p.lat)<=90&&Math.abs(p.lon)<=180)}
function distance(a,b){if(!point(a)||!point(b))return Infinity;var r=Math.PI/180,x=(b.lat-a.lat)*r,y=(b.lon-a.lon)*r,h=Math.sin(x/2)**2+Math.cos(a.lat*r)*Math.cos(b.lat*r)*Math.sin(y/2)**2;return 12742*Math.asin(Math.sqrt(Math.min(1,Math.max(0,h))))}
function requestedNumber(q){var m=String(q||'').match(/(?:^|\s)(\d{1,6}[a-z]?)(?=\s|,|$)/i);return m?m[1].toLowerCase():''}
function precision(p,q){var n=requestedNumber(q);if(!n)return p.precision==='interpolated'?'Número aproximado':'';
 if(String(p.houseNumber||'').trim().toLowerCase()!==n)return 'Número no confirmado';
 return p.precision==='interpolated'?'Número aproximado':p.precision==='address'?'Número registrado':'Número no confirmado'}
function prioritize(items,q){return (items||[]).slice().sort(function(a,b){function rank(x){var s=precision(x,q);return s==='Número registrado'?0:s==='Número aproximado'?1:s==='Número no confirmado'?2:0}return rank(a)-rank(b)})}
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
var api={norm:norm,matches:matches,distance:distance,allowed:allowed,merge:merge,Cache:Cache,requestedNumber:requestedNumber,precision:precision,prioritize:prioritize};if(typeof module!=='undefined'&&module.exports)module.exports=api;else root.RushSearchPolicy=api;
})(typeof window!=='undefined'?window:this);
