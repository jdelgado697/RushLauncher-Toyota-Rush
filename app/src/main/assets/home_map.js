/* Rush Launcher 4.15.4 — mapa de Inicio manipulable y seguimiento de conducción.
 * No incrusta el mapa GL pesado de la pantalla de navegación: utiliza pocas
 * teselas raster para proteger los 4 GB del TBox. GPS real o referencia explícita.
 * © OpenStreetMap contributors. Con API TomTom opcional: © TomTom.
 * Tráfico sujeto a la disponibilidad del proveedor y clave propia.
 */
(function(){
'use strict';
var host=document.querySelector('.home-map');
var layer=document.getElementById('homeMapTiles');
var marker=document.getElementById('homeMapMarker');
var surface=document.getElementById('homeMapTouch');
var label=document.getElementById('homeMapStatus');
var info=document.getElementById('homeMapInfo');
var followButton=document.getElementById('homeMapFollow');
var zoomIn=document.getElementById('homeMapZoomIn');
var zoomOut=document.getElementById('homeMapZoomOut');
if(!host||!layer||!marker||!surface||!followButton||!zoomIn||!zoomOut)return;
if(window.Rush3D)window.Rush3D.mount(host,layer);
var raster=window.RushRasterPolicy,rasterCanvas=document.createElement('canvas'),rasterCtx=null;
rasterCanvas.id='rushRasterCanvas';rasterCanvas.setAttribute('aria-hidden','true');
rasterCanvas.style.cssText='position:absolute;inset:0;width:100%;height:100%;pointer-events:none;z-index:0;display:none';
layer.insertBefore(rasterCanvas,layer.firstChild);
try{rasterCtx=rasterCanvas.getContext('2d',{alpha:false})}catch(e){}
function paintRaster(w,h){
 if(!rasterCtx)return;
 var scale=Math.min(1,2048/Math.max(w,h),Math.sqrt(3000000/(w*h)));
 var cw=Math.max(1,Math.ceil(w*scale)),ch=Math.max(1,Math.ceil(h*scale));
 if(rasterCanvas.width!==cw)rasterCanvas.width=cw;if(rasterCanvas.height!==ch)rasterCanvas.height=ch;
 var ok=raster.paint(rasterCtx,w,h,parents,retained,tiles,trafficTiles,currentMapTheme()==='dark');
 host.classList.toggle('rush-raster-composite',ok);rasterCanvas.style.display=ok?'block':'none';
}

var current={lat:-39.367,lon:-72.632},position=null;
// Vista de conducción cercana a nivel calle; los cambios de rumbo no
// cambian la fuente GPS, únicamente hacen más ágil su presentación.
var mapStyle='drive';
try{mapStyle=localStorage.getItem('rush_map_style')==='classic'?'classic':'drive'}catch(e){}
var zoom=mapStyle==='drive'?18:15,following=true,bearing=0,visualBearing=0,
    live=false,accuracy=null,tiles=Object.create(null),motionSpeed=0,
    autoZoom=mapStyle==='drive',lastAutoZoomAt=0,turnNear=false;
host.classList.toggle('rush-map-drive',mapStyle==='drive');
var lastDirectionAt=0;
var tileDrawTimer=0,lastFaultRetryAt=0,lastDraw=0,drawQueued=false,drawFrame=0,activePointer=null,lastTouch=0,mapRenderFault=false;
var fluid=window.RushFluidMap,anchor=null,forcePending=false,heavyFrames=0,visualFrames=0,heavyMs=0,tileReuses=0,geometryGeneration=0,routeCutDirty=false,lastPrimaryProbe=0;
function isPerspective(){return !!(window.Rush3D&&window.Rush3D.isEnabled()&&routeCoords.length<2)}
var ultra=window.RushNavigationUltra,frameBudget=new ultra.FrameBudget(),stability=window.RushNavigationStability,rasterAudit=new stability.RasterAudit();
function frameMs(){var p=window.RushPerformance,base=p?p.frameMs():50,interval=fluid?fluid.interval(base,isPerspective()):base;return frameBudget.interval(p?p.getMode():'auto',interval,isPerspective())}
var maxTiles=25, tile=256, minLat=-85.05112878, maxLat=85.05112878;
function driveOffset(){return following&&live&&mapStyle==='drive'?
  Math.round(host.clientHeight*0.115):0}
var lastGpsAt=0,lastRenderedCenter=null;
var externalActive=false;
var lastActualMoveAt=0,rawDiagnostic=null,lastManualPanAt=0;
var previousFix=null;
var centerMotion=null,centerMotionFrame=0,lastSmoothDraw=0;
var bearingMotion=null,bearingFrame=0,lastBearingDraw=0;
var previousPositionAt=0,fixInterval=1000;
function animateBearing(now){
 bearingFrame=0;if(!bearingMotion)return;
 var t=clamp((now-bearingMotion.start)/bearingMotion.duration,0,1);
 visualBearing=bearingMotion.from+(bearingMotion.to-bearingMotion.from)*t;
 if(now-lastBearingDraw>=frameMs()||t>=1){lastBearingDraw=now;queueVisual()}
 if(t<1)bearingFrame=requestAnimationFrame(animateBearing);else bearingMotion=null;
}
var offlineAvailable=!!(window.Rush&&typeof window.Rush.offlineMapAvailable==='function'&&window.Rush.offlineMapAvailable());
var hasInternet=true,lastNetworkCheck=0,offlineMode=false,offlineReady=false,networkPolicy=new RushOfflinePolicy.Network();
var offlineChip=document.getElementById('homeMapOfflineChip');
function localTileUrl(z,x,y){return 'https://rush-offline.local/'+z+'/'+x+'/'+y+'.png'}
function checkNetwork(){
 if(Date.now()-lastNetworkCheck<3000)return;
 lastNetworkCheck=Date.now();
 if(window.Rush&&typeof window.Rush.hasValidatedInternet==='function'){
  try{hasInternet=!!window.Rush.hasValidatedInternet()}catch(e){hasInternet=navigator.onLine}
 }else hasInternet=navigator.onLine;
 offlineMode=offlineAvailable&&!networkPolicy.sample(hasInternet,Date.now());
 if(window.Rush&&typeof window.Rush.offlineMapReady==='function'){
  try{offlineReady=!!window.Rush.offlineMapReady()}catch(e){}
 }
 if(offlineChip)offlineChip.hidden=!offlineMode;
}
function smoothCenterFrame(now){
 if(!centerMotion||!following){centerMotionFrame=0;return}
 var fraction=Math.min(1,Math.max(0,(now-centerMotion.started)/centerMotion.duration));
 current={
  lat:centerMotion.from.lat+(centerMotion.to.lat-centerMotion.from.lat)*fraction,
  lon:centerMotion.from.lon+(centerMotion.to.lon-centerMotion.from.lon)*fraction
 };
 if(now-lastSmoothDraw>=frameMs()||fraction>=1){lastSmoothDraw=now;queueVisual()}
 if(fraction<1)centerMotionFrame=requestAnimationFrame(smoothCenterFrame);
 else{centerMotion=null;centerMotionFrame=0}
}
function followSmoothly(lat,lon){
 if(document.hidden){centerMotion=null;current={lat:lat,lon:lon};return}
 var meters=Math.hypot((lat-current.lat)*111320,
   (lon-current.lon)*111320*Math.cos(lat*Math.PI/180));
 if(meters<1||meters>200||motionSpeed<2){
  centerMotion=null;current={lat:lat,lon:lon};queueVisual();return;
 }
 centerMotion={from:{lat:current.lat,lon:current.lon},to:{lat:lat,lon:lon},
               started:performance.now(),duration:clamp(fixInterval-25,180,1600)};
 if(!centerMotionFrame)centerMotionFrame=requestAnimationFrame(smoothCenterFrame);
}

// Rush 4.20: cartografía y tráfico TomTom Orbis v2. Sin credenciales,
// OSM continúa siendo el mapa estable; nunca se dibuja tráfico inventado.
var mapProvider='osm',tomtomKey='',trafficEnabled=false,hybridReady=0,hybridTotal=0;
var trafficTiles=Object.create(null),lastTrafficSuccess=0,lastTrafficError=0;
var trafficChecked=0,lastMapError=0,trafficErrorCount=0;
var trafficNotice=document.getElementById('homeMapTrafficStatus');
var trafficLegend=document.getElementById('homeMapTrafficLegend');
var trafficButton=document.getElementById('homeMapTraffic');
var attribution=document.getElementById('homeMapAttribution');
var trafficCachePeriod=180000; // 3 min para limitar consumo y costos.
var lastThemeOnTiles='',retained=[],renderZoom=-1,gridSignature='',gridCells=[],coverageReady=0,coverageTotal=0,tileGeneration=0;
var parents=Object.create(null),parentReady=0,mapsPro=window.RushMapsPro,primaryProbe=null;
function auditRaster(){var orphan=stability.orphaned(layer.children,tiles,trafficTiles,retained,parents);rasterAudit.sample(Object.keys(tiles).length+Object.keys(trafficTiles).length+retained.length+Object.keys(parents).length+orphan.length,orphan.length);orphan.forEach(function(el){el.onload=null;el.onerror=null;el.remove()});setText(document.getElementById('rushStabilityRaster'),'Raster · máximo '+rasterAudit.peak+' nodos · '+rasterAudit.orphans+' huérfanos retirados · '+rasterAudit.samples+' muestras');}
function clearParents(){Object.keys(parents).forEach(function(k){parents[k].remove();delete parents[k]});parentReady=0}
function drawParents(center,w,h){
 var wanted=Object.create(null),now=Date.now(),n=numZoom();parentReady=0;
 if(!offlineAvailable||!offlineReady){clearParents();return}
 Object.keys(tiles).forEach(function(k){var img=tiles[k],d=img.dataset;if(d.ready==='yes'||(!d.retryAt&&(!d.loadAt||now-Number(d.loadAt)<1500)))return;
  var a=k.split('/').map(Number),p=ultra.parent(a[0],a[1],a[2]);if(!p)return;var key=p.z+'/'+p.x+'/'+p.y;
  if(!wanted[key]&&Object.keys(wanted).length>=24)return;wanted[key]=true;
  var el=parents[key];if(!el){el=document.createElement('img');el.alt='';el.draggable=false;el.decoding='async';el.className='rush-base-tile rush-parent-tile';el.dataset.source='offline';el.style.cssText='position:absolute;width:514px;height:514px;visibility:hidden;z-index:0;pointer-events:none';parents[key]=el;el.onload=function(){if(parents[key]!==el)return;if(RushOfflinePolicy.tileValid(el.naturalWidth,el.naturalHeight)){el.dataset.ready='yes';el.style.visibility='visible';queueTileDraw()}else el.dataset.ready='no'};el.onerror=function(){el.dataset.ready='no'};el.src=localTileUrl(p.z,p.x,p.y);layer.insertBefore(el,layer.firstChild)}
  var x=p.x*512;x+=Math.round((center.x-x)/(n*tile))*n*tile;el.style.left=Math.round(x-center.x+w/2)+'px';el.style.top=Math.round(p.y*512-center.y+h/2)+'px';if(el.dataset.ready==='yes')parentReady++;
 });
 Object.keys(parents).forEach(function(k){if(!wanted[k]){parents[k].remove();delete parents[k]}});
}
function retain(img){
 if(img.complete&&img.naturalWidth>0&&img.dataset.ready==='yes'){
  img.style.zIndex='0';img.dataset.retainedAt=String(Date.now());
  retained=retained.filter(function(old){if(old.dataset.xyz===img.dataset.xyz&&old.dataset.generation===img.dataset.generation&&old.dataset.source===img.dataset.source){old.remove();return false}return true});retained.push(img);
 }else img.remove();
 while(retained.length>48){var evict=retained.findIndex(function(el){return !tiles[el.dataset.xyz]||mapsPro.ready(tiles[el.dataset.xyz])});if(evict<0)evict=0;retained.splice(evict,1)[0].remove();}
}
function keepLoaded(){Object.keys(tiles).forEach(function(k){retain(tiles[k]);delete tiles[k]});}
function trimSpareRasters(){var p=window.RushPerformance,pressure=!!(p&&p.systemStatus().pressure);window.RushSystemPerformance.trimRetained(retained,window.RushSystemPerformance.retainedLimit(pressure),function(el){return !!(tiles[el.dataset.xyz]&&!mapsPro.ready(tiles[el.dataset.xyz]))});}
function expireRetained(){var now=Date.now();retained=retained.filter(function(img){if(!mapsPro.keepRetained(Number(img.dataset.retainedAt),now,img.dataset.xyz.split('/')[0]===String(zoom)&&!!tiles[img.dataset.xyz]&&!mapsPro.ready(tiles[img.dataset.xyz]))){img.remove();return false}return true})}
function positionRetained(center,w,h){expireRetained();retained.forEach(function(img){var a=img.dataset.xyz.split('/').map(Number),scale=Math.pow(2,zoom-a[0]),size=tile*scale,n=numZoom(),x=a[1]*size;
 if(scale>4||scale<0.25){img.style.visibility='hidden';return}
 x+=Math.round((center.x-x)/(n*tile))*n*tile;
 var left=x-center.x+w/2,top=a[2]*size-center.y+h/2;
 if(left+size<0||top+size<0||left>w||top>h){img.style.visibility='hidden';return}img.style.visibility='visible';
 img.style.left=Math.round(left)+'px';img.style.top=Math.round(top)+'px';img.style.width=(Math.ceil(size)+2)+'px';img.style.height=(Math.ceil(size)+2)+'px';});}
function dropRetained(){var now=Date.now();retained=retained.filter(function(img){if(Number(img.dataset.generation)!==tileGeneration||now-Number(img.dataset.retainedAt)>30000){img.remove();return false}img.style.visibility='hidden';return true})}
function takeRetained(key,source){if(!fluid)return null;var now=Date.now();for(var i=retained.length-1;i>=0;i--){var img=retained[i],meta={key:img.dataset.xyz,generation:Number(img.dataset.generation),source:img.dataset.source,ready:img.dataset.ready==='yes'&&img.naturalWidth>0,at:Number(img.dataset.retainedAt)};if(fluid.reusable(meta,key,tileGeneration,source,now)){retained.splice(i,1);img.style.width=(tile+2)+'px';img.style.height=(tile+2)+'px';img.style.zIndex='1';img.style.visibility='visible';tileReuses++;return img}}return null}
function syncPanelZoom(){
 // 4.20.4: layout clasico y conduccion comparten zoom, color y rumbo.
 // No modificar zoom al redimensionar ni al alternar paneles.
}
try {
  tomtomKey=localStorage.getItem('rush_tomtom_key_420')||'';
  mapProvider=raster.normalize(localStorage.getItem('rush_map_provider_420'),tomtomKey);
  trafficEnabled=localStorage.getItem('rush_traffic_enabled_420')==='yes';
}catch(e){}
function validTomtomKey(){return raster.validKey(tomtomKey)}
if(!validTomtomKey()||mapProvider==='osm'){mapProvider='osm';trafficEnabled=false;}
function trafficReady(){return trafficEnabled&&mapProvider!=='osm'&&validTomtomKey()&&!offlineMode&&hasInternet}
function primarySource(){return raster.primary(mapProvider,offlineMode)}
function satelliteMode(){return raster.aerial(mapProvider)}
function currentMapTheme(){return window.RushNavigationInterface?window.RushNavigationInterface.mapTheme():(document.documentElement.getAttribute('data-theme')==='dark'?'dark':'light')}
function baseTileUrl(z,x,y){return raster.tileUrl(primarySource(),z,x,y,tomtomKey,currentMapTheme())}
function sourceUrl(source,z,x,y){return raster.tileUrl(source,z,x,y,tomtomKey,currentMapTheme())}
function trafficTileUrl(type,z,x,y){
 var path=type==='incidents'?'incidents':'flow';
 return 'https://api.tomtom.com/maps/orbis/traffic/'+path+'/raster/tile/'+z+'/'+x+'/'+y+
  '?apiVersion=2&style='+currentMapTheme()+'&tileSize=256&key='+encodeURIComponent(tomtomKey);
}
function trafficStatus(){
 if(!trafficNotice)return;
 var ready=trafficReady(),time=lastTrafficSuccess?
   new Date(lastTrafficSuccess).toLocaleTimeString('es-CL',{hour:'2-digit',minute:'2-digit'}):'';
 if(!validTomtomKey()){
  trafficNotice.textContent='Tráfico: requiere clave TomTom';trafficNotice.hidden=true;
 }else if(!ready){
  trafficNotice.textContent='Tráfico desactivado';trafficNotice.hidden=true;
 }else if(lastTrafficSuccess&&Date.now()-lastTrafficSuccess<=trafficCachePeriod*2) {
  trafficNotice.textContent='Tráfico TomTom · datos cargados '+time;
  trafficNotice.hidden=false;
 }else if(lastTrafficError) {
  trafficNotice.textContent='Tráfico no disponible · revisa clave o red';
  trafficNotice.hidden=false;
 }else{
  trafficNotice.textContent='Consultando tráfico TomTom…';
  trafficNotice.hidden=false;
 }
 if(trafficLegend)trafficLegend.hidden=!ready||!lastTrafficSuccess||Date.now()-lastTrafficSuccess>trafficCachePeriod*2;
 if(trafficButton)trafficButton.setAttribute('aria-pressed',ready?'true':'false');
 if(trafficButton)trafficButton.textContent=ready?'Tráfico ✓':'Tráfico';
 if(attribution)attribution.textContent=
  satelliteMode()?'© TomTom · Vantor · © OpenStreetMap':mapProvider==='tomtom'||ready?'© TomTom · © OpenStreetMap':'© OpenStreetMap contributors';
 host.classList.toggle('rush-tomtom-map',mapProvider==='tomtom');
 host.classList.toggle('rush-satellite-map',satelliteMode()&&!offlineMode);
 var mode=document.getElementById('homeMapLayerState');
 if(mode){var text=satelliteMode()?(offlineMode?'Satélite · respaldo Chile offline':Object.values(tiles).some(function(el){return el.dataset.ready==='yes'&&el.dataset.source==='satellite'})?(mapProvider==='hybrid'?(hybridTotal&&hybridReady===hybridTotal&&coverageReady===coverageTotal&&hybridTotal===coverageTotal?'Híbrido':'Satélite · etiquetas '+(hybridReady?'parciales':'pendientes')):'Satelital'):'Satélite · cargando o respaldo vial'):'';mode.hidden=!text;setText(mode,text);}
}
function resetMapTiles(){
 cancelPrimaryProbe();
 tileGeneration++;anchor=null;keepLoaded();clearParents();
 Object.keys(trafficTiles).forEach(function(k){trafficTiles[k].remove();delete trafficTiles[k]});
}
function configureCartography(options){
 options=options||{};
 if(typeof options.key==='string'&&options.key.trim()){
  var candidate=options.key.trim();
  if(!/^[A-Za-z0-9_-]{12,128}$/.test(candidate))
   return {ok:false,message:'Clave API TomTom inválida'};
  tomtomKey=candidate;
  try{localStorage.setItem('rush_tomtom_key_420',tomtomKey)}catch(e){}
 }
 if(options.clearKey===true){
  tomtomKey='';
  try{localStorage.removeItem('rush_tomtom_key_420')}catch(e){}
 }
 if(['osm','tomtom','satellite','hybrid'].indexOf(options.provider)>=0){
  if(options.provider!=='osm'&&!validTomtomKey())return {ok:false,message:'Guarda una clave TomTom habilitada antes de elegir este mapa.'};
  mapProvider=options.provider;if(mapProvider==='osm')trafficEnabled=false;
 }
 if(options.traffic===true||options.traffic===false){trafficEnabled=options.traffic&&validTomtomKey();if(trafficEnabled&&mapProvider==='osm')mapProvider='tomtom';}
 if(!validTomtomKey()){
  mapProvider='osm';trafficEnabled=false;
 }
 try {
  localStorage.setItem('rush_map_provider_420',mapProvider);
  localStorage.setItem('rush_traffic_enabled_420',trafficEnabled?'yes':'no');
 }catch(e){}
 lastTrafficSuccess=0;lastTrafficError=0;trafficErrorCount=0;
 resetMapTiles();trafficStatus();queueDraw();
 return {ok:true,provider:mapProvider,traffic:trafficReady(),hasKey:validTomtomKey()};
}
function getCartography(){return {
 provider:mapProvider,traffic:trafficReady(),trafficEnabled:trafficEnabled,hasKey:validTomtomKey(),offline:offlineMode,
 lastTrafficSuccess:lastTrafficSuccess,
 error:!lastTrafficSuccess&&lastTrafficError>0
}}

var routeProjectionZoom=-1,routeProjection=[],routeChunks=[],routeCut={index:1,fraction:0},routeCutMeters=0;
function projectedRoute(){
 if(routeProjectionZoom===zoom)return;
 routeProjectionZoom=zoom;routeProjection=routeCoords.map(function(p){return project(p.lat,p.lon)});routeChunks=[];
 for(var first=1;first<routeProjection.length;first+=128){
  var last=Math.min(first+127,routeProjection.length-1),minX=Infinity,minY=Infinity,maxX=-Infinity,maxY=-Infinity;
  for(var k=first-1;k<=last;k++){var p=routeProjection[k];minX=Math.min(minX,p.x);maxX=Math.max(maxX,p.x);minY=Math.min(minY,p.y);maxY=Math.max(maxY,p.y)}
  routeChunks.push({first:first,last:last,minX:minX,maxX:maxX,minY:minY,maxY:maxY});
 }
}
var routeCoords=[],routeSvg=document.getElementById('homeRouteSvg'),
    routeShadow=document.getElementById('homeRouteBorder'),
    routeLine=document.getElementById('homeRouteLine'),
    routeDestination=document.getElementById('homeRouteDestination');
 var eventPin=document.getElementById('rushMapEventPin'),eventGlyph=document.getElementById('rushMapEventGlyph'),trafficEvent=null;
 function setTrafficEvent(next){
  var old=trafficEvent;
  if(!next&&old===null)return;
  if(next&&old&&next.lat===old.lat&&next.lon===old.lon&&next.category===old.category&&next.at===old.at)return;
  trafficEvent=next||null;
  if(eventPin){eventPin.style.display='none';if(next&&window.RushMapSocial){var icon=window.RushMapSocial.icon(next.category);if(icon){eventPin.querySelector('.rush-event-disc').setAttribute('fill',icon.color);
     while(eventGlyph.firstChild)eventGlyph.removeChild(eventGlyph.firstChild);
     icon.paths.forEach(function(d){var node=document.createElementNS('http://www.w3.org/2000/svg','path');node.setAttribute('d',d);eventGlyph.appendChild(node)})}}}
  // Only a changed event needs a fresh frame. No new tiles or timers.
  queueDraw();
 }
 function drawTrafficEvent(center,w,h){
  if(!eventPin)return;
  var ev=trafficEvent,api=window.RushMapSocial;
  if(!ev||!api||!api.fresh(ev.at,Date.now())||!host.classList.contains('rush-map-social')){eventPin.style.display='none';return}
  var pt=project(ev.lat,ev.lon),x=pt.x-center.x+w/2,y=pt.y-center.y+h/2;
  if(x<0||x>w||y<0||y>h){eventPin.style.display='none';return}
  eventPin.setAttribute('transform','translate('+x.toFixed(1)+' '+y.toFixed(1)+')');eventPin.style.display='';
 }
var alternativeCoords=[],alternativeGroup=document.getElementById('homeAlternateRoutes');
var alternativeNodes=[],alternateProjection=[],alternateZoom=-1;
function setAlternates(routes){
 geometryGeneration++;alternativeCoords=[];alternateProjection=[];alternateZoom=-1;
 if(Array.isArray(routes))routes.slice(0,2).forEach(function(route){
  if(!route||!Array.isArray(route.geometry))return;
  var pts=[],jump=Math.max(1,Math.ceil(route.geometry.length/260));
  for(var i=0;i<route.geometry.length;i+=jump){
   var pair=route.geometry[i];
   if(Array.isArray(pair)&&valid(Number(pair[1]),Number(pair[0])))
    pts.push({lat:Number(pair[1]),lon:Number(pair[0])});
  }
  if(pts.length>1)alternativeCoords.push(pts);
 });
 if(alternativeGroup){
  while(alternativeGroup.firstChild)alternativeGroup.removeChild(alternativeGroup.firstChild);
  alternativeNodes=[];
  alternativeCoords.forEach(function(){
   var p=document.createElementNS('http://www.w3.org/2000/svg','path');
   p.setAttribute('class','rush-alternate-path');
   p.setAttribute('fill','none');p.setAttribute('stroke','#8ba7b3');
   p.setAttribute('stroke-width','5');p.setAttribute('stroke-opacity','.52');
   p.setAttribute('stroke-linecap','round');p.setAttribute('stroke-linejoin','round');
   alternativeGroup.appendChild(p);alternativeNodes.push(p);
  });
 }
 queueDraw();
}
function drawAlternates(center,w,h){
 if(!alternativeNodes.length)return;
 if(alternateZoom!==zoom){alternateProjection=alternativeCoords.map(function(points){return points.map(function(p){return project(p.lat,p.lon)})});alternateZoom=zoom;}
 for(var j=0;j<alternateProjection.length;j++){
  var points=alternateProjection[j],draw='',prev=null,visible=false;
  for(var i=0;i<points.length;i++){
   var pt=points[i];
   var cur={x:pt.x-center.x+w/2,y:pt.y-center.y+h/2};
   if(prev){
    var inside=Math.max(prev.x,cur.x)>=-100&&Math.min(prev.x,cur.x)<=w+100&&
      Math.max(prev.y,cur.y)>=-100&&Math.min(prev.y,cur.y)<=h+100;
    if(inside){
     if(!visible)draw+='M'+prev.x.toFixed(1)+' '+prev.y.toFixed(1);
     draw+='L'+cur.x.toFixed(1)+' '+cur.y.toFixed(1);
    }
    visible=inside;
   }
   prev=cur;
  }
  alternativeNodes[j].setAttribute('d',draw);
 }
}
var longTimer=null,longTriggered=false;

function clamp(n,lower,upper){return Math.min(upper,Math.max(lower,n))}
function valid(lat,lon){return Number.isFinite(lat)&&Number.isFinite(lon)&&Math.abs(lat)<=90&&Math.abs(lon)<=180}
function setText(el,t){if(el&&el.textContent!==t)el.textContent=t}
function numZoom(){return Math.pow(2,zoom)}
function project(lat,lon){
 var safe=clamp(lat,minLat,maxLat),rad=safe*Math.PI/180,n=numZoom();
 return {x:(lon+180)/360*n*tile,y:(1-Math.log(Math.tan(rad)+1/Math.cos(rad))/Math.PI)/2*n*tile};
}
function unproject(x,y){
 var n=numZoom()*tile,angle=Math.PI*(1-2*y/n);
 return {lat:Math.atan(Math.sinh(angle))*180/Math.PI,lon:((x/n)*360-180+540)%360-180};
}
function setExternalActive(enabled){externalActive=!!enabled;setStatus();}
function setDiagnostics(data) {
 if(data&&typeof data==='object') {
  rawDiagnostic=data;
  setStatus();
 }
}
function setStatus(){
 var suffix=externalActive?' · iPhone NMEA':
    rawDiagnostic?' · GPS '+(rawDiagnostic.provider||'—')+
     ' #'+(rawDiagnostic.acceptedCount||0):'';
 if(!live) {
  setText(label,'Esperando GPS real'+suffix);
  setText(info,rawDiagnostic&&rawDiagnostic.rawCount>0?
    'Datos recibidos: '+rawDiagnostic.rawCount+' · '+(rawDiagnostic.rejectReason||'sin posición válida'):
    'Sin lectura GPS · comprueba Ubicación Android');
  return;
 }
 var age=(Date.now()-lastGpsAt)/1000;
 var fresh=stability.recent(Date.now(),lastGpsAt,10000);
 if(!following) {
  setText(label,'Mapa desplazado · toca Seguir'+suffix);
  setText(info,'El mapa está en exploración, no seguirá al vehículo');
 } else if(fresh) {
  var precision=Number.isFinite(accuracy)&&accuracy>=0?
    '±'+Math.round(accuracy)+' m':'precisión no informada';
  setText(label,'CONDUCIENDO · '+precision+suffix);
  setText(info,motionSpeed>8&&lastActualMoveAt&&Date.now()-lastActualMoveAt>15000?
    'GPS recibe datos pero no cambia las coordenadas':'Seguimiento GPS activo');
 } else {
  setText(label,'GPS SIN ACTUALIZAR · '+Math.round(age)+' s'+suffix);
  setText(info,externalActive?
      'GPS iPhone sin nuevas lecturas: revisa GPS2IP/Wi-Fi':
      'Pulsa ↻ GPS · si persiste, revisa el receptor del Carlinkit');
 }
}
// Probe separately; never remove the current valid raster until replacement is ready.
function cancelPrimaryProbe(){if(!primaryProbe)return;var probe=primaryProbe;primaryProbe=null;clearTimeout(probe.timer);probe.image.onload=null;probe.image.onerror=null;probe.image.removeAttribute('src');}
function tryPrimaryProbe(img,key,z,x,y,now){
 if(primaryProbe||!fluid.fallbackProbe(img.dataset,offlineMode,hasInternet,primarySource(),now,lastPrimaryProbe))return;
 lastPrimaryProbe=now;var candidate=new Image(),generation=tileGeneration,source=primarySource();
 var probe={image:candidate,timer:0};primaryProbe=probe;
 function finish(ok){if(primaryProbe!==probe)return;primaryProbe=null;clearTimeout(probe.timer);candidate.onload=null;candidate.onerror=null;
  if(tiles[key]!==img||generation!==tileGeneration||offlineMode||!hasInternet||source!==primarySource())return;
  if(!ok||!RushOfflinePolicy.tileValid(candidate.naturalWidth,candidate.naturalHeight)){img.dataset.fallbackAt=String(Date.now());if(window.RushNavDiagnostic)window.RushNavDiagnostic.tile('tileErrors');return;}
  candidate.className=img.className;candidate.alt='';candidate.draggable=false;candidate.style.cssText=img.style.cssText;candidate.style.visibility='visible';candidate.dataset.xyz=key;candidate.dataset.generation=String(generation);candidate.dataset.source=source;candidate.dataset.ready='yes';
  if(img.parentNode!==layer)return;layer.replaceChild(candidate,img);tiles[key]=candidate;if(window.RushNavDiagnostic)window.RushNavDiagnostic.tile('onlineTiles');queueTileDraw();
 }
 candidate.decoding='async';candidate.referrerPolicy='strict-origin-when-cross-origin';candidate.onload=function(){finish(true)};candidate.onerror=function(){finish(false)};probe.timer=setTimeout(function(){finish(false);candidate.removeAttribute('src')},12000);candidate.src=baseTileUrl(z,x,y);
}
function render(){
 if(document.hidden||!host.offsetWidth||!host.offsetHeight)return;
 var renderStarted=performance.now();
 // En el panel clásico mostrar menos etiquetas raster por nivel de zoom.
 // En conducción mantener la cartografía cercana de seguimiento.
 syncPanelZoom();
 checkNetwork();
 var viewW=host.clientWidth,viewH=host.clientHeight;
 if(window.Rush3D&&window.Rush3D.setSuppressed)window.Rush3D.setSuppressed(satelliteMode()||Math.max(viewW,viewH)>1400||!!(window.RushPerformance&&window.RushPerformance.effective()==='economy'));
 var perspective=isPerspective(),area=raster.coverage(viewW,viewH,driveOffset(),following&&live,perspective);
 // A fixed percentage inset clips the rotated short side on wide displays.
 // Size the 2D plane to the entire inverse-rotated viewport.
 {
  var ww=area.width+'px',hh=area.height+'px',ll=((viewW-area.width)/2)+'px',tt=((viewH-area.height)/2)+'px';
  if(layer.style.width!==ww)layer.style.width=ww;if(layer.style.height!==hh)layer.style.height=hh;
  if(layer.style.left!==ll)layer.style.left=ll;if(layer.style.top!==tt)layer.style.top=tt;
  layer.style.right='auto';layer.style.bottom='auto';
 }
 var w=layer.clientWidth,h=layer.clientHeight;
 if(w<15||h<15)return;
 var center=project(current.lat,current.lon),n=numZoom();
 var halfW=perspective?Math.max(w/2,area.halfW):area.halfW,halfH=perspective?Math.max(h/2,area.halfH):area.halfH;
 var minX=Math.floor((center.x-halfW)/tile),maxX=Math.floor((center.x+halfW)/tile);
 var minY=Math.floor((center.y-halfH)/tile),maxY=Math.floor((center.y+halfH)/tile);
 var names=Object.create(null),tNames=Object.create(null),count=0;
 // Pantalla completa: presupuesto adaptativo para evitar zonas vacias.
 var tileLimit=Infinity; // Complete visible plane; larger views use 2D.
 var theme=currentMapTheme()+':'+(offlineMode?'offline':'online')+':'+offlineReady;
 if(renderZoom!==zoom){keepLoaded();renderZoom=zoom;}
 if(lastThemeOnTiles!==theme){
  lastThemeOnTiles=theme;
  resetMapTiles();
 }
 var trafficEpoch=Math.floor(Date.now()/trafficCachePeriod),trafficVisible=trafficReady();
 var cx=Math.floor(center.x/tile),cy=Math.floor(center.y/tile),ahead=following&&live&&motionSpeed>=5?Math.round(bearing/45)*45:NaN,sig=[zoom,minX,maxX,minY,maxY,cx,cy,tileLimit,ahead].join('/');
 if(sig!==gridSignature){gridSignature=sig;gridCells=fluid.cells(center,n,tile,halfW,halfH);gridCells.forEach(function(c){c.d=fluid.priority(c.x,c.y,cx,cy,ahead)});gridCells.sort(function(a,b){return a.d-b.d});}
 for(var cell=0;cell<gridCells.length;cell++){
   var x=gridCells[cell].x,y=gridCells[cell].y;
   var wrapped=((x%n)+n)%n,key=zoom+'/'+wrapped+'/'+y;
   names[key]=true;
   var img=tiles[key];
   var probeNow=Date.now();
   // Keep the loaded fallback visible while probing the preferred source.
   // At most one probe every five seconds across the entire viewport.
   if(img)tryPrimaryProbe(img,key,zoom,wrapped,y,probeNow);
   if(!img){img=takeRetained(key,primarySource());if(img)tiles[key]=img;}
   if(!img){
    img=document.createElement('img');
    img.className='rush-base-tile';
    img.alt='';img.draggable=false;img.decoding='async';
    img.setAttribute('loading','eager');
    img.referrerPolicy='strict-origin-when-cross-origin';
    img.style.transition='none';
    img.dataset.xyz=key;img.dataset.generation=String(tileGeneration);img.dataset.source=primarySource();img.style.visibility='hidden';img.style.zIndex='1';
    img.onload=function(){if(tiles[this.dataset.xyz]!==this)return;delete this.dataset.loadAt;if(!RushOfflinePolicy.tileValid(this.naturalWidth,this.naturalHeight)){if(window.RushNavDiagnostic)window.RushNavDiagnostic.tile('invalidTiles');this.onerror();return}if(window.RushNavDiagnostic)window.RushNavDiagnostic.tile(this.dataset.source==='offline'?'localTiles':'onlineTiles');this.dataset.ready='yes';delete this.dataset.attempt;delete this.dataset.retryAt;if(this.dataset.fallback)this.dataset.fallbackAt=String(Date.now());else delete this.dataset.fallbackAt;this.style.visibility='visible';queueTileDraw()};
    img.onerror=function(){
       if(tiles[this.dataset.xyz]!==this)return;
       delete this.dataset.loadAt;
       if(window.RushNavDiagnostic)window.RushNavDiagnostic.tile('tileErrors');
       this.dataset.ready='no';this.style.visibility='hidden';
       var next=window.RushNavGeometry?window.RushNavGeometry.nextTileSource(this.dataset.source,offlineAvailable,offlineMode):((this.dataset.source==='tomtom'||this.dataset.source==='satellite')&&!offlineMode?'osm':offlineAvailable&&this.dataset.source!=='offline'?'offline':null);
       if(next){this.dataset.source=next;this.dataset.fallback=next;this.dataset.loadAt=String(Date.now());var xyz=this.dataset.xyz.split('/').map(Number);this.src=sourceUrl(next,xyz[0],xyz[1],xyz[2]);}
       else {var attempt=(Number(this.dataset.attempt)||0)+1;this.dataset.attempt=String(attempt);this.dataset.retryAt=String(Date.now()+RushOfflinePolicy.tileDelay(attempt));}
       lastMapError=Date.now();queueTileDraw();
     };
     tiles[key]=img;layer.appendChild(img);
    img.dataset.loadAt=String(Date.now());img.src=baseTileUrl(zoom,wrapped,y);
   }else{
    img.style.transition='none';
   }
   if(img.dataset.ready!=='yes'&&img.dataset.loadAt&&Date.now()-Number(img.dataset.loadAt)>=12000){img.onerror();}
   if(img.dataset.retryAt&&Date.now()>=Number(img.dataset.retryAt)){if(window.RushNavDiagnostic)window.RushNavDiagnostic.tile('tileRetries');delete img.dataset.retryAt;delete img.dataset.fallback;delete img.dataset.fallbackAt;img.dataset.source=primarySource();img.dataset.loadAt=String(Date.now());img.src=baseTileUrl(zoom,wrapped,y);}
   var px=Math.round(x*tile-center.x+w/2)+'px',py=Math.round(y*tile-center.y+h/2)+'px';
    img.style.width=(tile+2)+'px';img.style.height=(tile+2)+'px';
   if(img.style.left!==px)img.style.left=px;if(img.style.top!==py)img.style.top=py;
   if(mapProvider==='hybrid'&&!offlineMode&&hasInternet&&img.dataset.ready==='yes'&&img.dataset.source==='satellite'){
     var hkey='hybrid/'+trafficEpoch+'/'+key;tNames[hkey]=true;
     var hybrid=trafficTiles[hkey];
     if(!hybrid){
      hybrid=document.createElement('img');hybrid.className='rush-hybrid-tile';hybrid.alt='';hybrid.draggable=false;hybrid.decoding='async';
      hybrid.style.cssText='position:absolute;visibility:hidden;pointer-events:none;z-index:1';
      hybrid.onload=function(){if(!this.isConnected)return;if(RushOfflinePolicy.tileValid(this.naturalWidth,this.naturalHeight)){this.dataset.ready='yes';this.style.visibility='visible';queueTileDraw()}};
      hybrid.onerror=function(){if(!this.isConnected)return;this.dataset.ready='no';this.style.visibility='hidden';queueTileDraw()};
      trafficTiles[hkey]=hybrid;layer.appendChild(hybrid);hybrid.src=sourceUrl('hybrid',zoom,wrapped,y);
     }
     hybrid.style.left=px;hybrid.style.top=py;hybrid.style.width=tile+'px';hybrid.style.height=tile+'px';
    }
    if(trafficVisible&&img.dataset.ready==='yes'&&(img.dataset.source==='tomtom'||img.dataset.source==='satellite')){
    ['flow','incidents'].forEach(function(type){
     var tkey=type+'/'+trafficEpoch+'/'+key;
     tNames[tkey]=true;
     var overlay=trafficTiles[tkey];
     if(!overlay){
      overlay=document.createElement('img');
      overlay.className=type==='flow'?'rush-traffic-flow':'rush-traffic-incidents';
      overlay.alt='';
      overlay.decoding='async';overlay.draggable=false;
      overlay.referrerPolicy='strict-origin-when-cross-origin';
      overlay.style.transition='none';
      overlay.style.pointerEvents='none';
      overlay.onload=function(){
       if(!this.isConnected)return;
       lastTrafficSuccess=Date.now();trafficStatus();
      };
      overlay.onerror=function(){
       if(!this.isConnected)return;
       lastTrafficError=Date.now();trafficErrorCount++;trafficStatus();
       this.style.visibility='hidden';
      };
      overlay.src=trafficTileUrl(type,zoom,wrapped,y);
      trafficTiles[tkey]=overlay;layer.appendChild(overlay);
     }else{
      overlay.style.transition='none';
     }
     if(overlay.style.left!==px)overlay.style.left=px;if(overlay.style.top!==py)overlay.style.top=py;
    });
   }
   count++;
 }
 Object.keys(tiles).forEach(function(key){
  if(!names[key]){retain(tiles[key]);delete tiles[key]}
 });
 Object.keys(trafficTiles).forEach(function(key){
  if(!tNames[key]){trafficTiles[key].remove();delete trafficTiles[key]}
 });
 positionRetained(center,w,h);drawParents(center,w,h);
  hybridTotal=Object.keys(trafficTiles).filter(function(k){return k.indexOf('hybrid/')===0}).length;
  hybridReady=Object.keys(trafficTiles).filter(function(k){return k.indexOf('hybrid/')===0&&trafficTiles[k].dataset.ready==='yes'}).length;
  paintRaster(w,h);
 coverageTotal=Object.keys(names).length;coverageReady=Object.keys(names).filter(function(k){return tiles[k]&&tiles[k].dataset.ready==='yes'&&tiles[k].naturalWidth>0}).length;
 if(coverageTotal&&coverageReady===coverageTotal)dropRetained();
 var coverage=mapsPro.coverage(tiles,retained,parents);
 var visibleRetained=coverage.backup>0||parentReady>0||retained.some(function(img){return img.style.visibility!=='hidden'});
 host.classList.toggle('home-map-has-tiles',coverageReady>0||visibleRetained);
 host.classList.toggle('rush-map-incomplete',coverageTotal===0||coverageReady<coverageTotal);
 var diagnostic=document.getElementById('rushOfflineCoverage');if(diagnostic){var localCount=Object.keys(names).filter(function(k){return tiles[k]&&tiles[k].dataset.ready==='yes'&&tiles[k].dataset.source==='offline'}).length;setText(diagnostic,(offlineMode?'Modo local':'Modo online')+' · BD '+(offlineReady?'lista':offlineAvailable?'preparando/no disponible':'ausente')+' · '+coverageReady+'/'+coverageTotal+' teselas cargadas · '+localCount+' locales · '+coverage.backup+' sectores con respaldo · '+Math.max(0,coverageTotal-coverage.covered)+' sin cobertura confirmada');}
 var loading=document.getElementById('rushMapCoverage');if(loading){loading.hidden=coverageTotal>0&&coverageReady===coverageTotal;setText(loading,parentReady?'Mapa local de menor detalle · actualizando…':coverageReady||visibleRetained?'Actualizando cartografía…':'Cartografía no disponible · comprobando conexión');}
 host.classList.toggle('rush-stable-route',routeCoords.length>=2);
 if(window.Rush3D&&routeCoords.length<2){
  layer.style.transform=window.Rush3D.cameraTransform(visualBearing,driveOffset(),following,live);
 }else{
  layer.style.transform=following&&live?
    (fluid?fluid.transform(visualBearing,driveOffset(),0,0):'translate3d(0,'+driveOffset()+'px,0) rotate('+(-visualBearing)+'deg)'):'none';
 }
 drawRoute(center,w,h);routeCutDirty=false;
 if(window.Rush3D&&routeCoords.length<2)window.Rush3D.update(current.lat,current.lon,zoom,project,w,h,live);
 drawMarker();
 setStatus();
 trafficStatus();
 mapRenderFault=false;lastDraw=Date.now();
 lastRenderedCenter={lat:current.lat,lon:current.lon};
 anchor={x:center.x,y:center.y,zoom:zoom,w:w,h:h,vw:viewW,vh:viewH,offset:driveOffset(),following:following,live:live,perspective:perspective,now:performance.now(),generation:geometryGeneration};
 heavyFrames++;heavyMs+=Math.max(0,performance.now()-renderStarted);
}
function drawRoute(center,w,h){
 if(!routeSvg||!routeLine||!routeShadow||!routeDestination)return;
 if(routeCoords.length<2){
  routeSvg.setAttribute('hidden','');
  routeLine.setAttribute('d','');routeShadow.setAttribute('d','');
  routeDestination.style.display='none';return;
 }
 // Todos los segmentos que cruzan la ventana del mapa se proyectan
 // con la MISMA matriz Mercator que las teselas. Ya NO se salta 1 de
 // cada N puntos: eso trazaba cuerdas sobre curvas de la carretera.
 // Los segmentos fuera de pantalla no se dibujan: menos trabajo en TBox.
 routeSvg.removeAttribute('hidden');
 routeSvg.setAttribute('viewBox','0 0 '+w+' '+h);
 var margin=160,lastVisible=false,path='',previous=null;
 projectedRoute();
 var left=center.x-w/2-margin,right=center.x+w/2+margin,top=center.y-h/2-margin,bottom=center.y+h/2+margin;
 for(var ch=0;ch<routeChunks.length;ch++){
  var chunk=routeChunks[ch];
  if(chunk.last<routeCut.index)continue;
  if(chunk.maxX<left||chunk.minX>right||chunk.maxY<top||chunk.minY>bottom){lastVisible=false;continue;}
  var first=Math.max(chunk.first,routeCut.index),before=routeProjection[first-1];
  if(first===routeCut.index&&routeCut.fraction>0){var after=routeProjection[first],t=routeCut.fraction;before={x:before.x+(after.x-before.x)*t,y:before.y+(after.y-before.y)*t}}
  previous={x:before.x-center.x+w/2,y:before.y-center.y+h/2};
 for(var i=first;i<=chunk.last;i++){
  var pt=routeProjection[i];
  var cur={x:pt.x-center.x+w/2,y:pt.y-center.y+h/2};
  if(previous){
   var intersects=Math.max(previous.x,cur.x)>=-margin &&
       Math.min(previous.x,cur.x)<=w+margin &&
       Math.max(previous.y,cur.y)>=-margin &&
       Math.min(previous.y,cur.y)<=h+margin;
   if(intersects&&!(i===routeCut.index&&routeCut.fraction===1)){
    if(!lastVisible)path+='M'+previous.x.toFixed(1)+' '+previous.y.toFixed(1);
    path+='L'+cur.x.toFixed(1)+' '+cur.y.toFixed(1);
   }
   lastVisible=intersects&&!(i===routeCut.index&&routeCut.fraction===1);
  }
  previous=cur;
 }
 }
 drawAlternates(center,w,h);
 routeShadow.setAttribute('d',path);
 routeLine.setAttribute('d',path);
 var end=routeProjection[routeProjection.length-1];
 routeDestination.style.display='';
 routeDestination.setAttribute('cx',(end.x-center.x+w/2).toFixed(1));
 routeDestination.setAttribute('cy',(end.y-center.y+h/2).toFixed(1));
  drawTrafficEvent(center,w,h);
}
function setRoute(points){
 setTrafficEvent(null);
 geometryGeneration++;routeCutDirty=false;routeProjectionZoom=-1;routeCoords=[];routeCut={index:1,fraction:0};routeCutMeters=0;
 if(Array.isArray(points))points.forEach(function(c){
  if(!Array.isArray(c)||c.length<2)return;
  var lon=Number(c[0]),lat=Number(c[1]);
  if(valid(lat,lon))routeCoords.push({lat:lat,lon:lon});
 });
 queueDraw();
}
function setRouteProgress(cum,along){
 if(!Array.isArray(cum)||cum.length!==routeCoords.length)return;
 var next=fluid.progressCut(cum,along,routeCutMeters);if(next===null)return;
 routeCutMeters=next;routeCut=fluid.cut(cum,next);routeCutDirty=true;queueVisual();
}
function clearRoute(){setTrafficEvent(null);geometryGeneration++;routeCutDirty=false;routeCut={index:1,fraction:0};routeCutMeters=0;setManeuverDistance(Infinity);routeProjectionZoom=-1;routeProjection=[];routeChunks=[];routeCoords=[];setAlternates([]);queueDraw()}
function drawMarker(){
 if(!live||!position){marker.hidden=true;return;}
 var p=project(position.lat,position.lon),c=project(current.lat,current.lon);
 var dx=p.x-c.x,dy=p.y-c.y;
 if(following){dx=0;dy=0}
 else{
  if(dx>host.clientWidth/2+40||dx< -host.clientWidth/2-40||
     dy>host.clientHeight/2+40||dy< -host.clientHeight/2-40){
    marker.hidden=true;return;
  }
 }
 marker.hidden=false;
 marker.style.left='calc(50% + '+Math.round(dx)+'px)';
 marker.style.top='calc(50% + '+Math.round(dy+(following?driveOffset():0))+'px)';
 var rotation=following?'0deg':bearing+'deg';
 marker.style.transform='translate(-50%,-50%) rotate('+rotation+')';
}
function visualOnly(){
 if(!fluid||!anchor||mapRenderFault||anchor.generation!==geometryGeneration)return false;
 var p=project(current.lat,current.lon),f={x:p.x,y:p.y,zoom:zoom,w:layer.clientWidth,h:layer.clientHeight,vw:host.clientWidth,vh:host.clientHeight,offset:driveOffset(),following:following,live:live,perspective:isPerspective(),now:performance.now()};
 if(!fluid.canReuse(anchor,f))return false;
 if(routeCutDirty){drawRoute({x:anchor.x,y:anchor.y},anchor.w,anchor.h);routeCutDirty=false;}
 var transform=fluid.transform(visualBearing,f.offset,anchor.x-p.x,anchor.y-p.y);
 if(layer.style.transform!==transform)layer.style.transform=transform;
 visualFrames++;return true;
}
function scheduleFrame(force){
 if(document.hidden||!host.offsetWidth||!host.offsetHeight)return;
 forcePending=forcePending||force;if(drawQueued)return;
 drawQueued=true;var queuedAt=performance.now();
 drawFrame=requestAnimationFrame(function(){drawFrame=0;drawQueued=false;var full=forcePending;forcePending=false;if(document.hidden||!host.offsetWidth||!host.offsetHeight)return;var started=performance.now(),kind='visual';try{if(full||!visualOnly()){kind='full';render()}}catch(e){kind='error';anchor=null;if(window.RushRecovery)window.RushRecovery.event('map_render_error',0);mapRenderFault=true;}finally{var work=performance.now()-started;frameBudget.add(started-queuedAt,work);if(window.RushNavDiagnostic)window.RushNavDiagnostic.frame(started-queuedAt,work,kind)}});
}
function queueDraw(){if(tileDrawTimer){clearTimeout(tileDrawTimer);tileDrawTimer=0}scheduleFrame(true)}
// Coalesce asynchronous tile callbacks; loaded images appear immediately.
function queueTileDraw(){if(document.hidden||tileDrawTimer)return;var p=window.RushPerformance;tileDrawTimer=setTimeout(function(){tileDrawTimer=0;queueDraw()},window.RushSystemPerformance.tileBatchMs(p&&p.effective()==='economy'));}
function queueVisual(){scheduleFrame(false)}
function getBearing(){return bearing}
function setPosition(lat,lon,acc){
 if(!valid(lat,lon))return;
 if(Number.isFinite(acc)&&acc>1000)return;
 var now=Date.now();
 if(previousPositionAt){var interval=now-previousPositionAt;if(interval>=180&&interval<=2500)fixInterval=fixInterval*.65+interval*.35;}
 previousPositionAt=now;
 if(previousFix) {
  var dLat=(lat-previousFix.lat)*111320;
  var dLon=(lon-previousFix.lon)*111320*Math.cos(lat*Math.PI/180);
  if(Math.hypot(dLat,dLon)>3) lastActualMoveAt=Date.now();
 } else lastActualMoveAt=Date.now();
 previousFix={lat:lat,lon:lon};
 // Si se exploró el mapa durante un viaje, volver al seguimiento automático.
 if(!following&&motionSpeed>8&&lastManualPanAt &&
       Date.now()-lastManualPanAt>12000)activateFollow();
 var firstFix=!live;
 position={lat:lat,lon:lon};
 live=true;accuracy=Number.isFinite(acc)&&acc>=0?acc:null;lastGpsAt=Date.now();
 if(following){
  var hint=window.RushHomeNavigation&&window.RushHomeNavigation.visualPosition?window.RushHomeNavigation.visualPosition(lat,lon,acc):null;
  var target=hint||position;
  if(firstFix){centerMotion=null;current={lat:target.lat,lon:target.lon};queueDraw()}
  else followSmoothly(target.lat,target.lon);
 }else if(Date.now()-lastDraw>4500)queueDraw();
 else{drawMarker();setStatus()}
}
function setManeuverDistance(distance,type){
 if(!autoZoom||!following||mapStyle!=='drive')return;
 var target=window.RushSmartDriving.zoomFor(distance,motionSpeed,type,zoom,turnNear),now=Date.now();
 if(target!==null){turnNear=true;if(target>zoom&&(now-lastAutoZoomAt>=3500||distance<75)){zoom=target;lastAutoZoomAt=now;queueDraw()}}
 else if(turnNear&&(!Number.isFinite(distance)||now-lastAutoZoomAt>=6000)){
  turnNear=false;var next=motionSpeed>=85?16:motionSpeed>=50?17:18;
  if(next!==zoom){zoom=next;lastAutoZoomAt=now;queueDraw()}
 }
}
function setHeading(heading,speed){
 motionSpeed=Number.isFinite(speed)?Math.max(0,speed):0;
 // Cambiar nivel con histéresis evita tirones en autopista cuando
 // la velocidad oscila alrededor de 50 u 85 km/h.
 if(autoZoom && mapStyle==='drive' && following && live && !turnNear){
  var target=zoom;
  if(zoom===16&&motionSpeed<72)target=17;
  else if(zoom===17&&motionSpeed>100)target=16;
  else if(zoom===17&&motionSpeed<37)target=18;
  else if(zoom===18&&motionSpeed>57)target=17;
  if(target!==zoom && Date.now()-lastAutoZoomAt>25000){
   zoom=target;lastAutoZoomAt=Date.now();queueDraw();
  }
 }
 // El rumbo RMC es course-over-ground, no el giro del volante: cuando
 // el vehículo está parado puede variar aleatoriamente. Evitar ese ruido.
 if(!Number.isFinite(heading)||motionSpeed<3.5)return;
 var next=(heading+360)%360;
 var delta=((next-bearing+540)%360)-180; // -180..180
 if(Math.abs(delta)<0.75)return;
 bearing=next;
 // visualBearing+=delta se sustituye por giro interpolado de arco mínimo.
 var target=visualBearing+(fluid?fluid.shortest(visualBearing,next):(((next-(visualBearing%360)+540)%360+360)%360-180));
 bearingMotion={from:visualBearing,to:target,start:performance.now(),duration:clamp(fixInterval*.55,180,550)};
 if(document.hidden){visualBearing=target;bearingMotion=null}else if(!bearingFrame)bearingFrame=requestAnimationFrame(animateBearing);
 lastDirectionAt=Date.now();
 queueVisual();
}
function activateFollow(){
 following=true;
 autoZoom=mapStyle==='drive';
 if(autoZoom)zoom=motionSpeed>=85?16:motionSpeed>=50?17:18;
 else zoom=15;
 centerMotion=null;if(position)current={lat:position.lat,lon:position.lon};
 followButton.textContent='➤';followButton.title='GPS: siguiendo vehículo';
 followButton.setAttribute('aria-pressed','true');
 queueDraw();
}
function freeMove(){
 lastManualPanAt=Date.now();
 if(!following)return;
 following=false;centerMotion=null;layer.style.transform='none';
 followButton.textContent='◎';followButton.title='Reanudar seguimiento GPS';
 followButton.setAttribute('aria-pressed','false');
}
function setStyle(mode){
 mapStyle=mode==='classic'?'classic':'drive';
 try{localStorage.setItem('rush_map_style',mapStyle)}catch(e){}
 host.classList.toggle('rush-map-drive',mapStyle==='drive');
 autoZoom=mapStyle==='drive';
 zoom=mapStyle==='drive'?(motionSpeed>=85?16:motionSpeed>=50?17:18):15;
 centerMotion=null;if(following&&position)current={lat:position.lat,lon:position.lon};
 if(document.getElementById('mapStyleDrive'))
  document.getElementById('mapStyleDrive').setAttribute('aria-pressed',
    mapStyle==='drive'?'true':'false');
 if(document.getElementById('mapStyleClassic'))
  document.getElementById('mapStyleClassic').setAttribute('aria-pressed',
    mapStyle==='classic'?'true':'false');
 setStatus();queueDraw();
}
function scaleZoom(change){
 // Zoom manual conservado hasta pulsar de nuevo 'Conduciendo'.
 autoZoom=false;
 zoom=clamp(zoom+change,13,19);
 queueDraw();
}
function changeCenter(dx,dy){
 var factor=window.Rush3D&&routeCoords.length<2?window.Rush3D.inputScale():{x:1,y:1};
 dx*=factor.x;dy*=factor.y;
 var center=project(current.lat,current.lon),angle=following&&live?bearing*Math.PI/180:0;
 var mx=dx*Math.cos(angle)-dy*Math.sin(angle);
 var my=dx*Math.sin(angle)+dy*Math.cos(angle);
 current=unproject(center.x-mx,center.y-my);
 queueDraw();
}
function pointerStart(event){
 if(event.button!==undefined&&event.button!==0)return;
 if(activePointer!==null)return;
 longTriggered=false;
 activePointer={id:event.pointerId,x:event.clientX,y:event.clientY,lastX:event.clientX,lastY:event.clientY,moved:false};
 if(surface.setPointerCapture)surface.setPointerCapture(event.pointerId);
 // Pulsación larga con vehículo detenido selecciona destino sin abrir otra pantalla.
 longTimer=setTimeout(function(){
  if(!activePointer||activePointer.moved||motionSpeed>5||!window.RushHomeNavigation)return;
  var rect=host.getBoundingClientRect();
  var dx=activePointer.x-rect.left-rect.width/2,
      dy=activePointer.y-rect.top-rect.height/2-driveOffset();
  var factor=window.Rush3D&&routeCoords.length<2?window.Rush3D.inputScale():{x:1,y:1};
  dx*=factor.x;dy*=factor.y;
  var radians=following&&live?bearing*Math.PI/180:0;
  var x=dx*Math.cos(radians)-dy*Math.sin(radians);
  var y=dx*Math.sin(radians)+dy*Math.cos(radians);
  var c=project(current.lat,current.lon),pos=unproject(c.x+x,c.y+y);
  longTriggered=true;
  window.RushHomeNavigation.pickCoordinate(pos.lat,pos.lon);
 },780);
}
function pointerMove(event){
 if(!activePointer||activePointer.id!==event.pointerId)return;
 var dx=event.clientX-activePointer.lastX,dy=event.clientY-activePointer.lastY;
 activePointer.lastX=event.clientX;activePointer.lastY=event.clientY;
 if(Math.abs(event.clientX-activePointer.x)+Math.abs(event.clientY-activePointer.y)>7){
  if(longTimer!==null){clearTimeout(longTimer);longTimer=null}
  activePointer.moved=true;
  freeMove();
  changeCenter(dx,dy);
 }
 if(event.cancelable)event.preventDefault();
}
function pointerEnd(event){
 if(!activePointer||activePointer.id!==event.pointerId)return;
 var moved=activePointer.moved;
 activePointer=null;
 if(longTimer!==null){clearTimeout(longTimer);longTimer=null}
 if(longTriggered){longTriggered=false;return}
 if(moved){queueDraw();return}
 var now=Date.now();
 if(now-lastTouch<360)scaleZoom(1);
 lastTouch=now;
}
surface.addEventListener('pointerdown',pointerStart);
surface.addEventListener('pointermove',pointerMove);
surface.addEventListener('pointerup',pointerEnd);
surface.addEventListener('pointercancel',pointerEnd);
surface.addEventListener('wheel',function(e){
 if(e.cancelable)e.preventDefault();
 scaleZoom(e.deltaY<0?1:-1);
},{passive:false});
surface.addEventListener('keydown',function(e){
 var movement=55;
 if(e.key==='ArrowLeft'){freeMove();changeCenter(movement,0);e.preventDefault()}
 if(e.key==='ArrowRight'){freeMove();changeCenter(-movement,0);e.preventDefault()}
 if(e.key==='ArrowUp'){freeMove();changeCenter(0,movement);e.preventDefault()}
 if(e.key==='ArrowDown'){freeMove();changeCenter(0,-movement);e.preventDefault()}
 if(e.key==='+'||e.key==='='){scaleZoom(1);e.preventDefault()}
 if(e.key==='-'){scaleZoom(-1);e.preventDefault()}
});
followButton.addEventListener('click',activateFollow);
if(trafficButton)trafficButton.addEventListener('click',function(){
 if(!validTomtomKey()){
  if(host.classList.contains('rush-map-fullscreen')&&
     typeof window.rushCloseFullMap==='function')window.rushCloseFullMap();
  var st=document.getElementById('cartoTomtomStatus');
  if(st)st.textContent='Configura tu clave TomTom en Ajustes antes de activar tráfico.';
  var settings=document.getElementById('settingsPanel');
  if(settings)settings.hidden=false;
  return;
 }
 configureCartography({traffic:!trafficEnabled});
});
var styleDriveButton=document.getElementById('mapStyleDrive');
var styleClassicButton=document.getElementById('mapStyleClassic');
if(styleDriveButton)styleDriveButton.addEventListener('click',function(){setStyle('drive')});
if(styleClassicButton)styleClassicButton.addEventListener('click',function(){setStyle('classic')});
if(styleDriveButton)styleDriveButton.setAttribute('aria-pressed',
  mapStyle==='drive'?'true':'false');
if(styleClassicButton)styleClassicButton.setAttribute('aria-pressed',
  mapStyle==='classic'?'true':'false');
zoomIn.addEventListener('click',function(){scaleZoom(1)});
zoomOut.addEventListener('click',function(){scaleZoom(-1)});
document.addEventListener('visibilitychange',function(){
 if(document.hidden){
  frameBudget.resetWindow();cancelPrimaryProbe();clearParents();if(tileDrawTimer){clearTimeout(tileDrawTimer);tileDrawTimer=0}
  if(drawFrame)cancelAnimationFrame(drawFrame);drawFrame=0;drawQueued=false;forcePending=false;anchor=null;
  if(centerMotionFrame)cancelAnimationFrame(centerMotionFrame);centerMotionFrame=0;centerMotion=null;
  if(bearingFrame)cancelAnimationFrame(bearingFrame);bearingFrame=0;bearingMotion=null;
 }else{
  if(following&&position)current={lat:position.lat,lon:position.lon};
  visualBearing=bearing;lastNetworkCheck=0;queueDraw();
 }
});
window.addEventListener('resize',queueDraw);
if(typeof ResizeObserver==='function')new ResizeObserver(queueDraw).observe(host);

window.RushHomeMap={
 setPosition:setPosition,setHeading:setHeading,follow:activateFollow,
 setRoute:setRoute,setTrafficEvent:setTrafficEvent,setRouteProgress:setRouteProgress,setAlternates:setAlternates,clearRoute:clearRoute,setManeuverDistance:setManeuverDistance,
 setDiagnostics:setDiagnostics,setExternalActive:setExternalActive,
 zoomIn:function(){scaleZoom(1)},zoomOut:function(){scaleZoom(-1)},
 refresh:queueDraw,
 performanceStats:function(){return {full:heavyFrames,visual:visualFrames,meanRenderMs:heavyFrames?heavyMs/heavyFrames:0,reused:tileReuses,adaptiveSlow:frameBudget.slow,intervalMs:frameMs(),parentReady:parentReady}},
 recoveryStats:function(){
  if(!host.offsetWidth||!host.offsetHeight||document.hidden)return {ready:-1,total:-1,visible:false,fault:false};
  var keys=Object.keys(tiles),ready=keys.filter(function(k){return tiles[k].dataset.ready==='yes'&&tiles[k].naturalWidth>0}).length;
  var coverage=mapsPro.coverage(tiles,retained,parents);return {ready:ready,total:keys.length,covered:coverage.covered,retained:coverage.backup,visible:true,fault:mapRenderFault};
 },
 recoverLayer:function(){
  // Preserve successful base rasters; replace failed/pending requests only.
  anchor=null;gridSignature='';Object.keys(tiles).forEach(function(k){var el=tiles[k];if(mapsPro.recoverable(el,Date.now())){el.onload=null;el.onerror=null;el.remove();delete tiles[k]}});Object.keys(trafficTiles).forEach(function(k){var el=trafficTiles[k];el.onload=null;el.onerror=null;el.remove();delete trafficTiles[k]});auditRaster();queueDraw();
 },
 isFollowing:function(){return following},
 getBearing:getBearing,
 getZoom:function(){return zoom},
 getStyle:function(){return mapStyle},setStyle:setStyle,
 configureCartography:configureCartography,getCartography:getCartography
};
// Visible desde el inicio, sin fingir que el vehículo se encuentra aquí.
followButton.textContent='➤';followButton.title='GPS: siguiendo vehículo';
followButton.setAttribute('aria-pressed','true');
trafficStatus();
queueDraw();
setInterval(function(){
 if(!document.hidden&&host.offsetWidth){
  if(live)setStatus();
  frameBudget.sample();expireRetained();trimSpareRasters();auditRaster();
  if(mapRenderFault&&Date.now()-lastFaultRetryAt>=15000){lastFaultRetryAt=Date.now();queueDraw();}
  // Repintar cada 30 s solo si hay tráfico visible y el mapa está en pantalla;
  // los mosaicos se actualizan con una ventana temporal de tres minutos.
  if((Object.keys(tiles).some(function(k){var d=tiles[k].dataset,now=Date.now();return (d.retryAt&&now>=Number(d.retryAt))||(d.ready!=='yes'&&d.loadAt&&now-Number(d.loadAt)>=1500)||fluid.fallbackProbe(d,offlineMode,hasInternet,primarySource(),now,lastPrimaryProbe)})||((trafficReady()||mapProvider==='hybrid'&&!offlineMode)&&Date.now()-lastDraw>=30000))&&document.visibilityState!=='hidden')queueDraw();
  if(currentMapTheme()+':'+(offlineMode?'offline':'online')+':'+offlineReady!==lastThemeOnTiles)queueDraw();
 }
},5000);
// Cambiar entre fuentes raster online y locales cuando se va la señal 4G.
setInterval(function(){
 if(document.hidden||!host.offsetWidth)return;
 var before=offlineMode,wasReady=offlineReady,wasOnline=hasInternet;
 lastNetworkCheck=0;checkNetwork();
 if(before!==offlineMode||wasReady!==offlineReady||wasOnline!==hasInternet)queueDraw();
},3000);
})();
