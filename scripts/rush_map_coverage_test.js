const assert=require('assert'),f=require('../app/src/main/assets/rush_fluid_map.js');
for(const [w,h] of [[800,480],[1280,720],[480,260],[1024,600],[1920,1080]]){
 let offset=Math.round(h*.115),c=f.coverage(w,h,offset,true);
 // Enumerate the four viewport corners at all headings, plus arbitrary
 // camera shift of up to 64 px. Ensure raster layer and tile set cover them.
 for(let deg=0;deg<360;deg+=3)for(const sx of [-1,1])for(const sy of [-1,1]){
  let a=deg*Math.PI/180,x=sx*w/2,y=sy*h/2-offset;
  let px=x*Math.cos(a)-y*Math.sin(a),py=x*Math.sin(a)+y*Math.cos(a);
  assert(Math.abs(px)+64<=c.halfW&&Math.abs(py)+64<=c.halfH);
 }
 for(const shift of [0,1,127,255]){
  let center={x:100*256+shift,y:100*256+shift},cells=f.cells(center,1000,256,c.halfW,c.halfH);
  assert(cells.some(t=>t.x===Math.floor((center.x-c.halfW)/256)&&t.y===Math.floor((center.y-c.halfH)/256)));
  assert(cells.some(t=>t.x===Math.floor((center.x+c.halfW)/256)&&t.y===Math.floor((center.y+c.halfH)/256)));
  if(w===800)assert(cells.length<=36);
  if(w===1280)assert(cells.length<=64);
 }
}
assert.deepStrictEqual(f.cut([0,100,200],50),{index:1,fraction:.5});
assert.deepStrictEqual(f.cut([0,100,200],150),{index:2,fraction:.5});
assert.deepStrictEqual(f.cut([0,100,200],200),{index:2,fraction:1});
assert.deepStrictEqual(f.cut([0,0,100],25),{index:2,fraction:.25});
assert.deepStrictEqual(f.cut([0,100,200],NaN),{index:1,fraction:0});
console.log('Route trim and rotated viewport coverage tests passed');
