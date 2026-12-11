(function(root){
'use strict';
function finite(v){return typeof v==='number'&&Number.isFinite(v)}
function ready(el){return !!(el&&el.dataset&&el.dataset.ready==='yes'&&el.naturalWidth>=256&&el.naturalHeight>=256)}
function visible(el){return ready(el)&&el.style&&el.style.visibility!=='hidden'}
function keepRetained(at,now,needed){return finite(at)&&finite(now)&&now>=at&&now-at<=(needed?120000:30000)}
function parentKey(key){var a=String(key).split('/').map(Number);if(a.length!==3||!a.every(Number.isInteger)||a[0]<=3||a[0]>19||a[1]<0||a[2]<0||a[1]>=2**a[0]||a[2]>=2**a[0])return null;return (a[0]-1)+'/'+Math.floor(a[1]/2)+'/'+Math.floor(a[2]/2)}
function coverage(active,retained,parents){var exact=new Set();(retained||[]).forEach(function(el){if(visible(el))exact.add(el.dataset.xyz)});var covered=0,backup=0;Object.keys(active||{}).forEach(function(key){if(ready(active[key]))covered++;else if(exact.has(key)||visible((parents||{})[parentKey(key)])){covered++;backup++}});return {covered:covered,backup:backup,total:Object.keys(active||{}).length}}
function recoverable(el,now){if(!el||ready(el)||!finite(now))return false;var d=el.dataset||{},retry=Number(d.retryAt),load=Number(d.loadAt);if(finite(retry)&&retry>0)return now>=retry;if(finite(load)&&load>0)return now>=load&&now-load>=12000;return d.ready==='no'}
var api={ready:ready,keepRetained:keepRetained,parentKey:parentKey,coverage:coverage,recoverable:recoverable};
if(typeof module!=='undefined'&&module.exports)module.exports=api;else root.RushMapsPro=api;
})(typeof window!=='undefined'?window:this);
