#!/usr/bin/env python3
"""Read the verified map's real OSM settlements; no network or invented coordinates."""
import json, sqlite3, sys, unicodedata, re
from pathlib import Path
def norm(s):
    return " ".join(re.findall("[a-z0-9]+","".join(c for c in unicodedata.normalize("NFD",s.lower()) if not unicodedata.combining(c))))
with sqlite3.connect(sys.argv[1]) as db:
    rows=[[n,round(y,6),round(x,6),k,norm(n)] for x,y,k,n in db.execute("SELECT lon,lat,kind,name FROM places WHERE name IS NOT NULL AND kind BETWEEN 0 AND 4") if n and -56.5<=y<=-17 and -110<=x<=-66 and norm(n)]
assert len(rows)>15000
villarrica=[r for r in rows if r[4]=="villarrica" and -40<r[1]<-38 and -73<r[2]<-71]
assert villarrica, "Missing real Villarrica settlement"
Path(sys.argv[2]).write_text("window.RushChileCities="+json.dumps(rows,separators=(',',':'),ensure_ascii=True)+";\n",encoding="utf-8")
print("OSM local settlements:",len(rows),"Villarrica real match:",villarrica[0])
