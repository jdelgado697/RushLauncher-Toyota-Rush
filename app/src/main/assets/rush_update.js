/* Update center: no credentials, native verification and installation. */
(function(){
'use strict';
var $=function(id){return document.getElementById(id)};
var native=window.Rush;
window.rushUpdateState=function(s){
 if(!s)return;
 $('rushUpdateStatus').textContent=String(s.message||'');
 $('rushUpdateAuto').checked=!!s.auto;
 $('rushUpdateAuto').disabled=!s.stable;
 $('rushUpdateProgress').hidden=!s.downloading;
 $('rushUpdateProgress').value=Number(s.progress)||0;
 $('rushUpdateDownload').disabled=!s.canDownload;
 $('rushUpdateInstall').disabled=!s.canInstall;
 var badge=$('rushUpdateHomeBadge');if(badge){badge.textContent=s.canInstall?'OTA lista':s.downloading?'OTA '+(Number(s.progress)||0)+'%':s.canDownload?'OTA disponible':'4.20.17';badge.title=String(s.message||'');}
};
$('rushUpdateCheck').onclick=function(){if(native&&native.checkRushUpdate)native.checkRushUpdate()};
$('rushUpdateAuto').onchange=function(){if(native&&native.setRushAutoUpdate)native.setRushAutoUpdate(this.checked)};
$('rushUpdateDownload').onclick=function(){if(native&&native.downloadRushUpdate)native.downloadRushUpdate()};
$('rushUpdateInstall').onclick=function(){if(native&&native.installRushUpdate)native.installRushUpdate()};
})();