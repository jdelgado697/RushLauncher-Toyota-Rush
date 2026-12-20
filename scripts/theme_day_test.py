"""Validate paint pairs and (if Chrome installed) the real CSS cascade."""
from pathlib import Path
import re, shutil, subprocess, tempfile, json, html, os
assets=Path("app/src/main/assets").resolve()
css=(assets/"rush_map_social.css").read_text()
assert ':root[data-theme=light] #rushScreen .dockbtn .dockicon{' in css
def luminance(s):
    vals=[int(s[i:i+2],16)/255 for i in (1,3,5)]
    return sum(w*(v/12.92 if v<=.04045 else ((v+.055)/1.055)**2.4) for v,w in zip(vals,[.2126,.7152,.0722]))
def ratio(a,b):
    l1,l2=sorted([luminance(a),luminance(b)],reverse=True)
    return (l1+.05)/(l2+.05)
for fg,bg in [("#18374e","#f8fafc"),("#18374e","#e4edf4"),("#14567b","#e6edf3"),("#fffFFF","#18578b"),("#405568","#f8fafc")]:
    assert ratio(fg,bg)>4.5,(fg,bg)
print("Day theme: 5 paint pairs above 4.5:1")
chrome=shutil.which("google-chrome") or shutil.which("google-chrome-stable")
if not chrome:
    print("Chrome unavailable; computed-style verification not run")
else:
    src=(assets/"index.html").read_text()
    src=re.sub(r"<script\b[^>]*>.*?</script>","",src,flags=re.S)
    src=re.sub(r'<link rel="stylesheet" href="([^"]+)"/>',lambda m:"<style>"+(assets/m.group(1)).read_text()+"</style>",src)
    src=re.sub(r"</body>|</html>","",src)
    src+='''<pre id="contrast-report"></pre><script>
    const screen=document.getElementById('rushScreen');screen.dataset.rushStyle='cockpit2';
    const map=document.querySelector('.home-map');map.classList.add('rush-map-social');
    const rows=[];
    function check(theme,night){
      document.documentElement.dataset.theme=theme;map.classList.toggle('rush-nav-night',night);
      for(const sel of ['#rushScreen .dockbtn .dockicon','#rushScreen .roundsettings','#homeMapFollow','#homeNavInput','#homeNavSearchButton']){
        const c=getComputedStyle(document.querySelector(sel));rows.push([c.color,c.backgroundColor]);
      }
    }
    check('light',false);check('dark',true);check('light',true);
    document.getElementById('contrast-report').textContent=JSON.stringify(rows);
    </script></body></html>'''
    with tempfile.TemporaryDirectory() as d:
        f=Path(d)/"fixture.html";f.write_text(src)
        run=subprocess.run([chrome,"--headless","--no-sandbox","--disable-gpu","--disable-background-networking","--disable-dev-shm-usage","--user-data-dir="+d+"/profile","--dump-dom",f.as_uri()],capture_output=True,text=True,timeout=35,check=True)
        rows=json.loads(html.unescape(re.search(r'<pre id="contrast-report">(.*?)</pre>',run.stdout,re.S).group(1)))
        assert rows[0][0]=="rgb(20, 86, 123)",rows
        assert rows[1][0]=="rgb(24, 55, 78)",rows
        assert rows[2]==["rgb(255, 255, 255)","rgb(24, 87, 139)"],rows
        assert rows[3]==["rgb(24, 55, 78)","rgb(248, 250, 252)"],rows
        assert rows[4]==["rgb(255, 255, 255)","rgb(24, 87, 139)"],rows
        assert rows[8][0]!="rgb(24, 55, 78)",rows
        assert rows[13]==rows[8],rows
        print("Chrome: real day/night/cross-theme paint cascade passed")
