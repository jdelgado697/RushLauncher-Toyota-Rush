const assert=require('assert'),b=require('../app/src/main/assets/rush_backup_early.js');
const mem=new Map([['rush_theme','dark'],['rush_tomtom_key_420','secret'],['rush_ui_style_v1','sport']]);
const storage={getItem:k=>mem.has(k)?mem.get(k):null,setItem:(k,v)=>mem.set(k,v),removeItem:k=>mem.delete(k)};
assert.deepStrictEqual(b.snapshot(storage),{rush_theme:'dark',rush_ui_style_v1:'sport'});
assert(b.restore(storage,{rush_theme:'light',rush_tomtom_key_420:'other',rush_ui_style_v1:'hybrid'}));
assert.equal(mem.get('rush_tomtom_key_420'),'secret');assert.equal(mem.get('rush_theme'),'light');assert.equal(mem.get('rush_ui_style_v1'),'hybrid');
assert(!b.restore(storage,{rush_theme:'dark',rush_ui_style_v1:123}));assert.equal(mem.get('rush_theme'),'light');
console.log('Smart Backup web allowlist tests passed');
