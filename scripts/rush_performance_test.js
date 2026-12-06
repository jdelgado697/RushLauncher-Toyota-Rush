const assert=require('assert'),{Policy,mode}=require('../app/src/main/assets/rush_performance.js');
let p=new Policy('auto');assert.equal(p.frameMs(),50);assert.equal(p.sample(true),'fluid');assert.equal(p.sample(true),'economy');assert.equal(p.frameMs(),100);
assert.equal(p.sample(null),'economy');assert.equal(p.sample(false),'economy');assert.equal(p.sample(false),'economy');assert.equal(p.sample(false),'fluid');
p.sample(true);p.sample(false);assert.equal(p.sample(true),'fluid');assert.equal(p.sample(true),'economy');
assert.equal(p.setMode('fluid'),'fluid');assert.equal(p.setMode('auto'),'economy');assert.equal(p.setMode('economy'),'economy');
p.sample(false);p.sample(false);p.sample(false);assert.equal(p.effective(),'economy');assert.equal(p.setMode('auto'),'fluid');assert.equal(mode('invalid'),'auto');
console.log('Performance policy tests passed');
