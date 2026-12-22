/* Rush Launcher 11.3.3: satellite endpoints and one flat raster plane.
 * No secrets in source. Canvas is display-only; never reads remote pixels. */
(function(root){
'use strict';
var choices=['osm','tomtom','satellite','hybrid'];
function validKey(k){return typeof k==='string'&&/^[A-Za-z0-9_-]{12,128}$/.test(k)}
function aerial(mode){return mode==='satellite'||mode==='hybrid'}
function normalize(mode,key){return choices.indexOf(mode)>=0&&(mode==='osm'||validKey(key))?mode:'osm'}
function primary(mode,offline){return offline?'offline':aerial(mode)?'satellite':mode}
function tileUrl(source,z,x,y,key,theme){
 if(!Number.isInteger(z)||z<0||z>19||!Number.isInteger(x)||!Number.isInteger(y)||x<0||y<0||x>=2**z||y>=2**z)return '';
 var path=z+'/'+x+'/'+y;
 if(source==='offline')return 'https://rush-offline.local/'+path+'.png';
 if(source==='osm')return 'https://tile.openstreetmap.org/'+path+'.png';
 if(!validKey(key))return '';
 var k=encodeURIComponent(key),t=theme==='dark'?'dark':'light';
 if(source==='satellite')return 'https://api.tomtom.com/maps/orbis/display/satellite/tile/'+path+'?apiVersion=2&key='+k;
 if(source==='hybrid')return 'https://api.tomtom.com/map/1/tile/hybrid/'+(t==='dark'?'night':'main')+'/'+path+'.png?key='+k;
 if(source==='tomtom')return 'https://api.tomtom.com/maps/orbis/display/raster/tile/'+path+'?apiVersion=2&style=street-'+t+'&tileSize=256&geopoliticalView=CL&key='+k;
 return '';
}
function coverage(w,h,offset,rotating,perspective){
 if(!perspective){if(rotating){var r2=Math.ceil(Math.hypot(w/2,h/2+Math.abs(offset))+68);return {width:2*r2,height:2*r2,halfW:r2,halfH:r2}}return {width:Math.ceil(w+8),height:Math.ceil(h+8),halfW:w/2+4,halfH:h/2+4}}
 // Overscan for inverse perspective, rotation, translation and tile seams.
 var r=Math.ceil(Math.hypot(w/2,h/2+Math.abs(offset))*1.50+70);
 return {width:2*r,height:2*r,halfW:r,halfH:r};
}
function imageReady(e){return !!(e&&e.dataset&&e.dataset.ready==='yes'&&e.naturalWidth>=256&&e.naturalHeight>=256&&e.style.visibility!=='hidden')}
function paint(ctx,w,h,parents,retained,active,labels,night){
 if(!ctx||w<=0||h<=0)return false;
 try{
  ctx.setTransform(ctx.canvas.width/w,0,0,ctx.canvas.height/h,0,0);
  ctx.fillStyle=night?'#324550':'#b1c5ca';ctx.fillRect(0,0,w,h);
  ctx.imageSmoothingEnabled=true;
  function draw(el){
   if(!imageReady(el))return;
   var l=parseFloat(el.style.left),t=parseFloat(el.style.top),width=parseFloat(el.style.width)||258,height=parseFloat(el.style.height)||258;
   if([l,t,width,height].every(Number.isFinite)&&width>0&&height>0)ctx.drawImage(el,l,t,width,height);
  }
  Object.values(parents).forEach(draw);
  retained.forEach(draw);
  Object.values(active).forEach(draw);
  // Transparent hybrid tiles are drawn last, after base coverage.
  Object.values(labels).filter(function(el){return el.classList.contains('rush-hybrid-tile')}).forEach(draw);
  return true;
 }catch(e){return false;}
}
var api={validKey:validKey,aerial:aerial,normalize:normalize,primary:primary,tileUrl:tileUrl,coverage:coverage,paint:paint};
if(typeof module!=='undefined'&&module.exports)module.exports=api;else root.RushRasterPolicy=api;
})(typeof window!=='undefined'?window:this);
