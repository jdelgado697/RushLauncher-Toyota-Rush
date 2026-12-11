const assert=require('assert'),Gate=require('../app/src/main/assets/rush_recovery.js');
let g=new Gate(15000,45000,3);
assert(!g.update(0,true));assert(!g.update(14999,true));assert(g.update(15000,true));
assert(!g.update(59999,true));assert(g.update(60000,true));assert(g.update(105000,true));assert(!g.update(150000,true));
assert(!g.update(155000,false));assert(!g.update(200000,false));assert.equal(g.attempts,0);
assert(!g.update(210000,true));assert(g.update(225000,true));console.log('Map recovery gate tests passed');

let stable=new Gate(15000,45000,3);assert(!stable.update(0,true));assert(stable.update(15000,true));assert(!stable.update(100,true));assert.equal(stable.attempts,1);assert(!stable.update(15100,true));assert(stable.update(45100,true));assert(!stable.update(NaN,true));
