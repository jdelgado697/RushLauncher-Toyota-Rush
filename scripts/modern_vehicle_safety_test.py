#!/usr/bin/env python3
"""Static checks complement the real Chrome regression and Android compilation."""
from pathlib import Path
a=Path("app/src/main")
j=(a/"java/cl/rush/launcher/RushModernViewer.java").read_text()
m=(a/"java/cl/rush/launcher/MainActivity.java").read_text()
h=(a/"assets/index.html").read_text()
s=(a/"assets/rush_vehicle_import.js").read_text()
assert "4fbaf5dc051249daa9a6a23384f794c6" in j
assert '"https://sketchfab.com"' in j and "MODEL_PATH.equals(u.getPath())" in j
assert 'setAllowFileAccess(false)' in j and 'setAllowContentAccess(false)' in j
assert 'setAllowUniversalAccessFromFileURLs(false)' in j
assert 'MIXED_CONTENT_NEVER_ALLOW' in j
assert 'addJavascriptInterface(' not in j
assert 'onPermissionRequest(android.webkit.PermissionRequest r){r.deny();}' in j
assert 'handler.postDelayed(this,250)' in j and 'if(!safe()){close();return;}' in j
assert 'onRenderProcessGone' in j and 'onReceivedError' in j
assert 'RUSH_BUNDLED_MODEL' not in m
assert 'rushVehicle3DModel(){return "";}' in m
assert 'new RushModernViewer(this,()->odinForeground()&&voiceStopped())' in m
assert m.count('closeRushModernModel();')>=2
assert 'id="rush3DModernOnline"' in h and 'src="rush_vehicle_3d.js"' not in h
assert 'R.rushOpenModernModel(rotate.checked&&!reduced())' in s
assert not (a/"assets/rush_toyota_rush.glb").exists()
assert (a/"assets/rush_gray.webp").is_file()
print("Modern Rush: isolated URL, no bridge, safety gate, no obsolete bundled model")
