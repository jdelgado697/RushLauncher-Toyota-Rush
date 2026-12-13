(function(root){
'use strict';
function valid(p){return !!(p&&Number.isFinite(p.lat)&&Math.abs(p.lat)<=90&&Number.isFinite(p.lon)&&Math.abs(p.lon)<=180&&typeof p.name==='string'&&p.name.trim().length)}
function near(a,b){return valid(a)&&valid(b)&&Math.hypot((a.lon-b.lon)*111320*Math.cos(a.lat*Math.PI/180),(a.lat-b.lat)*111320)<=25}
function Queue(){this.rows=[];this.seq=0}
Queue.prototype.add=function(p,current){
 if(!valid(p)||this.rows.length>=5||near(p,current)||this.rows.some(x=>near(x,p)))return null;
 var row={id:++this.seq,lat:p.lat,lon:p.lon,name:p.name.trim().slice(0,100)};
 this.rows.push(row);return row;
};
Queue.prototype.peek=function(){return this.rows[0]||null};
Queue.prototype.accept=function(id){if(!this.peek()||this.peek().id!==id)return false;this.rows.shift();return true};
Queue.prototype.clear=function(){this.rows=[]};
Queue.prototype.count=function(){return this.rows.length};
function ready(stopped,fresh,matched,offset,remaining,distance,busy){return stopped===true&&fresh===true&&matched===true&&Number.isFinite(offset)&&offset>=0&&offset<=35&&Number.isFinite(remaining)&&remaining>=0&&remaining<100&&Number.isFinite(distance)&&distance>=0&&distance<35&&!busy}
var api={Queue:Queue,ready:ready};if(typeof module!=='undefined'&&module.exports)module.exports=api;else root.RushStopQueue=api;
})(typeof window!=='undefined'?window:this);
