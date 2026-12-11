(function(root){
'use strict';
function finite(v){return typeof v==='number'&&Number.isFinite(v)}
function shouldSave(now,last,progress,previous){return [now,last,progress,previous].every(finite)&&now>=last&&now-last>=30000&&progress-previous>=150}
function resumeMatch(point,coords,progress,g){
 if(!point||!finite(point.lat)||!finite(point.lon)||!Array.isArray(coords)||coords.length<2||!g)return null;
 var cum=g.cumulative(coords),end=cum[cum.length-1];if(!finite(end)||end<=0)return null;
 var known=finite(progress)&&progress>=0&&progress<=end;
 var lo=known?Math.max(0,progress-45):0,hi=known?Math.min(end,progress+1600):end;
 var match=g.match(point,coords,cum,lo,hi,-1,null),b=match.best;
 if(!b||b.offset>65)return null;
 // At a crossing or parallel return, never assume the nearest segment is the correct one.
 for(var i=1;i<coords.length;i++){
  if(cum[i]<lo||cum[i-1]>hi||cum[i]-cum[i-1]<.01)continue;
  var q=g.project(point,coords[i-1],coords[i]),along=cum[i-1]+q.fraction*(cum[i]-cum[i-1]);
  if(along>=lo&&along<=hi&&Math.abs(along-b.along)>70&&q.offset<=Math.min(65,b.offset+10))return null;
 }
 return b;
}
var api={shouldSave:shouldSave,resumeMatch:resumeMatch};
if(typeof module!=='undefined'&&module.exports)module.exports=api;else root.RushCoreSession=api;
})(typeof window!=='undefined'?window:this);
