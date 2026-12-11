const assert=require('assert'),d=require('../app/src/main/assets/rush_drive_intelligence.js');
const date=new Date(2026,11,7,8),a={lat:-23.65,lon:-70.4,name:'A'},b={lat:-23.7,lon:-70.5,name:'B'};
assert.equal(d.clean({lat:null,lon:0,name:'bad'}),null);assert.equal(d.clean({...a,lat:91}),null);
let rows=d.update([],a,date,'route');assert.equal(d.rank(rows,date,'').length,0);
rows=d.update(rows,a,date,'route');assert.equal(d.rank(rows,date,'')[0].total,2);
rows=d.update(rows,b,date,'pin');assert.equal(d.rank(rows,date,'')[0].name,'B');assert.equal(d.rank(rows,date,'a')[0].name,'A');
assert.equal(d.rank(rows,new Date(date.getTime()+91*86400000),'').length,1);
assert.equal(d.update(rows,b,date,'remove').length,1);
assert.equal(d.bucket(new Date(2026,11,7,8)),1);assert.equal(d.bucket(new Date(2026,11,6,8)),5);
assert.equal(d.normalize([{...a,pin:false,last:date.getTime()+1,total:99}],date.getTime()).length,0);
assert.equal(d.normalize(Array.from({length:40},(_,i)=>({...a,lat:i,pin:true})),date.getTime()).length,24);
console.log('Drive Intelligence tests passed');

assert(d.matches('Viña del Mar','vina mar'));assert(!d.matches('Temuco','santiago'));let near={...a,lat:a.lat+.00005};assert(d.samePlace(a,near));assert.equal(d.merge([a],[near,b]).length,2);let legacy=d.migrateFavorites(rows,date.getTime());assert(legacy.every(x=>x.pin&&x.total===0&&x.counts.every(n=>n===0)));console.log('8.8 accent search, local merging and favorite migration passed');
