const fs=require('fs'),path=require('path'),assert=require('assert'),{chromium}=require('./vehicle-viewer/node_modules/playwright-core');
(async()=>{
 const a=path.resolve('app/src/main/assets'),exe=['/usr/bin/google-chrome','/usr/bin/google-chrome-stable','/usr/bin/chromium'].find(p=>fs.existsSync(p));
 const browser=await chromium.launch({executablePath:exe,headless:true,args:['--no-sandbox','--disable-dev-shm-usage','--disable-background-networking']});
 const page=await browser.newPage({viewport:{width:800,height:480}}),errors=[];
 try{
  page.on('pageerror',e=>errors.push(e.message));
  let html=fs.readFileSync(path.join(a,'index.html'),'utf8').replace(/<script\b[^>]*>[\s\S]*?<\/script>/gi,'').replace(/<link\b[^>]*>/gi,'');
  await page.route('**/*',r=>r.request().url()==='https://rush.test/'?r.fulfill({status:200,contentType:'text/html',body:html}):r.abort());
  await page.goto('https://rush.test/');
  await page.addStyleTag({content:fs.readFileSync(path.join(a,'rush_styles.css'),'utf8')});
  for(const dep of ['rush_cockpit','dashboard'])await page.addScriptTag({content:fs.readFileSync(path.join(a,dep+'.js'),'utf8')});
  const art=await page.evaluate(()=>{const c=document.createElement('canvas');c.width=c.height=32;const ctx=c.getContext('2d');ctx.fillStyle='#129966';ctx.fillRect(0,0,32,32);return c.toDataURL('image/jpeg')});
  const snapshot={hasData:true,playing:true,package:'com.spotify.music',track:'Prueba de portada',artist:'Artista',trackUri:'spotify:track:1234567890123456789012',cover:art,source:'session',updatedAt:Date.now()};
  await page.evaluate(d=>window.rushSpotifySessionState(d),snapshot);
  await page.waitForFunction(()=>document.querySelector('.album').classList.contains('spotify-cover')&&document.getElementById('musicCover').naturalWidth>0);
  for(const [w,h] of [[800,480],[960,400],[640,360]]){
   await page.setViewportSize({width:w,height:h});
   for(const style of ['premium','cockpit2','sport']){
    const result=await page.evaluate(style=>{
     const screen=document.getElementById('rushScreen'),main=screen.querySelector('.main');screen.classList.add('drive-ui');screen.dataset.rushStyle=style;
     const l=RushCockpit.layout(style,main.clientWidth,main.clientHeight);
     screen.dataset.cockpitSize=l.tier;screen.dataset.cockpitSide=l.mapSide;screen.dataset.cockpitCar=l.car?'yes':'no';screen.dataset.cockpitGauge=l.gaugeLevel;screen.dataset.cockpitMusic=l.musicLevel;
     for(const [k,v] of Object.entries({columns:l.columns.map(n=>'minmax(0,'+n+'px)').join(' '),rows:l.rows.map(n=>'minmax(0,'+n+'px)').join(' '),areas:l.areas.map(n=>'"'+n+'"').join(' '),gap:l.gap+'px'}))main.style.setProperty('--cockpit-'+k,v);
     const album=screen.querySelector('.album'),card=screen.querySelector('.music'),buttons=screen.querySelector('.musicctrl'),a=album.getBoundingClientRect(),b=buttons.getBoundingClientRect(),c=card.getBoundingClientRect();
     return {visible:getComputedStyle(album).display!=='none'&&a.width>10&&a.height>10,inside:a.left>=c.left-2&&a.right<=c.right+2&&a.top>=c.top-2&&a.bottom<=c.bottom+2,overlap:Math.min(a.right,b.right)-Math.max(a.left,b.left)>2&&Math.min(a.bottom,b.bottom)-Math.max(a.top,b.top)>2,tier:l.tier,style,w:innerWidth,h:innerHeight};
    },style);
    assert(result.visible&&result.inside&&!result.overlap,JSON.stringify(result));
   }
  }
  await page.evaluate(d=>{window.rushSpotifyLocalMode(true);window.rushSpotifyLocalPlayback({...d,source:'local'});window.rushSpotifyState({...d,source:'broadcast',cover:''})},snapshot);
  await page.waitForFunction(()=>document.querySelector('.album').classList.contains('spotify-cover'));
  assert(await page.evaluate(()=>document.getElementById('musicCover').getAttribute('src').startsWith('data:image/jpeg')));
  await page.evaluate(d=>window.rushSpotifyLocalPlayback({...d,source:'local',trackUri:'spotify:track:abcdefghijklmnopqrstuv',cover:''}),snapshot);
  assert(await page.evaluate(()=>!document.querySelector('.album').classList.contains('spotify-cover')&&!document.getElementById('musicCover').hasAttribute('src')));
  assert.deepEqual(errors,[]);console.log('Spotify cover Chromium: actual JPEG, compact viewport visibility and no overlap, SDK precedence, stale cover removal');
 }finally{await browser.close()}
})().catch(e=>{console.error(e);process.exitCode=1});
