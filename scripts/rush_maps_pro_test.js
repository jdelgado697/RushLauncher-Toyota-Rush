const assert=require('assert'),m=require('../app/src/main/assets/rush_maps_pro.js');
const img=(key,ready=true,visibility='visible')=>({dataset:{xyz:key,ready:ready?'yes':'no'},naturalWidth:ready?256:0,naturalHeight:ready?256:0,style:{visibility}});
const a={'18/4/6':img('18/4/6',false),'18/5/6':img('18/5/6',false),'18/4/7':img('18/4/7',true),'18/8/8':img('18/8/8',false)};
assert.deepStrictEqual(m.coverage(a,[img('18/4/6'),img('18/4/6')],{'17/2/3':img('17/2/3')}),{covered:3,backup:2,total:4});
assert.deepStrictEqual(m.coverage(a,[img('18/4/6',true,'hidden')],{}),{covered:1,backup:0,total:4});
assert(m.keepRetained(1000,121000,true));assert(!m.keepRetained(1000,121001,true));assert(!m.keepRetained(1000,31001,false));assert(!m.keepRetained(2000,1000,true));
assert(!m.recoverable(img('18/1/2'),90000));assert(!m.recoverable({dataset:{ready:'no',retryAt:'20000'}},19999));assert(m.recoverable({dataset:{ready:'no',retryAt:'20000'}},20000));assert(!m.recoverable({dataset:{loadAt:'1000'}},12999));assert(m.recoverable({dataset:{loadAt:'1000'}},13000));assert(m.recoverable({dataset:{ready:'no'}},1000));
assert.equal(m.parentKey('18/5/6'),'17/2/3');assert.equal(m.parentKey('2/1/1'),null);
console.log('Maps Pro: unique backup sectors, retention bounds and selective recovery passed');
