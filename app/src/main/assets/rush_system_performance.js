(function(root){
'use strict';
function finite(n){return typeof n==='number'&&Number.isFinite(n)}
function SystemBudget(){this.last=0;this.bad=0;this.good=0;this.pressure=false;this.reason='';}
SystemBudget.prototype.sample=function(s){
 if(!s||!finite(s.sampleId)||s.sampleId<=this.last)return this.pressure;
 this.last=s.sampleId;
 var ram=finite(s.ramAvailableMiB)&&s.ramAvailableMiB>=0,thermal=finite(s.thermalStatus)&&s.thermalStatus>=0&&s.thermalStatus<=6;
 var low=s.lowMemory===true||ram&&s.ramAvailableMiB<384,hot=thermal&&s.thermalStatus>=3;
 var cpu=finite(s.processCpuPct)&&s.processCpuPct>=0,loaded=cpu&&s.processCpuPct>=125;
 var good=s.lowMemory===false&&ram&&s.ramAvailableMiB>=512&&(!thermal||s.thermalStatus<=1)&&(!cpu||s.processCpuPct<=75);
 if(low||hot||loaded){this.bad++;this.good=0;if(hot||s.lowMemory===true||this.bad>=2){this.pressure=true;this.reason=hot?'Estado térmico elevado':low?'Memoria disponible baja':'CPU del proceso elevada'}}
 else if(good){this.bad=0;this.good++;if(this.good>=3){this.pressure=false;this.reason=''}}
 else{this.bad=0;this.good=0}
 return this.pressure;
};
function thermalLabel(v){return ['Sin limitación','Ligero','Moderado','Severo','Crítico','Emergencia','Apagado térmico'][v]||'Sin lectura'}
function cpuPct(cpu,wall,prevCpu,prevWall){if(![cpu,wall,prevCpu,prevWall].every(finite)||wall<=prevWall||cpu<prevCpu)return null;return 100*(cpu-prevCpu)/(wall-prevWall)}
function cacheBytes(pressure){return (pressure?2:8)*1024*1024}
var api={SystemBudget:SystemBudget,thermalLabel:thermalLabel,cpuPct:cpuPct,cacheBytes:cacheBytes};
if(typeof module!=='undefined'&&module.exports)module.exports=api;else root.RushSystemPerformance=api;
})(typeof window!=='undefined'?window:this);
