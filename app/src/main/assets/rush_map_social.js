(function(root){
'use strict';
// Original glyphs, keyed only by the incident categories accepted by Rush's
// provider normalizer. No Waze assets, no simulated locations.
var icons={
 JAM:{color:'#d93939',paths:['M-9 -5h18 M-9 0h18 M-9 5h18','M-5 -7v4 M4 -2v4 M-2 3v4']},
 ROAD_WORK:{color:'#d97706',paths:['M-8 7h16 M-5 7l5-15 5 15','M-3 1h6 M-4 4h8']},
 ROAD_CLOSURE:{color:'#c42c46',paths:['M-9 -4h18v8H-9z','M-6 -4l4 8 M0 -4l4 8 M-6 4v5 M6 4v5']},
 OTHER:{color:'#8057b6',paths:['M0 -9L9 7H-9Z','M0 -3v5 M0 4v1']}
};
function icon(k){return Object.prototype.hasOwnProperty.call(icons,k)?icons[k]:null}
function fresh(at,now){return Number.isFinite(at)&&at>0&&Number.isFinite(now)&&now>=at&&now-at<=360000}
function eventPoint(e,geometry,at,now){
 if(!e||!icon(e.category)||!fresh(at,now)||!Array.isArray(geometry)||!Number.isInteger(e.start)||!Number.isInteger(e.end)||e.start<0||e.end<=e.start||e.end>=geometry.length)return null;
 // If already in a section, do not pin its start behind the vehicle. The
 // textual incident remains visible; no invented position within the section.
 if(e.inside)return null;
 var p=geometry[e.start];if(!Array.isArray(p)||!Number.isFinite(p[0])||!Number.isFinite(p[1])||Math.abs(p[0])>180||Math.abs(p[1])>90)return null;
 return {lat:p[1],lon:p[0],category:e.category,at:at};
}
var api={icon:icon,fresh:fresh,eventPoint:eventPoint};if(typeof module!=='undefined'&&module.exports)module.exports=api;else root.RushMapSocial=api;
})(typeof window!=='undefined'?window:this);
