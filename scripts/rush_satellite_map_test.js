const assert=require('assert'),P=require('../app/src/main/assets/rush_raster_policy.js'),g=require('../app/src/main/assets/nav_geometry.js'),f=require('../app/src/main/assets/rush_fluid_map.js');
const k='TEST_KEY_NOT_REAL_123';
assert.equal(P.normalize('satellite',''),'osm');assert.equal(P.normalize('hybrid',k),'hybrid');
assert.equal(P.primary('hybrid',false),'satellite');assert.equal(P.primary('satellite',true),'offline');
assert.equal(P.tileUrl('satellite',18,10,11,k,'dark'),'https://api.tomtom.com/maps/orbis/display/satellite/tile/18/10/11?apiVersion=2&key='+k);
assert(P.tileUrl('hybrid',18,10,11,k,'dark').includes('/map/1/tile/hybrid/night/'));
assert(P.tileUrl('hybrid',18,10,11,k,'light').includes('/map/1/tile/hybrid/main/'));
assert(!P.tileUrl('satellite',20,10,11,k,'dark'));assert(!P.tileUrl('satellite',18,10,11,'','dark'));
assert(P.tileUrl('offline',18,10,11,k,'dark').startsWith('https://rush-offline.local/'));
assert(!P.tileUrl('osm',18,10,11,k,'dark').includes(k));
assert.equal(g.nextTileSource('satellite',true,false),'osm');assert.equal(g.nextTileSource('osm',true,false),'offline');
for(const [w,h] of [[800,480],[1024,600],[1280,720]]){let o=Math.round(h*.115),p=P.coverage(w,h,o,true,true),c=P.coverage(w,h,o,true,false);assert(p.halfW>=c.halfW&&p.halfH>=c.halfH);assert.equal(p.width,p.height);assert(f.cells({x:100000,y:100000},1000,256,p.halfW,p.halfH).length>0);}
const draw=[],ctx={canvas:{width:800,height:480},setTransform(){},fillRect(){draw.push('bg')},drawImage(el){draw.push(el.id)}};
const image=(id,ready='yes',visibility='visible')=>({id,dataset:{ready},naturalWidth:256,naturalHeight:256,style:{left:'0px',top:'0px',width:'258px',height:'258px',visibility},classList:{contains:c=>id==='label'&&c==='rush-hybrid-tile'}});
assert(P.paint(ctx,800,480,{p:image('parent')},[image('retained')],{a:image('active'),b:image('invalid','no')},{h:image('label'),t:image('traffic')},false));
assert.deepEqual(draw,['bg','parent','retained','active','label']);
console.log('Satellite policy: licensed endpoint construction, no key leaked to OSM/offline, fallback, complete coverage and raster paint order passed');
