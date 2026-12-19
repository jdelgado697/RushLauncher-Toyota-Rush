"""Verify the runtime spatial SQL against the actual bundled OSM database."""
import sqlite3, sys, re, zlib, struct
from pathlib import Path
source=Path("app/src/main/java/cl/rush/launcher/OfflineStreetSearch.java").read_text()
sql=re.search(r'NEARBY_SQL="([^"]+)"',source).group(1)
with sqlite3.connect("file:"+sys.argv[1]+"?mode=ro",uri=True) as con:
    # Select a real city from the bundled map; no assumed coordinates.
    city=con.execute("SELECT name,lat,lon FROM places WHERE lower(name)=? AND kind<=2 ORDER BY kind LIMIT 1",("loncoche",)).fetchone()
    if city is None: city=con.execute("SELECT name,lat,lon FROM places WHERE kind=0 LIMIT 1").fetchone()
    name,lat,lon=city
    args=(lon+.04,lon-.04,lat+.03,lat-.03)
    plan=con.execute("EXPLAIN QUERY PLAN "+sql,args).fetchall()
    assert any("VIRTUAL TABLE INDEX" in row[3] for row in plan),plan
    rows=con.execute(sql,args).fetchall()
    assert rows and len(rows)<=18000,"No named streets in selected city"
    checked=0
    for row in rows[:100]:
        ref,street,*_=row
        blob=con.execute("SELECT geom FROM roads WHERE id=?",(ref,)).fetchone()[0]
        raw=zlib.decompress(blob[1:]) if blob[0] else blob[1:]
        if len(raw)<16 or len(raw)%8: continue
        xy=list(struct.iter_unpack("<ii",raw))
        assert len(xy)>=2
        assert all(-110000000<=x<=-66000000 and -56500000<=y<=-17000000 for x,y in xy)
        checked+=1
    assert checked>0
    print(f"Offline DB: {name}, {len(rows)} named road segments, {checked} geometries validated")
