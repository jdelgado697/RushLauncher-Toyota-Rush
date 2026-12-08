(function(root){
'use strict';
var bounds=[16,33,50,100,250,500,1000,2000,5000,10000,30000,120000];
function Histogram(){this.n=0;this.sum=0;this.max=0;this.bins=bounds.map(function(){return 0});this.overflow=0}
Histogram.prototype.add=function(v){if(typeof v!=='number'||!Number.isFinite(v)||v<0||v>600000)return;this.n++;this.sum+=v;this.max=Math.max(this.max,v);var i=bounds.findIndex(function(b){return v<=b});if(i<0)this.overflow++;else this.bins[i]++};
Histogram.prototype.p95=function(){if(!this.n)return -1;var count=0,goal=Math.ceil(this.n*.95);for(var i=0;i<bounds.length;i++){count+=this.bins[i];if(count>=goal)return Math.min(bounds[i],Math.ceil(this.max))}return Math.ceil(this.max)};
Histogram.prototype.export=function(prefix,out){out[prefix+'N']=this.n;out[prefix+'MeanMs']=this.n?Math.round(this.sum/this.n):-1;out[prefix+'P95UpperMs']=this.p95();out[prefix+'MaxMs']=this.n?Math.ceil(this.max):-1};
function Session(){this.reset()}
Session.prototype.reset=function(){this.queue=new Histogram();this.render=new Histogram();this.gpsInterval=new Histogram();this.androidAge=new Histogram();this.nmeaInterval=new Histogram();this.routeTime=new Histogram();this.full=0;this.visual=0;this.stalls=0;this.renderErrors=0;this.tileErrors=0;this.invalidTiles=0;this.tileRetries=0;this.localTiles=0;this.onlineTiles=0;this.coverageSamples=0;this.partialSamples=0;this.emptySamples=0;this.lastReady=-1;this.lastTotal=-1;this.gpsAccepted=0;this.gpsRejected=0;this.precisionBase=null;this.gpsFixes=0;this.gpsGaps=0;this.lastGps=null;this.lastSource=null;this.routeRequests=0;this.reroutes=0;this.routeSuccess=0;this.routeFailed=0;this.routeRejected=0;this.routeStale=0;this.routeTimeout=0;this.routeCancelled=0;this.pending=null;this.started=0};
Session.prototype.frame=function(wait,work,kind){if(kind!=='full'&&kind!=='visual'&&kind!=='error')return;this.queue.add(wait);if(wait>=500)this.stalls++;if(kind==='error'){this.renderErrors++;return}if(kind==='full'){this.full++;this.render.add(work)}else this.visual++};
Session.prototype.tile=function(kind){if(['tileErrors','invalidTiles','tileRetries','localTiles','onlineTiles'].includes(kind))this[kind]++};
Session.prototype.coverage=function(ready,total){if(!Number.isInteger(ready)||!Number.isInteger(total)||total<=0||ready<0||ready>total)return;this.lastReady=ready;this.lastTotal=total;this.coverageSamples++;if(ready<total)this.partialSamples++;if(ready===0)this.emptySamples++};
Session.prototype.gps=function(now,source,age,accepted,rejected){
 if(!Number.isFinite(now)||!['GPS','Red','iPhone NMEA'].includes(source))return;
 this.gpsFixes++;if(this.lastGps!==null&&source===this.lastSource&&now>this.lastGps){var gap=now-this.lastGps;if(gap>10000)this.gpsGaps++;else {this.gpsInterval.add(gap);if(source==='iPhone NMEA')this.nmeaInterval.add(gap)}}
 this.lastGps=now;this.lastSource=source;if(source!=='iPhone NMEA')this.androidAge.add(age);
 if(Number.isInteger(accepted)&&accepted>=0&&Number.isInteger(rejected)&&rejected>=0){if(!this.precisionBase||accepted<this.precisionBase.a||rejected<this.precisionBase.r)this.precisionBase={a:accepted,r:rejected};this.gpsAccepted=accepted-this.precisionBase.a;this.gpsRejected=rejected-this.precisionBase.r}
};
Session.prototype.pauseGps=function(){this.lastGps=null;this.lastSource=null};
Session.prototype.begin=function(id,now,reroute){if(this.pending)this.finish(this.pending.id,now,'cancelled');this.pending={id:id,at:now};this.routeRequests++;if(reroute)this.reroutes++};
Session.prototype.finish=function(id,now,outcome){if(!this.pending||this.pending.id!==id)return;var field={success:'routeSuccess',failed:'routeFailed',rejected:'routeRejected',stale:'routeStale',timeout:'routeTimeout',cancelled:'routeCancelled'}[outcome];if(!field)return;this[field]++;if(outcome!=='cancelled')this.routeTime.add(now-this.pending.at);this.pending=null};
Session.prototype.snapshot=function(){var out={};['full','visual','stalls','renderErrors','tileErrors','invalidTiles','tileRetries','localTiles','onlineTiles','coverageSamples','partialSamples','emptySamples','lastReady','lastTotal','gpsAccepted','gpsRejected','gpsFixes','gpsGaps','routeRequests','reroutes','routeSuccess','routeFailed','routeRejected','routeStale','routeTimeout','routeCancelled'].forEach(k=>out[k]=this[k]);[['queue','queue'],['render','render'],['gpsInterval','gpsInterval'],['androidAge','androidAge'],['nmeaInterval','nmeaInterval'],['routeTime','routeTime']].forEach(pair=>this[pair[0]].export(pair[1],out));return out};
if(typeof module!=='undefined'&&module.exports){module.exports={Session:Session,Histogram:Histogram};return}
var session=new Session(),$=function(id){return document.getElementById(id)},panel=$('rushNavDiagnostic'),start=performance.now();
function now(){return performance.now()}
function write(id,v){var el=$(id);if(el&&el.textContent!==v)el.textContent=v}
function visible(){return !document.hidden}
function snapshot(){var o=session.snapshot();o.sessionSeconds=Math.max(0,Math.round((now()-start)/1000));return o}
function ms(v){return v<0?'—':v+' ms'}
function refresh(){
 if(!visible())return;
 var map=root.RushHomeMap,stats=map&&map.recoveryStats?map.recoveryStats():null;
 if(stats&&stats.visible)session.coverage(stats.ready,stats.total);
 if(!panel||!panel.getClientRects().length)return;
 var s=snapshot();
 write('rushNavDiagRender','Cuadros ligeros '+s.visual+' · completos '+s.full+' · JS promedio '+ms(s.renderMeanMs)+' · P95 estimado ≤ '+ms(s.renderP95UpperMs)+' · esperas ≥500 ms: '+s.stalls);
 write('rushNavDiagGps','GPS recibidos '+s.gpsFixes+' · intervalo '+ms(s.gpsIntervalMeanMs)+' · antigüedad Android '+ms(s.androidAgeMeanMs)+' · intervalo iPhone '+ms(s.nmeaIntervalMeanMs)+' · huecos >10 s: '+s.gpsGaps);
 write('rushNavDiagRoute','Rutas '+s.routeRequests+' · recálculos '+s.reroutes+' · correctas '+s.routeSuccess+' · fallos '+s.routeFailed+' · rechazadas '+s.routeRejected+' · GPS antiguo '+s.routeStale+' · tiempo agotado '+s.routeTimeout+' · media '+ms(s.routeTimeMeanMs));
 write('rushNavDiagTiles','Teselas '+s.lastReady+'/'+s.lastTotal+' · cargas locales '+s.localTiles+' · online '+s.onlineTiles+' · errores '+s.tileErrors+' · inválidas '+s.invalidTiles+' · reintentos '+s.tileRetries+' · muestras parciales '+s.partialSamples+'/'+s.coverageSamples);
}
root.RushNavDiagnostic={frame:function(wait,work,kind){if(visible())session.frame(wait,work,kind)},tile:function(kind){if(visible())session.tile(kind)},begin:function(id,reroute){session.begin(id,now(),reroute)},finish:function(id,outcome){session.finish(id,now(),outcome)},snapshot:snapshot};
root.rushNavDiagnosticGps=function(source,age,accepted,rejected){if(visible())session.gps(now(),source,age,accepted,rejected)};
document.addEventListener('visibilitychange',function(){session.pauseGps()});
if($('rushNavDiagExport'))$('rushNavDiagExport').onclick=function(){if(root.Rush&&root.Rush.voiceIsStopped&&root.Rush.voiceIsStopped()&&root.Rush.exportNavigationDiagnostic)root.Rush.exportNavigationDiagnostic(JSON.stringify(snapshot()));else write('rushNavDiagStatus','Estaciona con una lectura reciente de velocidad para exportar.')};
if($('rushNavDiagReset'))$('rushNavDiagReset').onclick=function(){if(root.Rush&&root.Rush.voiceIsStopped&&root.Rush.voiceIsStopped()){session.reset();start=now();refresh();write('rushNavDiagStatus','Contadores de sesión reiniciados.')}};
setInterval(refresh,5000);
})(typeof window!=='undefined'?window:this);
