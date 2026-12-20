/* Update center: no credentials, native verification and installation. */
(function(){
'use strict';
var $=function(id){return document.getElementById(id)};
var native=window.Rush,badge=$('rushUpdateHomeBadge'),installed=badge?badge.textContent.trim():'';
try{if(native&&typeof native.installedRushVersion==='function'){var actual=String(native.installedRushVersion()||'').replace(/-RushOTA$/,'');if(/^\d+\.\d+\.\d+$/.test(actual))installed=actual}}catch(e){}
if(badge)badge.textContent=installed;
window.rushUpdateState=function(s){
 if(!s)return;
 $('rushUpdateStatus').textContent=String(s.message||'');
 $('rushUpdateAuto').checked=!!s.auto;
 $('rushUpdateAuto').disabled=!s.stable;
 $('rushUpdateProgress').hidden=!s.downloading;
 $('rushUpdateProgress').value=Number(s.progress)||0;
 $('rushUpdateDownload').disabled=!s.canDownload;
 $('rushUpdateInstall').disabled=!s.canInstall;
 if(badge){badge.textContent=installed;badge.title=String(s.message||'');badge.setAttribute('aria-label','Versión instalada '+installed+'. '+badge.title);}
};
$('rushUpdateCheck').onclick=function(){if(native&&native.checkRushUpdate)native.checkRushUpdate()};
$('rushUpdateAuto').onchange=function(){if(native&&native.setRushAutoUpdate)native.setRushAutoUpdate(this.checked)};
$('rushUpdateDownload').onclick=function(){if(native&&native.downloadRushUpdate)native.downloadRushUpdate()};
$('rushUpdateInstall').onclick=function(){if(native&&native.installRushUpdate)native.installRushUpdate()};
})();
