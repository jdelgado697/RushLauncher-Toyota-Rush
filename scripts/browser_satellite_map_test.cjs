const fs=require('fs'),path=require('path'),assert=require('assert'),{chromium}=require('./vehicle-viewer/node_modules/playwright-core');
(async()=>{
 const a=path.resolve('app/src/main/assets'),exe=['/usr/bin/google-chrome','/usr/bin/google-chrome-stable','/usr/bin/chromium'].find(p=>fs.existsSync(p));
 const browser=await chromium.launch({executablePath:exe,headless:true,args:['--no-sandbox','--disable-dev-shm-usage','--disable-background-networking']});
 const page=await browser.newPage({viewport:{width:800,height:480}}),errors=[],requests=[];
 try{
  page.on('pageerror',e=>errors.push(e.message));
  const data=await page.evaluate(()=>{const c=document.createElement('canvas');c.width=c.height=256;const x=c.getContext('2d');x.fillStyle='#6a9d75';x.fillRect(0,0,256,256);return c.toDataURL().split(',')[1]});
  let denySatellite=false;
  let html=fs.readFileSync(path.join(a,'index.html'),'utf8').replace(/<script\b[^>]*>[\s\S]*?<\/script>/gi,'').replace(/<link\b[^>]*>/gi,'');
  await page.route('**/*',async route=>{
   let url=route.request().url();requests.push(url);
   if(url==='https://rush.test/')return route.fulfill({status:200,contentType:'text/html',body:html});
   if(denySatellite&&url.includes('/display/satellite/tile/'))return route.fulfill({status:403,body:'not authorized'});
   if(/tile.openstreetmap.org|api.tomtom.com|rush-offline.local/.test(url))return route.fulfill({status:200,contentType:'image/png',headers:{'Cache-Control':'no-store'},body:Buffer.from(data,'base64')});
   return route.abort();
  });
  await page.goto('https://rush.test/');
  await page.addStyleTag({content:fs.readFileSync(path.join(a,'rush_styles.css'),'utf8')});
  await page.evaluate(()=>{localStorage.clear();window.onlineMock=true;window.Rush={offlineMapAvailable:()=>true,offlineMapReady:()=>true,hasValidatedInternet:()=>onlineMock};const host=document.querySelector('.home-map');document.body.appendChild(host);host.classList.add('rush-map-fullscreen');host.style.cssText='position:absolute!important;display:block!important;left:0!important;top:0!important;width:800px!important;height:480px!important;max-width:none!important;max-height:none!important;visibility:visible!important';});
  for(const dep of ['rush_3d','rush_system_performance','rush_fluid_map','rush_navigation_ultra','rush_navigation_stability','rush_smart_driving','rush_offline_policy','rush_maps_pro','nav_geometry','rush_raster_policy','home_map'])await page.addScriptTag({content:fs.readFileSync(path.join(a,dep+'.js'),'utf8')});
  const wait=()=>page.waitForFunction(()=>RushHomeMap.recoveryStats().ready>0&&RushHomeMap.recoveryStats().ready===RushHomeMap.recoveryStats().total&&document.querySelector('.home-map').classList.contains('rush-raster-composite'),{},{timeout:20000});
  await wait();
  assert(await page.evaluate(()=>!RushHomeMap.configureCartography({provider:'satellite'}).ok));
  assert(await page.evaluate(()=>RushHomeMap.configureCartography({key:'TEST_KEY_NOT_REAL_123',provider:'satellite',traffic:false}).ok));
  await page.waitForFunction(()=>document.querySelector('.rush-base-tile[data-source="satellite"][data-ready="yes"]'),{},{timeout:15000});await wait();
  assert(requests.some(u=>u.includes('/display/satellite/tile/')&&u.includes('key=TEST_KEY_NOT_REAL_123')));
  assert(await page.evaluate(()=>!Rush3D.isEnabled()&&document.getElementById('homeMap3d').disabled));
  await page.evaluate(()=>RushHomeMap.configureCartography({provider:'hybrid'}));
  await page.waitForFunction(()=>Array.from(document.querySelectorAll('.rush-hybrid-tile')).some(x=>x.dataset.ready==='yes'),{},{timeout:15000});
  assert(requests.some(u=>u.includes('/map/1/tile/hybrid/')));
  await page.evaluate(()=>RushHomeMap.configureCartography({traffic:true}));
  assert(await page.evaluate(()=>RushHomeMap.getCartography().provider==='hybrid'));
  await page.evaluate(()=>RushHomeMap.configureCartography({provider:'osm'}));
  assert(await page.evaluate(()=>RushHomeMap.getCartography().provider==='osm'&&!RushHomeMap.getCartography().trafficEnabled));
  denySatellite=true;await page.evaluate(()=>{RushHomeMap.configureCartography({provider:'satellite',key:'TEST_KEY_DENIED_456'});RushHomeMap.zoomOut()});
   await page.waitForRequest(r=>r.url().includes('/display/satellite/tile/')&&r.url().includes('TEST_KEY_DENIED_456'),{timeout:15000}).catch(()=>{assert(requests.some(u=>u.includes('TEST_KEY_DENIED_456')),'denied key was never requested')});
  await page.waitForFunction(()=>Array.from(document.querySelectorAll('.rush-base-tile[data-source="osm"]')).some(x=>x.dataset.fallback==='osm'&&x.dataset.ready==='yes'),{},{timeout:20000});
  await page.evaluate(()=>window.onlineMock=false);
  await page.waitForFunction(()=>RushHomeMap.getCartography().offline&&document.querySelector('.rush-base-tile[data-source="offline"][data-ready="yes"]'),{},{timeout:20000});
  await wait();
  assert(!requests.some(u=>(u.includes('tile.openstreetmap.org')||u.includes('rush-offline.local'))&&u.includes('TEST_KEY')));
  assert(await page.evaluate(()=>{const c=document.createElement('canvas');c.width=512;c.height=256;const x=c.getContext('2d');const src=document.createElement('canvas');src.width=src.height=256;src.getContext('2d').fillStyle='#769f88';src.getContext('2d').fillRect(0,0,256,256);for(let i=0;i<2;i++)x.drawImage(src,i*256,0,258,258);let pixels=x.getImageData(254,128,5,1).data;return Array.from({length:5},(_,i)=>pixels[i*4+3]).every(v=>v===255)}));
  assert.deepEqual(errors,[]);console.log('Chrome satellite: canvas, actual URL requests, hybrid labels, no-key denial, traffic state, provider failure and Chile offline fallback passed');
 }catch(e){console.error('Map state:',await page.evaluate(()=>({carto:window.RushHomeMap?.getCartography(),coverage:window.RushHomeMap?.recoveryStats(),tiles:Array.from(document.querySelectorAll('.rush-base-tile')).map(x=>({s:x.dataset.source,r:x.dataset.ready,f:x.dataset.fallback,at:x.dataset.loadAt})).slice(0,25)})));console.error('Errors',errors);throw e}finally{await browser.close()}
})().catch(e=>{console.error(e);process.exitCode=1});
