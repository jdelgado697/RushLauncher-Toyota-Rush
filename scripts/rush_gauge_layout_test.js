const assert=require('assert');
const g=require('../app/src/main/assets/rush_gauge_layout.js');
assert.strictEqual(g.compute(0,100,'speed',false,3),null);
assert.strictEqual(g.compute(100,0,'rpm',false,4),null);
let count=0;
for(const width of [32,48,64,80,100,120,150,220,360])
 for(const height of [20,32,42,54,70,90,100,130,170,220])
  for(const kind of ['speed','rpm'])
   for(const details of [false,true]){
    const x=g.compute(width,height,kind,details,kind==='speed'?3:4);
    assert(x.titleRow+x.face+x.unitRow+x.sourceRow+2*x.pad<=height,'vertical budget');
    assert(x.font<=x.face,'number fits vertical allocation');
    assert(x.titleRow===0||x.titleFont<=x.titleRow,'title fits allocation');
    assert(x.unitFont<=Math.max(1,x.unitRow),'unit fits allocation');
    assert(x.sourceRow===0||x.sourceFont<=x.sourceRow,'source fits allocation');
    assert(x.font*(kind==='speed'?3:4)*.72<=width-2*x.pad+1,'number fits width');
    if(x.mode==='arc'){assert(x.arc>=120&&x.arc<=x.face&&x.arc<=width-2*x.pad);assert(x.font*(kind==='speed'?3:4)*.72<=x.arc*.56+1);}
    else assert.strictEqual(x.arc,0);
    if(!details)assert.strictEqual(x.sourceRow,0);
    count++;
   }
assert.equal(g.compute(150,210,'rpm',true,4).mode,'arc');
assert.equal(g.compute(100,100,'speed',false,3).mode,'digital');
assert.equal(g.compute(70,32,'rpm',false,4).mode,'micro');
assert(g.compute(100,90,'speed',false,6).font<g.compute(100,90,'speed',false,3).font);
console.log('Rush gauge fit:',count,'measured-card size/row/width combinations passed');
