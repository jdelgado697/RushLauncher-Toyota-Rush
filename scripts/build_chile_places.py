#!/usr/bin/env python3
"""Small searchable OSM POI/address index; map geometries remain unchanged. ODbL."""
import argparse, collections, math, sqlite3, unicodedata, re
from pathlib import Path

def norm(s):
    s="".join(c for c in unicodedata.normalize("NFD",s.lower()) if not unicodedata.combining(c))
    return " ".join(re.findall(r"[a-z0-9]+",s))

def create(con):
    con.executescript("""
    CREATE TABLE destinations(id INTEGER PRIMARY KEY, lat REAL, lon REAL, name TEXT,
      street TEXT, number TEXT, locality TEXT, near_city TEXT, kind TEXT, precision TEXT, normalized TEXT);
    CREATE VIRTUAL TABLE destination_terms USING fts4(terms, tokenize=unicode61);
    """)

def add(con, rows):
    con.executemany("INSERT INTO destinations VALUES(?,?,?,?,?,?,?,?,?,?,?)",rows)
    con.executemany("INSERT INTO destination_terms(docid,terms) VALUES(?,?)",
      [(r[0],norm(" ".join((r[3],r[4],r[5],r[6],r[7],r[8])))) for r in rows])

def main():
    import osmium
    p=argparse.ArgumentParser();p.add_argument("source");p.add_argument("map");p.add_argument("output")
    a=p.parse_args();out=Path(a.output);out.unlink(missing_ok=True)
    towns=collections.defaultdict(list)
    with sqlite3.connect(a.map) as m:
        for x,y,name in m.execute("SELECT lon,lat,name FROM places WHERE kind<=2 AND name IS NOT NULL"):
            towns[(math.floor(y*10),math.floor(x*10))].append((y,x,name))
    def nearby(y,x):
        cy,cx=math.floor(y*10),math.floor(x*10);best=(.09**2,"")
        for dy in range(-1,2):
            for dx in range(-2,3):
                for ty,tx,n in towns.get((cy+dy,cx+dx),()):
                    d=(ty-y)**2+((tx-x)*math.cos(math.radians(y)))**2
                    if d<best[0]:best=(d,n)
        return best[1]
    con=sqlite3.connect(out);create(con)
    class Places(osmium.SimpleHandler):
        def __init__(self):
            super().__init__();self.rows=[];self.i=0
        def useful(self,t):
            name=t.get("name") or t.get("brand")
            return bool((t.get("addr:street") and t.get("addr:housenumber")) or
                (name and any(t.get(k) for k in ("amenity","shop","tourism","leisure","office","healthcare","sport","public_transport","railway"))))
        def save(self,t,y,x,area):
            if not (-56.5<=y<=-17 and -110<=x<=-66):return
            if not self.useful(t):return
            street=(t.get("addr:street") or "")[:110];number=(t.get("addr:housenumber") or "")[:20]
            name=(t.get("name") or t.get("brand") or (street+" "+number).strip())[:130]
            if not name:return
            locality=(t.get("addr:city") or t.get("addr:place") or t.get("addr:municipality") or "")[:100]
            kind=next((t.get(k) for k in ("amenity","shop","tourism","leisure","office","healthcare","sport","public_transport","railway") if t.get(k)),"address")[:50]
            precision="interpolated" if area and number else "address" if street and number else "area" if area else "place"
            self.i+=1;self.rows.append((self.i,round(y,6),round(x,6),name,street,number,locality,nearby(y,x),kind,precision,norm(name)))
            if len(self.rows)>=2000:self.flush()
        def node(self,n):
            if n.location.valid():self.save(n.tags,n.location.lat,n.location.lon,False)
        def way(self,w):
            if not self.useful(w.tags):return
            pts=[(n.location.lat,n.location.lon) for n in w.nodes if n.location.valid()]
            if not pts:return
            if pts[0]==pts[-1] and len(pts)>1:pts.pop()
            if not pts:return
            self.save(w.tags,sum(y for y,x in pts)/len(pts),sum(x for y,x in pts)/len(pts),True)
        def flush(self):
            if self.rows:add(con,self.rows);self.rows.clear()
    h=Places();h.apply_file(a.source,locations=True,idx="flex_mem");h.flush()
    con.commit();con.execute("INSERT INTO destination_terms(destination_terms) VALUES('optimize')");con.commit()
    assert h.i>10000,"POI extract incomplete"
    assert con.execute("PRAGMA quick_check").fetchone()[0]=="ok"
    assert con.execute("SELECT COUNT(*) FROM destinations WHERE number<>''").fetchone()[0]>1000
    assert con.execute("SELECT COUNT(*) FROM destination_terms WHERE destination_terms MATCH 'mall*'").fetchone()[0]>0
    print("Offline POI/address index:",h.i,"records,",out.stat().st_size,"bytes")
    con.close()
if __name__=="__main__":main()
