const assert=require('assert'),u=require('../app/src/main/assets/rush_navigation_interface.js');
assert.equal(u.effective('auto',true),'dark');assert.equal(u.effective('day',true),'light');assert.equal(u.effective('night',false),'dark');assert.equal(u.theme('bad'),'auto');
let e={meters:12500,minutes:18,time:'19:31'};
assert.equal(u.metric(e,'active',true,false).distance,'12.5 km');assert.equal(u.metric(e,'active',false,false).status,'OFFLINE · estimado');
assert.equal(u.metric(e,'gps',true,false).time,'—');assert.equal(u.metric(e,'offroute',true,false).minutes,'—');assert.equal(u.metric(e,'arrived',true,false).distance,'0 m');
assert.equal(u.metric({meters:NaN,minutes:18,time:'19:31'},'active',true,false).time,'—');assert.equal(u.metric(null,'active',true,false).distance,'—');
console.log('Navigation Interface: ETA states and independent map theme passed');
