const assert=require('assert'),fs=require('fs'),vm=require('vm');
const elements=new Map();
function element(id){if(!elements.has(id))elements.set(id,{checked:false,textContent:'',value:''});return elements.get(id)}
let command;
const window={Rush:{open:function(action){command=action}}};
vm.runInNewContext(fs.readFileSync('app/src/main/assets/rush_startup.js','utf8'),{window,document:{getElementById:element,activeElement:null}});
window.rushStartupSettings({homeSelected:false,music:true,openSpotify:true,spotifyLocal:true});
assert(element('startupHomeStatus').textContent.includes('aún no'));
assert(element('startupMusic').checked&&element('startupOpenSpotify').checked);
assert(!element('spotifyTransferLocal').checked);
element('startupHomeConfigure').onclick();assert.strictEqual(command,'enableHome');
window.rushStartupSettings({homeSelected:true,music:true,openSpotify:true,spotifyLocal:true});
assert(element('startupHomeStatus').textContent.includes('pantalla de inicio'));
assert(element('startupHomeConfigure').textContent.includes('ya configurado'));
console.log('Smart Start: real Home status, official picker route and local Spotify controls OK');
