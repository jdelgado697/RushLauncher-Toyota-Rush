(function(root){
'use strict';
function mode(v){return ['auto','fluid','economy'].indexOf(v)>=0?v:'auto'}
function Policy(value){this.mode=mode(value);this.low=0;this.good=0;this.pressure=false}
Policy.prototype.setMode=function(v){this.mode=mode(v);return this.effective()};
Policy.prototype.sample=function(low){
 if(typeof low!=='boolean')return this.effective();
 if(low){this.good=0;this.low=Math.min(2,this.low+1);if(this.low>=2)this.pressure=true}
 else{this.low=0;this.good=Math.min(3,this.good+1);if(this.good>=3)this.pressure=false}
 return this.effective();
};
Policy.prototype.effective=function(){return this.mode==='economy'||(this.mode==='auto'&&this.pressure)?'economy':'fluid'};
Policy.prototype.frameMs=function(){return this.effective()==='economy'?100:50};
if(typeof module!=='undefined'&&module.exports){module.exports={Policy:Policy,mode:mode};return}
var key='rush_performance_v1',saved='auto';try{saved=root.localStorage.getItem(key)}catch(e){}
var policy=new Policy(saved),systemBudget=new root.RushSystemPerformance.SystemBudget();
function apply(previous){
 var active=policy.effective();
 document.documentElement.classList.toggle('rush-perf-economy',active==='economy');
 if(previous!==active&&root.RushHomeMap)root.RushHomeMap.refresh();
 return active;
}
root.RushPerformance={
 getMode:function(){return policy.mode},
 effective:function(){return policy.effective()},
 frameMs:function(){return policy.frameMs()},
 setMode:function(v){var old=policy.effective();policy.setMode(v);try{root.localStorage.setItem(key,policy.mode)}catch(e){}return apply(old)},
 sample:function(low){var old=policy.effective();policy.sample(low);return apply(old)},
 sampleDevice:function(d){var old=policy.effective();policy.pressure=systemBudget.sample(d);return apply(old)},
 systemStatus:function(){return {pressure:systemBudget.pressure,reason:systemBudget.reason,sampleId:systemBudget.last}}
};
apply(null);
})(typeof window!=='undefined'?window:this);
