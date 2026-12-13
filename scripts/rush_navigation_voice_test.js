const assert=require('assert'),v=require('../app/src/main/assets/rush_navigation_voice.js');
assert.equal(v.road('Av. Libertador Gral. O’Higgins'),'Avenida Libertador General O’Higgins');
assert(v.action({type:'roundabout',exit:3}).includes('salida número 3'));assert(!v.action({type:'roundabout',exit:0}).includes('número'));
assert(v.action({type:'off ramp',modifier:'right'}).includes('salida a la derecha'));assert(v.action({type:'exit roundabout',modifier:'right'}).startsWith('sal de'));
assert(v.phrase({type:'turn',modifier:'left',road:'Av. Colón'},120).includes('120 metros, gira a la izquierda hacia Avenida Colón'));
assert(!v.allowed('near','short'));assert(v.allowed('short','short'));assert(v.allowed('near','normal'));
let g=new v.Gate(),s={type:'turn',modifier:'right',lat:-33.4,lon:-70.6};
assert(g.accept(s,'near',1000,200));assert(!g.accept(s,'near',2000,180));assert(g.accept(s,'short',3000,40));assert(!g.accept(s,'near',4000,100));assert(g.accept({...s,lat:-33.401},'short',4500,30));
console.log('Navigation Voice Pro phrase, exits, frequency and repeat tests passed');

assert.equal(v.adaptiveStage(420,100,'','waze','normal',true),'near');
assert.equal(v.adaptiveStage(420,100,'','waze','normal',false),null);
assert.equal(v.adaptiveStage(210,100,'','waze','normal',true),null);
assert.equal(v.adaptiveStage(210,50,'','waze','normal',true),'near');
assert.equal(v.adaptiveStage(210,50,'near','waze','normal',true),null);
assert.equal(v.adaptiveStage(80,100,'near','waze','normal',true),'short');
assert.equal(v.adaptiveStage(90,100,'','waze','normal',true),null);
assert.equal(v.adaptiveStage(420,100,'','waze','short',true),null);
assert.equal(v.adaptiveStage(490,120,'','human','normal',false),'near');
assert.equal(v.adaptiveStage(550,120,'','human','normal',false),null);
assert.equal(v.adaptiveStage(190,100,'near','human','normal',false),'short');
assert.equal(v.adaptiveStage(190,100,'short','human','normal',false),null);
assert.equal(v.adaptiveStage(NaN,100,'','human','normal',false),null);
console.log('8.2 adaptive speed timing and verified Waze windows passed');

assert.equal(v.adaptiveStage(25,3,'','human','normal',false),'short');assert.equal(v.adaptiveStage(80,3,'','human','normal',false),null);assert.equal(v.adaptiveStage(15,0,'','human','normal',false),null);
