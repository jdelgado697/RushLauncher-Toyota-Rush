const assert=require('assert'),v=require('../app/src/main/assets/rush_navigation_voice.js');
assert.equal(v.road('Av. Libertador Gral. O’Higgins'),'Avenida Libertador General O’Higgins');
assert(v.action({type:'roundabout',exit:3}).includes('salida número 3'));assert(!v.action({type:'roundabout',exit:0}).includes('número'));
assert(v.action({type:'off ramp',modifier:'right'}).includes('salida a la derecha'));assert(v.action({type:'exit roundabout',modifier:'right'}).startsWith('sal de'));
assert(v.phrase({type:'turn',modifier:'left',road:'Av. Colón'},120).includes('120 metros, gira a la izquierda hacia Avenida Colón'));
assert(!v.allowed('near','short'));assert(v.allowed('short','short'));assert(v.allowed('near','normal'));
let g=new v.Gate(),s={type:'turn',modifier:'right',lat:-33.4,lon:-70.6};
assert(g.accept(s,'near',1000,200));assert(!g.accept(s,'near',2000,180));assert(g.accept(s,'short',3000,40));assert(!g.accept(s,'near',4000,100));assert(g.accept({...s,lat:-33.401},'short',4500,30));
console.log('Navigation Voice Pro phrase, exits, frequency and repeat tests passed');
