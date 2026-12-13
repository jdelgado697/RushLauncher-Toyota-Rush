(function(root){
'use strict';
function signature(p){return p&&typeof p.id==='string'&&/^[0-9A-F]{3,8}$/i.test(p.id)&&Number.isInteger(p.byte)&&p.byte>=0&&p.byte<8&&Number.isInteger(p.mask)&&p.mask>=1&&p.mask<=128&&(p.mask&(p.mask-1))===0&&(p.onBit===0||p.onBit===1)?[p.id.toUpperCase(),p.byte,p.mask,p.onBit,p.pulse===true].join(':'):''}
function conflict(k,profiles){var p=profiles[k];return !!(p&&Object.keys(profiles).some(function(n){var q=profiles[n];return n!==k&&q&&String(p.id).toUpperCase()===String(q.id).toUpperCase()&&p.byte===q.byte&&p.mask===q.mask}))}
function Gate(pulse){this.pulse=pulse;this.reset()}
Gate.prototype.reset=function(){this.last=null;this.pending=null;this.since=null;this.count=0;this.state=null;this.edge=null;this.rises=0;this.riseAt=null;this.lowAt=null};
Gate.prototype.sample=function(v,t){
 if(typeof v!=='boolean'||!Number.isFinite(t))return null;
 if(this.last!==null&&(t<=this.last||t-this.last>2200))this.reset();
 this.last=t;
 if(!this.pulse){
  if(this.pending!==v){this.pending=v;this.since=t;this.count=1;this.state=null}else this.count++;
  if(this.count>=2&&t-this.since>=180)this.state=v;
  return this.state;
 }
 if(v){
  if(this.edge!==true){
   if(this.riseAt!==null&&t-this.riseAt>=250&&t-this.riseAt<=2200&&this.edge===false)this.rises++;
   else this.rises=1;
   this.riseAt=t;
  }
  this.lowAt=null;
 }else if(this.lowAt===null)this.lowAt=t;
 this.edge=v;
 if(this.rises>=2&&this.riseAt!==null&&t-this.riseAt<=1550)this.state=true;
 else if(!v&&this.lowAt!==null&&t-this.lowAt>=700){this.state=false;this.rises=0}
 else if(this.state===true&&this.riseAt!==null&&t-this.riseAt>1550)this.state=null;
 return this.state;
};
var api={Gate:Gate,signature:signature,conflict:conflict};if(typeof module!=='undefined'&&module.exports)module.exports=api;else root.RushLightPolicy=api;
})(typeof window!=='undefined'?window:this);
