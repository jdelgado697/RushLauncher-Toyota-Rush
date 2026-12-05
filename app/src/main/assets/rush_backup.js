(function(){
'use strict';
var $=function(id){return document.getElementById(id)},R=window.Rush;
if(!$('rushSmartBackup')||!R||!window.RushBackupWeb)return;
function status(v){$('backupStatus').textContent=v}
window.rushBackupStatus=status;
function refresh(){try{status(window.rushBackupEarlyResult&&window.rushBackupEarlyResult.indexOf('no confirmada')>=0?window.rushBackupEarlyResult:R.backupStatus())}catch(e){status('Estado no disponible.')}}
$('backupExport').onclick=function(){
 if(!R.voiceIsStopped()){status('Estaciona y espera una lectura reciente de velocidad.');return}
 try{R.backupExport(JSON.stringify(window.RushBackupWeb.snapshot(localStorage)),$('backupPlaces').checked)}catch(e){status('No se pudo leer la configuración de pantalla.')}
};
$('backupImport').onclick=function(){R.backupImport()};
$('backupApply').onclick=function(){R.backupApply()};
document.addEventListener('visibilitychange',function(){if(!document.hidden)refresh()});
refresh();
})();
