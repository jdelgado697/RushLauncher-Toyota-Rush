(function(){
'use strict';
var R=window.Rush,mode=document.getElementById('rushOfflineMode'),status=document.getElementById('rushOfflineEngineStatus');
if(!mode||!status||!R||typeof R.offlineRouteMode!=='function')return;
function check(){
 try{mode.value=String(R.offlineRouteMode());var installed=R.offlineRouterInstalled();
 status.textContent=(installed?'BRouter instalado. Segmentos y perfil aún no verificados.':'BRouter no instalado. Descárgalo desde su fuente oficial.')+' · '+(mode.value==='0'?'Motor local deshabilitado.':mode.value==='1'?'Respaldo local habilitado.':'Cálculo exclusivamente local.');
 }catch(e){status.textContent='No se pudo consultar el motor local.'}
}
mode.onchange=function(){
 if(!R.voiceIsStopped()){check();status.textContent='Estaciona y espera velocidad reciente para cambiar proveedor.';return;}
 if(mode.value!=='0'&&!R.offlineRouterInstalled()){check();status.textContent='Instala primero BRouter oficial y descarga las regiones.';return;}
 R.offlineRouteModeSet(Number(mode.value));setTimeout(check,500);
};
document.getElementById('rushOfflineOpen').onclick=function(){R.offlineRouterOpen()};
document.getElementById('rushOfflineCheck').onclick=check;
document.addEventListener('visibilitychange',function(){if(!document.hidden)check()});
check();
})();
