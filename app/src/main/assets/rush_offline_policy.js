(function(root){
'use strict';
function Network(){this.online=null;this.candidate=null;this.since=0}
Network.prototype.sample=function(value,now){
 value=!!value;if(this.online===null){this.online=value;return value}
 if(value===this.online){this.candidate=null;return this.online}
 if(this.candidate!==value){this.candidate=value;this.since=now}
 if(now-this.since>=(value?8000:2000)){this.online=value;this.candidate=null}
 return this.online;
};
// Backoff key uses settled network state, so a momentary 4G flap cannot reset it.
function RetryNetwork(){this.network=new Network()}
RetryNetwork.prototype.key=function(online,now,mode,local){return (this.network.sample(online,now)?'online':'offline')+':'+mode+':'+!!local};
function checkpointValid(now,created,updated){return [now,created,updated].every(Number.isFinite)&&created>=0&&created<=updated&&updated<=now&&now-created<=86400000}
function Retry(){this.reset()}
Retry.prototype.reset=function(){this.failures=0;this.until=0;this.key=null}
Retry.prototype.ready=function(key,now){if(this.key!==key){this.reset();this.key=key}return now>=this.until}
Retry.prototype.fail=function(now){this.failures=Math.min(5,this.failures+1);this.until=now+Math.min(120000,10000*Math.pow(2,this.failures-1));return this.until}
function tileValid(w,h){return Number.isFinite(w)&&Number.isFinite(h)&&w>=256&&h>=256}
function tileDelay(attempt){return Math.min(120000,15000*Math.pow(2,Math.max(0,Math.min(3,attempt-1))))}
var api={Network:Network,RetryNetwork:RetryNetwork,checkpointValid:checkpointValid,Retry:Retry,tileValid:tileValid,tileDelay:tileDelay};
if(typeof module!=='undefined'&&module.exports)module.exports=api;else root.RushOfflinePolicy=api;
})(typeof window!=='undefined'?window:this);
