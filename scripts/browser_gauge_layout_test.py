#!/usr/bin/env python3
"""Real Chromium layout checks: production HTML/styles and measured gauge policy.
No GPS, OBD, network, or Spotify credentials are needed."""
import html,json,re,shutil,subprocess,tempfile
from pathlib import Path

assets=Path("app/src/main/assets").resolve()
chrome=shutil.which("google-chrome") or shutil.which("google-chrome-stable") or shutil.which("chromium")
assert chrome, "Chromium required"
resolutions=[(480,320),(640,360),(800,480),(960,400),(1024,600),(1280,720),(1920,1080)]
src=(assets/"index.html").read_text()
src=re.sub(r"<script\b[^>]*>.*?</script>","",src,flags=re.S)
src=re.sub(r"</body>|</html>","",src)
src=src.replace("<head>","<head><base href='"+assets.as_uri()+"/'>",1)
deps="<script>"+(assets/"rush_cockpit.js").read_text()+"</script><script>"+(assets/"rush_gauge_layout.js").read_text()+"</script>"
test=r'''
<script>
(function(){
const failures=[],screen=document.getElementById('rushScreen'),main=screen.querySelector('.main');
const styles=['premium','sport','modern','cockpit','ultra','carbon','hybrid','viking','cockpit2'];
const sizes=[['0','0.0'],['255','16.4'],['—','—']];
let checked=0,label='';
function check(ok,description){checked++;if(!ok&&failures.length<40)failures.push(label+' · '+description);}
function rect(e){return e.getBoundingClientRect();}
function shown(e){return getComputedStyle(e).display!=='none'&&rect(e).width>0&&rect(e).height>0;}
function inside(a,b,t=1.5){return a.left>=b.left-t&&a.right<=b.right+t&&a.top>=b.top-t&&a.bottom<=b.bottom+t;}
function overlap(a,b){return Math.min(a.right,b.right)-Math.max(a.left,b.left)>1.5&&Math.min(a.bottom,b.bottom)-Math.max(a.top,b.top)>1.5;}
function glyph(el){const range=document.createRange();range.selectNodeContents(el);return range.getBoundingClientRect();}
function inspect(cards,container){
 check(cards.length===2,'both gauges present');
 if(cards.length!==2)return;
 check(!overlap(rect(cards[0]),rect(cards[1])),'speed/RPM cards overlap');
 cards.forEach(card=>{
  const kind=card.dataset.gaugeKind,c=rect(card);
  check(c.width>0&&c.height>0,kind+' card collapsed');
  check(inside(c,rect(container)),kind+' card clipped by parent');
  check(getComputedStyle(card).display==='grid',kind+' is not grid');
  const title=card.querySelector('.dial-title'),number=card.querySelector('.dial-number'),unit=card.querySelector('.dial-unit'),source=card.querySelector('.dial-source'),svg=card.querySelector('.dial-svg');
  check(shown(number),kind+' number hidden');check(shown(unit),kind+' unit hidden');
  const labels=[title,number,unit,source].filter(shown);
  labels.forEach((el,i)=>{
   check(getComputedStyle(el).position==='static',kind+' '+el.className+' absolute positioning');
   check(inside(rect(el),c),kind+' '+el.className+' outside card');
   check(inside(glyph(el),c,2),kind+' '+el.className+' glyph outside card '+el.textContent);
   for(let j=i+1;j<labels.length;j++)check(!overlap(rect(el),rect(labels[j])),kind+' '+el.className+' overlaps '+labels[j].className);
  });
  if(c.width>=60&&c.height>=45)check(parseFloat(getComputedStyle(number).fontSize)>=12,kind+' digits too small');
  if(shown(svg)){
   const a=rect(svg),t=glyph(number);
   check(inside(a,c),kind+' SVG clipped');
   for(const el of [title,unit,source].filter(shown))check(!overlap(a,rect(el)),kind+' arc overlaps '+el.className);
   const radius=Math.min(a.width,a.height)*.35;
   const cx=a.left+a.width/2,cy=a.top+a.height/2;
   check(Math.hypot(Math.max(Math.abs(t.left-cx),Math.abs(t.right-cx)),Math.max(Math.abs(t.top-cy),Math.abs(t.bottom-cy)))<=radius+2,kind+' digit crosses arc');
  }
 });
}
function values(cards,v){cards.forEach((c,i)=>c.querySelector('.dial-number').textContent=v[i]);window.RushGaugeLayout.refresh();}
function apply(style){
 screen.dataset.rushStyle=style;
 const l=RushCockpit.layout(style,main.clientWidth,main.clientHeight);
 if(!l)throw Error('no measured layout');
 screen.dataset.cockpitSize=l.tier;screen.dataset.cockpitSide=l.mapSide;screen.dataset.cockpitCar=l.car?'yes':'no';screen.dataset.cockpitGauge=l.gaugeLevel;screen.dataset.cockpitMusic=l.musicLevel;
 main.style.setProperty('--cockpit-columns',l.columns.map(n=>'minmax(0,'+n+'px)').join(' '));
 main.style.setProperty('--cockpit-rows',l.rows.map(n=>'minmax(0,'+n+'px)').join(' '));
 main.style.setProperty('--cockpit-areas',l.areas.map(n=>'"'+n+'"').join(' '));
 main.style.setProperty('--cockpit-gap',l.gap+'px');
}
try{
 screen.classList.add('drive-ui');
 const cards=Array.from(screen.querySelectorAll('.home-gauges .rush-dial')),container=screen.querySelector('.home-gauges');
 for(const theme of ['light','dark','amoled']){
  document.documentElement.dataset.theme=theme==='light'?'light':'dark';document.documentElement.dataset.rushAmoled=theme==='amoled'?'true':'false';
  for(const style of styles){
   apply(style);
   for(const v of sizes){
    label=[innerWidth+'x'+innerHeight,theme,style,v.join('/')].join(' ');
    values(cards,v);inspect(cards,container);
   }
  }
 }
 const panel=document.getElementById('obdDashboardPanel');panel.hidden=false;
 const advanced=Array.from(panel.querySelectorAll('.obd-gauge-row .rush-dial')),row=panel.querySelector('.obd-gauge-row');
 for(const theme of ['light','dark','amoled']){
  document.documentElement.dataset.theme=theme==='light'?'light':'dark';document.documentElement.dataset.rushAmoled=theme==='amoled'?'true':'false';
  for(const v of sizes){
   label=[innerWidth+'x'+innerHeight,theme,'OBD avanzado',v.join('/')].join(' ');
   values(advanced,v);inspect(advanced,row);
  }
 }
}catch(e){failures.push('Exception: '+String(e&&e.stack||e));}
parent.postMessage({gaugeReport:true,id:location.search.slice(1),checked,failures},'*');
})();
</script></body></html>
'''
with tempfile.TemporaryDirectory() as temp:
    d=Path(temp);frame=d/"frame.html";frame.write_text(src+deps+test)
    parent=d/"test.html"
    code='''<!doctype html><html><body><pre id="report">pending</pre><script>
    const runs={};addEventListener('message',event=>{
      if(event.data&&event.data.gaugeReport){runs[event.data.id]=event.data;document.getElementById('report').textContent=JSON.stringify(runs);}
    });
    </script>'''
    for i,(w,h) in enumerate(resolutions):
        code+=f'<iframe src="frame.html?{i}" style="position:absolute;left:0;top:0;width:{w}px;height:{h}px;border:0"></iframe>'
    parent.write_text(code+"</body></html>")
    result=subprocess.run([chrome,"--headless","--no-sandbox","--disable-gpu","--disable-dev-shm-usage","--disable-background-networking","--allow-file-access-from-files","--user-data-dir="+str(d/"profile"),"--window-size=1920,1080","--virtual-time-budget=25000","--dump-dom",parent.as_uri()],capture_output=True,text=True,timeout=100,check=True)
    match=re.search(r'<pre id="report">(.*?)</pre>',result.stdout,re.S)
    assert match and match.group(1)!="pending",result.stderr[-1500:]
    reports=json.loads(html.unescape(match.group(1)))
    failures=[f for report in reports.values() for f in report["failures"]]
    print("Chromium gauge fit:",json.dumps(reports,ensure_ascii=False))
    assert len(reports)==len(resolutions),"missing viewport reports"
    assert all(x["checked"]>1000 for x in reports.values()),reports
    assert not failures,failures[:30]
