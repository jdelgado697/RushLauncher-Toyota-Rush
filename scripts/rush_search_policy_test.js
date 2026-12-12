const assert=require('assert'),p=require('../app/src/main/assets/rush_search_policy.js');
assert.equal(p.allowed(false,false,true),false);assert.equal(p.allowed(false,true,true),true);assert.equal(p.allowed(true,false,true),true);assert.equal(p.allowed(true,true,false),false);
const a={name:'Viña del Mar',detail:'Valparaíso',lat:-33.02,lon:-71.55},b={name:'Viña del Mar Centro',detail:'Chile',lat:-33.03,lon:-71.55},c={name:'Santiago',lat:-33.45,lon:-70.66};
assert(p.matches(a,'vina valparaiso'));assert(!p.matches(a,'Santiago'));assert(p.distance(a,b)<2);
let cache=new p.Cache();cache.put('viña',a,1000,true,[a,b]);assert(cache.get('vina',b,2000,true));assert.equal(cache.get('vina',c,2000,true),null);assert.equal(cache.get('vina',a,121001,true),null);assert.equal(cache.get('vina',a,2000,false),null);assert.equal(cache.prefix('vina centro',a,2000,true).length,1);assert.equal(p.merge([a],[a,b,c],a).length,3);
console.log('Passenger permission, normalized search, location cache, proximity and deduplication passed');

assert.equal(p.requestedNumber('Calle Ejemplo 271 Loncoche'),'271');assert.equal(p.precision({houseNumber:'271',precision:'address'},'Calle Ejemplo 271 Loncoche'),'Número registrado');assert.equal(p.precision({houseNumber:'271',precision:'interpolated'},'Calle Ejemplo 271 Loncoche'),'Número aproximado');assert.equal(p.precision({houseNumber:'27',precision:'address'},'Calle Ejemplo 271 Loncoche'),'Número no confirmado');
