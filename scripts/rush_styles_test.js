const assert=require('assert'),m=require('../app/src/main/assets/rush_styles.js');
assert.equal(m.styles.length,9);
assert.equal(new Set(m.styles.map(s=>s.id)).size,9);
for(const s of m.styles){assert.equal(m.normalizeStyle(s.id),s.id);assert(m.resolveColor(s.id,'default').dark);assert(s.layout.every(row=>row.split(' ').length===s.layout[0].split(' ').length));assert(s.layout.join(' ').includes('map'));assert(s.layout.join(' ').includes('gauge'));assert(s.layout.join(' ').includes('music'))}
assert.equal(m.normalizeStyle('invalid'),'premium');assert.equal(m.normalizeColor('bad'),'default');assert.equal(m.resolveColor('sport','blue').id,'blue');
console.log('MultiStyle model tests passed');

assert.equal(m.normalizeStyle('viking'),'viking');assert.equal(m.resolveColor('viking','default').id,'bronze');assert.equal(m.resolveColor('viking','blue').id,'blue');

assert.equal(m.resolveColor('viking','copper').id,'copper');assert.equal(m.resolveColor('viking','steel').id,'steel');

assert.equal(m.normalizeStyle('cockpit2'),'cockpit2');assert.equal(m.resolveColor('cockpit2','default').id,'teal');
