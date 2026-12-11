(function(){
'use strict';
var $=function(id){return document.getElementById(id)},R=window.Rush;
if(!$('rushGuardian'))return;
var ids={oil:'Aceite y filtro de aceite',filters:'Filtros de aire / cabina',tires:'Neumáticos / rotación',inspection:'Revisión técnica'};
var rows=$('guardianServiceRows'),fields={},latest=null,applied='',pending=false,lastHistory=null;
Object.keys(ids).forEach(function(id){
 var box=document.createElement('div');box.className='set-line';
 var title=document.createElement('h3');title.textContent=ids[id];box.appendChild(title);
 var out=document.createElement('p');out.className='muted';out.textContent='Sin configurar';box.appendChild(out);
 fields[id]={status:out};
 [['lastKm','Última mantención (km)','number',0,1500000],['intervalKm','Intervalo (km)','number',1,200000],['lastDate','Fecha última mantención','date'],['intervalDays','Intervalo (días)','number',1,3650]].forEach(function(f){
  var label=document.createElement('label');label.className='muted';label.textContent=f[1]+' ';
  var input=document.createElement('input');input.type=f[2];input.className='nameinput';if(f[2]==='number'){input.min=f[3];input.max=f[4];input.step='1';}
  label.appendChild(input);box.appendChild(label);fields[id][f[0]]=input;
 });
 rows.appendChild(box);
});
function num(id){var v=$(id).value;return v===''?null:Number(v)}
function setForm(c){
 if(!c)return;
 $('guardianTemp').value=c.tempWarn;$('guardianLow').value=c.lowVolt;$('guardianHigh').value=c.highVolt;
 $('guardianBeep').checked=!!c.beep;$('guardianMileage').value=c.mileage==null?'':c.mileage;
 Object.keys(ids).forEach(function(id){var item=c.services&&c.services[id]||{};['lastKm','intervalKm','lastDate','intervalDays'].forEach(function(k){fields[id][k].value=item[k]==null?'':item[k]})});
}
function date(at){return Number(at)>0?new Date(Number(at)).toLocaleString('es-CL'):'Sin fecha'}
function value(v,unit){return typeof v==='number'&&Number.isFinite(v)?v.toFixed(1)+' '+unit:'Sin lectura'}
window.rushGuardianState=function(s){
 latest=s;if(!s)return;
 var alerts=Array.isArray(s.alerts)?s.alerts:[];
 $('guardianHomeStatus').textContent=alerts.length?'Guardian · '+alerts.length+' aviso(s)':s.fresh?'Guardian · monitor activo':'Guardian · sin datos';
 $('guardianHomeStatus').style.color=alerts.length?'#d97706':'var(--sub)';
 $('guardianLive').textContent='Refrigerante: '+value(s.temperature,'°C')+' · Voltaje ELM: '+value(s.voltage,'V')+' · RPM: '+value(s.rpm,'rpm');
 $('guardianAlerts').textContent=alerts.length?alerts.join(' · '):s.fresh?'Sin avisos activos en las lecturas disponibles.':'Sin datos recientes; no permite descartar fallas.';
 $('guardianMil').textContent='MIL: '+(s.mil===true?'ENCENDIDO':s.mil===false?'Apagado':'Sin lectura')+' · Códigos informados: '+(s.milCount==null?'—':s.milCount);
 var scan=s.scan||{};$('guardianScan').textContent=scan.at?'Último escaneo '+date(scan.at)+' · Confirmados/Pendientes/Permanentes: '+['confirmed','pending','permanent'].map(function(k){return scan[k]==null?'?':scan[k]}).join('/'):'Último escaneo: no disponible';
 $('guardianOdo').textContent='Odómetro ECU: '+value(s.ecuOdometer,'km');$('guardianUseOdo').disabled=typeof s.ecuOdometer!=='number';
 var configKey=JSON.stringify(s.config||{});
 if(configKey!==applied){applied=configKey;setForm(s.config);}
 $('guardianSaveStatus').textContent=s.status||'';
 Object.keys(ids).forEach(function(id){var item=s.services&&s.services[id]||{};fields[id].status.textContent=(item.state||'Sin configurar')+(typeof item.km==='number'?' · '+Math.round(item.km)+' km restantes':'')+(typeof item.days==='number'?' · '+item.days+' días restantes':'')});
 var hist=$('guardianHistory'),events=Array.isArray(s.history)?s.history.slice(0,10):[],signature=JSON.stringify(events);
 if(signature!==lastHistory){lastHistory=signature;hist.textContent='';if(!events.length)hist.textContent='Sin avisos registrados.';events.forEach(function(e){var p=document.createElement('p');p.textContent=date(e.at)+' · '+e.text;hist.appendChild(p)});}
};
$('guardianUseOdo').onclick=function(){if(latest&&typeof latest.ecuOdometer==='number')$('guardianMileage').value=Math.floor(latest.ecuOdometer)};
$('guardianSave').onclick=function(){
 if(!R||typeof R.guardianSave!=='function')return;
 var c={tempWarn:num('guardianTemp'),lowVolt:num('guardianLow'),highVolt:num('guardianHigh'),beep:$('guardianBeep').checked,mileage:num('guardianMileage'),services:{}};
 Object.keys(ids).forEach(function(id){var item={};['lastKm','intervalKm','lastDate','intervalDays'].forEach(function(k){var v=fields[id][k].value;if(v!=='')item[k]=k==='lastDate'?v:Number(v)});c.services[id]=item});
 R.guardianSave(JSON.stringify(c));
};
$('guardianScanOpen').onclick=function(){$('settingsPanel').hidden=true;var b=$('rushDiagOpenFromDashboard');if(b)b.click()};
if(R&&typeof R.guardianRefresh==='function')R.guardianRefresh();
})();