/* Original local GLB, lightweight WebGL 1 renderer. No network or external libraries. */
(function(root){
'use strict';
var MAX=500000, TAU=Math.PI*2;
function parse(bytes){
 var d=new DataView(bytes.buffer,bytes.byteOffset,bytes.byteLength),n=bytes.byteLength;
 if(n<28||n>MAX||d.getUint32(0,true)!==0x46546c67||d.getUint32(4,true)!==2||d.getUint32(8,true)!==n)throw Error('GLB header');
 var jl=d.getUint32(12,true),b=20+jl;
 if(jl%4||b+8>n||d.getUint32(16,true)!==0x4e4f534a||d.getUint32(b+4,true)!==0x004e4942||b+8+d.getUint32(b,true)!==n)throw Error('GLB chunks');
 var j=JSON.parse(new TextDecoder().decode(bytes.subarray(20,b))),start=b+8,total=n-start;
 if(j.asset.version!=='2.0'||j.meshes.length!==1||j.buffers.length!==1||j.buffers[0].byteLength!==total)throw Error('GLB structure');
 function data(id){
  var a=j.accessors[id],v=j.bufferViews[a.bufferView],off=(v.byteOffset||0)+(a.byteOffset||0),len=a.count*12;
  if(v.buffer!==0||a.componentType!==5126||a.type!=='VEC3'||!Number.isInteger(a.count)||a.count<=0||a.count>9000||off<0||off%4||off+len>total||len>v.byteLength||v.byteStride)throw Error('GLB accessor');
  var out=new Float32Array(a.count*3);for(var i=0;i<out.length;i++){out[i]=d.getFloat32(start+off+i*4,true);if(!Number.isFinite(out[i]))throw Error('GLB vertex');}return out;
 }
 var parts=j.meshes[0].primitives.map(function(p){
  var m=j.materials[p.material],pos=data(p.attributes.POSITION),norm=data(p.attributes.NORMAL),color=m.pbrMetallicRoughness.baseColorFactor;
  if(p.mode!==4||pos.length!==norm.length||pos.length%9||!Array.isArray(color)||color.length!==4||!color.every(Number.isFinite))throw Error('GLB primitive');
  return {name:m.name,pos:pos,norm:norm,color:color.slice(0,3)};
 });
 if(parts.length>16||parts.reduce(function(s,p){return s+p.pos.length/9},0)>3000)throw Error('GLB budget');return parts;
}
function decode(base){if(typeof base!=='string'||base.length>MAX*1.4||!base.length)throw Error('model unavailable');var s=root.atob(base),a=new Uint8Array(s.length);for(var i=0;i<s.length;i++)a[i]=s.charCodeAt(i);return parse(a)}
function confirmed(api){
 var r={};try{if(api&&api.getMode()==='obd')r=api.realStatus()||{}}catch(e){}
 return {head_low:r.low===true,head_high:r.high===true,tail_low:r.tail===true,left_signal:r.left===true||r.hazard===true,right_signal:r.right===true||r.hazard===true};
}
function budget(w,h,dpr){var s=Math.min(Math.max(1,dpr||1),1.5,640/Math.max(1,w),400/Math.max(1,h),Math.sqrt(220000/Math.max(1,w*h)));return [Math.max(1,Math.floor(w*s)),Math.max(1,Math.floor(h*s))]}
function Gate(){this.since=null}
Gate.prototype.update=function(ok,t){if(!ok){this.since=null;return false}if(this.since===null||t<this.since)this.since=t;return t-this.since>=2000};
function Renderer(canvas,parts){
 var gl=canvas.getContext('webgl',{alpha:true,antialias:false,depth:true,premultipliedAlpha:false,failIfMajorPerformanceCaveat:false});if(!gl)throw Error('WebGL unavailable');
 this.gl=gl;this.parts=[];this.canvas=canvas;
 function shader(type,source){var sh=gl.createShader(type);gl.shaderSource(sh,source);gl.compileShader(sh);if(!gl.getShaderParameter(sh,gl.COMPILE_STATUS)){var msg=gl.getShaderInfoLog(sh);gl.deleteShader(sh);throw Error(msg)}return sh}
 var vs=shader(gl.VERTEX_SHADER,'attribute vec3 aP,aN;uniform float yaw;uniform vec2 scale;varying vec3 normal;vec3 turn(vec3 p){float c=cos(yaw),s=sin(yaw);vec3 v=vec3(c*p.x+s*p.z,p.y,-s*p.x+c*p.z);return vec3(v.x,.94*v.y-.342*v.z,.342*v.y+.94*v.z);}void main(){vec3 p=turn(aP-vec3(0.,.86,0.));normal=turn(aN);gl_Position=vec4(p.xy*scale,-p.z*.19,1.);}');
 var fs=shader(gl.FRAGMENT_SHADER,'precision mediump float;uniform vec3 color;uniform float lit;uniform float day;varying vec3 normal;void main(){vec3 n=normalize(normal);if(!gl_FrontFacing)n=-n;vec3 l=normalize(vec3(-.42,.8,.64));float d=max(dot(n,l),0.);float spec=pow(max(dot(n,normalize(l+vec3(0.,0.,1.))),0.),18.);vec3 rgb=color*(.36+.54*d+.12*day)+.28*spec;rgb=mix(rgb,min(vec3(1.),color*2.8+vec3(.12)),lit);gl_FragColor=vec4(rgb,1.);}');
 var program=gl.createProgram();gl.attachShader(program,vs);gl.attachShader(program,fs);gl.linkProgram(program);gl.deleteShader(vs);gl.deleteShader(fs);if(!gl.getProgramParameter(program,gl.LINK_STATUS))throw Error('WebGL link');
 this.program=program;this.loc={};var self=this;['yaw','scale','color','lit','day'].forEach(function(k){self.loc[k]=gl.getUniformLocation(program,k)});['aP','aN'].forEach(function(k){self.loc[k]=gl.getAttribLocation(program,k)});
 function buffer(a){var b=gl.createBuffer();if(!b)throw Error('WebGL buffer');gl.bindBuffer(gl.ARRAY_BUFFER,b);gl.bufferData(gl.ARRAY_BUFFER,a,gl.STATIC_DRAW);return b}
 parts.forEach(function(p){self.parts.push({name:p.name,color:p.color,p:buffer(p.pos),n:buffer(p.norm),count:p.pos.length/3})});
 gl.enable(gl.DEPTH_TEST);gl.clearColor(0,0,0,0);
}
Renderer.prototype.draw=function(yaw,lights,day){
 var gl=this.gl,c=this.canvas,l=this.loc;gl.viewport(0,0,c.width,c.height);gl.clear(gl.COLOR_BUFFER_BIT|gl.DEPTH_BUFFER_BIT);gl.useProgram(this.program);
 var k=Math.min(c.width/5.1,c.height/3.0);gl.uniform2f(l.scale,2*k/c.width,2*k/c.height);gl.uniform1f(l.yaw,yaw);gl.uniform1f(l.day,day?1:0);
 this.parts.forEach(function(p){gl.bindBuffer(gl.ARRAY_BUFFER,p.p);gl.enableVertexAttribArray(l.aP);gl.vertexAttribPointer(l.aP,3,gl.FLOAT,false,0,0);gl.bindBuffer(gl.ARRAY_BUFFER,p.n);gl.enableVertexAttribArray(l.aN);gl.vertexAttribPointer(l.aN,3,gl.FLOAT,false,0,0);gl.uniform3fv(l.color,p.color);gl.uniform1f(l.lit,lights[p.name]?1:0);gl.drawArrays(gl.TRIANGLES,0,p.count)});
};
Renderer.prototype.dispose=function(){var gl=this.gl;this.parts.forEach(function(p){gl.deleteBuffer(p.p);gl.deleteBuffer(p.n)});gl.deleteProgram(this.program)};
var policy={parse:parse,decode:decode,confirmed:confirmed,budget:budget,Gate:Gate,Renderer:Renderer};
if(typeof module!=='undefined'&&module.exports)module.exports=policy;
if(!root.document)return;root.RushVehicle3DPolicy=policy;
// Android 11.3.2 uses the real-model importer; original renderer is retained only for legacy tests.
if(root.Rush&&typeof root.Rush.rushModelInfo==='function')return;
var doc=root.document;
function el(id){return doc.getElementById(id)}
var card=el('rushCarArea'),canvas=el('rushVehicle3DCanvas'),panel=el('rush3DPanel'),stage=el('rush3DStage'),enabled=el('rush3DEnabled'),rotate=el('rush3DRotate'),status=el('rush3DStatus'),fallback=el('rush3DFallback'),note=el('rush3DSettingsStatus');
if(!card||!canvas||!panel||!stage||!enabled||!rotate||!fallback||!status||!note)return;
function read(key){try{return root.localStorage.getItem(key)!=='0'}catch(e){return true}}
function save(key,value){try{root.localStorage.setItem(key,value?'1':'0')}catch(e){}}
enabled.checked=read('rush3d-enabled');rotate.checked=read('rush3d-rotate');
var renderer=null,failed=false,gate=new Gate(),yaw=-.58,lastKey='',lastFrame=0,loop=0,drag=null,stationary=false;
function stopped(){try{return !!(root.Rush&&root.Rush.voiceIsStopped()===true)}catch(e){return false}}
function economy(){var c=doc.documentElement.classList;return c.contains('rush-os-lite')||c.contains('rush-perf-economy')||(root.RushPerformance&&typeof root.RushPerformance.effective==='function'&&root.RushPerformance.effective()==='economy')}
function reduced(){return root.matchMedia&&root.matchMedia('(prefers-reduced-motion: reduce)').matches}
function visible(e){return !!(e.getClientRects().length&&e.clientWidth>4&&e.clientHeight>4)}
function setText(e,t){if(e.textContent!==t)e.textContent=t}
function hideCanvas(){canvas.hidden=true;card.classList.remove('has-rush-3d');fallback.hidden=false}
function close(){panel.hidden=true;drag=null;gate.update(false,0);lastKey='';if(canvas.parentNode!==card){hideCanvas();card.insertBefore(canvas,card.firstChild)}}
function fail(){failed=true;if(renderer){try{renderer.dispose()}catch(e){}renderer=null}hideCanvas();setText(status,'Vista de respaldo · 3D no disponible');setText(note,'Vista de respaldo · WebGL o modelo no disponible.')}
function init(){
 if(renderer)return true;if(failed)return false;
 try{var parts=decode(root.Rush.rushVehicle3DModel());renderer=new Renderer(canvas,parts);return true}catch(e){fail();return false}
}
function update(t){
 loop=0;var inPanel=!panel.hidden;
 if(doc.hidden){hideCanvas();gate.update(false,t);lastKey='';return}
 if(!inPanel&&!visible(card)){hideCanvas();gate.update(false,t);stationary=false;lastKey='';lastFrame=0;schedule(500);return}
 var ok=stopped();stationary=gate.update(ok,t);
 if(inPanel&&!ok){close();inPanel=false;setText(note,'Visor 3D cerrado: vehículo en movimiento o velocidad no confirmada.')}
 if(!inPanel&&canvas.parentNode!==card){close()}
 var allowed=enabled.checked&&!economy()&&!failed,host=inPanel?stage:card;
 if(!allowed||!visible(host)){
  hideCanvas();lastKey='';if(inPanel)setText(status,failed?'Vista de respaldo · 3D no disponible':economy()?'Vista de respaldo · ahorro gráfico':'Vista de respaldo · 3D desactivado');
 }else if(init()){
  if(inPanel&&canvas.parentNode!==stage){stage.appendChild(canvas);lastKey=''}
  if(!inPanel&&canvas.parentNode!==card){card.insertBefore(canvas,card.firstChild);lastKey=''}
  canvas.hidden=false;card.classList.toggle('has-rush-3d',!inPanel);fallback.hidden=inPanel;
  var b=budget(host.clientWidth,host.clientHeight,root.devicePixelRatio||1);
  if(canvas.width!==b[0]||canvas.height!==b[1]){canvas.width=b[0];canvas.height=b[1];lastKey=''}
  var spinning=stationary&&rotate.checked&&!reduced()&&!drag;
  if(spinning&&lastFrame)yaw=(yaw+Math.min(110,t-lastFrame)*.00048)%TAU;
  var lights=confirmed(root.RushVehicleLights),day=doc.documentElement.getAttribute('data-theme')==='light',key=[yaw,b[0],b[1],day,JSON.stringify(lights)].join('|');
  if(key!==lastKey){try{renderer.draw(yaw,lights,day);lastKey=key}catch(e){fail()}}
  if(inPanel)setText(status,stationary?(spinning?'Rotación 360° · arrastra para explorar':'Arrastra para explorar el modelo'):'Confirmando vehículo detenido…');
  lastFrame=t;
  if(spinning){schedule(80);return}
 } 
 lastFrame=0;schedule(230);
}
function schedule(ms){if(!loop&&!doc.hidden)loop=root.setTimeout(function(){update(root.performance.now())},ms)}
function wake(){if(loop){root.clearTimeout(loop);loop=0}schedule(0)}
function open(){
 if(!stopped()){setText(note,'Estaciona el vehículo y espera la confirmación de velocidad GPS u OBD.');var toast=el('rush3DToast');if(toast){toast.textContent=note.textContent;toast.hidden=false;root.clearTimeout(toast._timer);toast._timer=root.setTimeout(function(){toast.hidden=true},3500)}return}
 panel.hidden=false;lastKey='';lastFrame=0;gate.update(false,0);wake();
}
['rush3DOpen','rush3DOpenObd','rush3DOpenCard'].forEach(function(id){var b=el(id);if(b)b.addEventListener('click',open)});
enabled.addEventListener('change',function(){save('rush3d-enabled',enabled.checked);wake()});
rotate.addEventListener('change',function(){save('rush3d-rotate',rotate.checked);wake()});
el('rush3DRotatePanel').addEventListener('click',function(){rotate.checked=!rotate.checked;save('rush3d-rotate',rotate.checked);this.setAttribute('aria-pressed',String(rotate.checked));wake()});
canvas.addEventListener('pointerdown',function(e){if(panel.hidden||!stationary||!stopped())return;drag={x:e.clientX,id:e.pointerId};try{canvas.setPointerCapture(e.pointerId)}catch(err){}});
canvas.addEventListener('pointermove',function(e){if(!drag||e.pointerId!==drag.id||!stationary||!stopped()){drag=null;return}yaw=(yaw+(e.clientX-drag.x)*.012)%TAU;drag.x=e.clientX;wake()});
['pointerup','pointercancel','lostpointercapture'].forEach(function(k){canvas.addEventListener(k,function(){drag=null;wake()})});
canvas.addEventListener('webglcontextlost',function(e){e.preventDefault();fail();wake()});
new MutationObserver(function(){if(panel.hidden&&canvas.parentNode===stage)close();if(!panel.hidden)el('rush3DRotatePanel').setAttribute('aria-pressed',String(rotate.checked));wake()}).observe(panel,{attributes:true,attributeFilter:['hidden']});
doc.addEventListener('visibilitychange',function(){if(doc.hidden){if(loop)root.clearTimeout(loop);loop=0;gate.update(false,0);lastFrame=0;hideCanvas();lastKey=''}else wake()});
root.addEventListener('resize',wake);wake();
})(typeof window!=='undefined'?window:globalThis);
