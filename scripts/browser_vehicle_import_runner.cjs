const {chromium}=require('./vehicle-viewer/node_modules/playwright-core');
(async()=>{
 const browser=await chromium.launch({executablePath:process.argv[2],headless:true,args:['--no-sandbox','--disable-dev-shm-usage','--use-gl=angle','--use-angle=swiftshader','--enable-unsafe-swiftshader','--allow-file-access-from-files','--disable-background-networking']});
 try{
  const page=await browser.newPage({viewport:{width:800,height:480}});
  page.on('pageerror',e=>console.error('Browser error:',e.message));
  await page.route(/^https?:\/\//,route=>route.abort());
  await page.goto(process.argv[3],{waitUntil:'load',timeout:35000});
  await page.waitForSelector('#rush-import-result',{state:'attached',timeout:65000});
  console.log(await page.locator('#rush-import-result').textContent());
 } finally{await browser.close()}
})().catch(e=>{console.error(e);process.exitCode=1});
