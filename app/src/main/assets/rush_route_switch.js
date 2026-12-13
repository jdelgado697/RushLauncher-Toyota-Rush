(function(root){
'use strict';
function endpointMatches(geometry,target,maxMeters){
 if(!Array.isArray(geometry)||geometry.length<2||!target||!Number.isFinite(target.lat)||!Number.isFinite(target.lon)||!Number.isFinite(maxMeters)||maxMeters<=0)return false;
 var p=geometry[geometry.length-1];if(!Array.isArray(p)||!Number.isFinite(p[0])||!Number.isFinite(p[1]))return false;
 return Math.hypot((p[0]-target.lon)*111320*Math.cos(target.lat*Math.PI/180),(p[1]-target.lat)*111320)<=maxMeters;
}
var api={endpointMatches:endpointMatches};if(typeof module!=='undefined'&&module.exports)module.exports=api;else root.RushRouteSwitch=api;
})(typeof window!=='undefined'?window:this);
