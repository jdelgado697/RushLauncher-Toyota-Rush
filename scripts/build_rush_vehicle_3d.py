#!/usr/bin/env python3
"""Original, low-poly compact 5-door SUV. No third-party geometry or textures."""
import json, math, struct, sys
from pathlib import Path
M={
 'body':([.44,.49,.53,1],.65,.32),'glass':([.075,.13,.19,1],.3,.24),
 'rubber':([.035,.038,.042,1],0,.9),'rim':([.7,.73,.76,1],.74,.25),
 'trim':([.055,.065,.075,1],.15,.65),'chrome':([.68,.72,.77,1],.85,.22),
 'head_low':([.65,.73,.77,1],.4,.22),'head_high':([.57,.65,.72,1],.4,.22),
 'tail_low':([.36,.035,.045,1],.2,.3),'left_signal':([.5,.20,.035,1],.25,.35),
 'right_signal':([.5,.20,.035,1],.25,.35)
}
geo={m:[] for m in M}
def tri(m,a,b,c):
 u=[b[i]-a[i] for i in range(3)];v=[c[i]-a[i] for i in range(3)]
 n=(u[1]*v[2]-u[2]*v[1],u[2]*v[0]-u[0]*v[2],u[0]*v[1]-u[1]*v[0]);l=math.sqrt(sum(x*x for x in n))
 if l<1e-8:return
 for p in (a,b,c):geo[m].append((p,tuple(x/l for x in n)))
def poly(m,*v):
 for i in range(1,len(v)-1):tri(m,v[0],v[i],v[i+1])
def box(m,x0,x1,y0,y1,z0,z1):
 p=[(x0,y0,z0),(x1,y0,z0),(x1,y1,z0),(x0,y1,z0),(x0,y0,z1),(x1,y0,z1),(x1,y1,z1),(x0,y1,z1)]
 for a,b,c,d in [(0,3,2,1),(4,5,6,7),(0,4,7,3),(1,2,6,5),(0,1,5,4),(3,7,6,2)]:poly(m,p[a],p[b],p[c],p[d])
# Cross-sections along vehicle length; angled shoulders and rounded corners.
def shell(m,sections):
 rings=[]
 for z,w,y0,y1,top in sections:
  rings.append([(-w*.87,y0,z),(w*.87,y0,z),(w,y0+.16,z),(w,y1-.16,z),(w*top,y1,z),(-w*top,y1,z),(-w,y1-.16,z),(-w,y0+.16,z)])
 poly(m,*rings[0][::-1]);poly(m,*rings[-1])
 for r,t in zip(rings,rings[1:]):
  for j in range(8):k=(j+1)%8;poly(m,r[j],r[k],t[k],t[j])
shell('body',[(-2.12,.77,.46,1.04,.86),(-1.86,.9,.39,1.11,.9),(-.75,.91,.40,1.15,.94),(.65,.91,.40,1.11,.94),(1.75,.87,.42,1.02,.92),(2.12,.76,.48,.88,.86)])
# Cabin, including black window surrounds, roof, glass panels.
shell('body',[(-1.91,.79,1.03,1.46,.83),(-1.63,.82,1.04,1.76,.8),(.1,.84,1.06,1.77,.8),(.88,.82,1.06,1.30,.87),(1.10,.80,1.05,1.13,.91)])
for s in (-1,1):
 def side(z,y,x): return (s*x,y,z)
 # windows follow cabin slope and remain just above the outer body.
 for z0,z1,a,b in [(-1.77,-1.18,1.58,1.67),(-1.10,-.28,1.68,1.68),(-.20,.12,1.68,1.65),(.19,.75,1.62,1.32)]:
  poly('glass',side(z0,1.16,.845),side(z1,1.16,.851),side(z1,b,.72),side(z0,a,.72))
 for z in (-.96,.02):
  box('chrome',min(s*.925,s*.947),max(s*.925,s*.947),1.052,1.087,z,z+.16)
 box('trim',min(s*.74,s*.79),max(s*.74,s*.79),1.77,1.83,-1.58,.04)
 box('body',min(s*.85,s*1.03),max(s*.85,s*1.03),1.22,1.32,.64,.83)
 box('trim',min(s*.89,s*1.06),max(s*.89,s*1.06),1.23,1.30,.64,.68)
 # Black rocker trim & angular wheel arch bands.
 box('trim',min(s*.89,s*.925),max(s*.89,s*.925),.42,.52,-1.07,1.06)
 for zc in (-1.38,1.35):
  for j in range(16):
   a=j*math.pi/16;b=(j+1)*math.pi/16
   def arc(r,t):return (s*.928,.43+r*math.sin(t),zc+r*math.cos(t))
   poly('trim',arc(.40,a),arc(.43,a),arc(.43,b),arc(.40,b))
# Front and rear glazing, spoiler.
poly('glass',(-.67,1.15,1.038),(.67,1.15,1.038),(.64,1.69,.14),(-.64,1.69,.14))
poly('glass',(-.65,1.19,-1.955),(-.62,1.67,-1.69),(.62,1.67,-1.69),(.65,1.19,-1.955))
box('body',-.73,.73,1.62,1.67,-1.91,-1.63)
# Grille and bumper with separate light meshes.
box('trim',-.53,.53,.60,.85,2.11,2.139)
for y in (.64,.71,.78):box('chrome',-.49,.49,y,y+.024,2.139,2.152)
box('trim',-.65,.65,.45,.55,2.04,2.13)
box('trim',-.64,.64,.42,.56,-2.15,-2.05)
for s in (-1,1):
 sig='left_signal' if s<0 else 'right_signal'
 def front(x,y,z=2.145):return(s*x,y,z)
 poly('head_low',front(.52,.88,2.11),front(.79,.80,2.09),front(.76,.94,2.02),front(.48,.96,2.02))
 poly('head_high',front(.51,.88,2.115),front(.65,.85,2.11),front(.64,.91,2.08),front(.51,.93,2.08))
 poly(sig,front(.68,.83,2.11),front(.79,.81,2.09),front(.77,.85,2.085),front(.68,.87,2.09))
 def rear(x,y,z=-2.14):return(s*x,y,z)
 poly('tail_low',rear(.48,.94),rear(.76,.87,-2.12),rear(.77,1.04,-2.11),rear(.49,1.06,-2.10))
 poly(sig,rear(.55,.91,-2.15),rear(.76,.88,-2.13),rear(.75,.94,-2.13),rear(.55,.97,-2.14))
# Four true 3D tires, inset alloy hubs, five two-tone spokes.
for s in (-1,1):
 for zc in (-1.38,1.35):
  yc=.40
  def circle(x,r,t):return(x,yc+r*math.cos(t),zc+r*math.sin(t))
  rings=[(s*.72,.32),(s*.76,.39),(s*.94,.40),(s*1.01,.35),(s*1.01,.255)]
  for (x,r),(xx,rr) in zip(rings,rings[1:]):
   for j in range(24):
    a=j*math.tau/24;b=(j+1)*math.tau/24
    poly('rubber',circle(x,r,a),circle(xx,rr,a),circle(xx,rr,b),circle(x,r,b))
  for j in range(24):
   a=j*math.tau/24;b=(j+1)*math.tau/24
   poly('rim',circle(s*1.015,.25,a),circle(s*1.015,.205,a),circle(s*1.015,.205,b),circle(s*1.015,.25,b))
   tri('trim',(s*1.005,yc,zc),circle(s*1.005,.21,a),circle(s*1.005,.21,b))
  for j in range(5):
   a=j*math.tau/5
   poly('rim',circle(s*1.022,.055,a-.36),circle(s*1.022,.20,a-.10),circle(s*1.022,.20,a+.10),circle(s*1.022,.055,a+.36))
  for j in range(12):tri('rim',(s*1.027,yc,zc),circle(s*1.027,.075,j*math.tau/12),circle(s*1.027,.075,(j+1)*math.tau/12))
# glTF 2 binary container; each material is one primitive.
binary=bytearray(); views=[]; acc=[]; primitives=[]; materials=[]
for mi,(name,attrs) in enumerate(M.items()):
 color,metal,rough=attrs
 materials.append({'name':name,'pbrMetallicRoughness':{'baseColorFactor':color,'metallicFactor':metal,'roughnessFactor':rough},'doubleSided':True})
 vertices=geo[name]; assert vertices
 at={}
 for ix,key in enumerate(('POSITION','NORMAL')):
  vals=[v[ix] for v in vertices];offset=len(binary)
  for v in vals:binary.extend(struct.pack('<3f',*v))
  views.append({'buffer':0,'byteOffset':offset,'byteLength':len(binary)-offset,'target':34962})
  a={'bufferView':len(views)-1,'componentType':5126,'count':len(vals),'type':'VEC3'}
  if ix==0:a.update(min=[min(v[i] for v in vals) for i in range(3)],max=[max(v[i] for v in vals) for i in range(3)])
  acc.append(a);at[key]=len(acc)-1
 primitives.append({'attributes':at,'material':mi,'mode':4})
doc={'asset':{'version':'2.0','generator':'Rush original SUV procedural model'},'scene':0,'scenes':[{'nodes':[0]}],'nodes':[{'mesh':0}],'meshes':[{'primitives':primitives}],'materials':materials,'buffers':[{'byteLength':len(binary)}],'bufferViews':views,'accessors':acc}
j=json.dumps(doc,separators=(',',':')).encode();j+=b' '*(-len(j)%4)
glb=struct.pack('<4sII',b'glTF',2,12+8+len(j)+8+len(binary))+struct.pack('<I4s',len(j),b'JSON')+j+struct.pack('<I4s',len(binary),b'BIN\0')+binary
assert len(glb)<500_000 and sum(len(v) for v in geo.values())//3<3000
path=Path(sys.argv[1]);path.parent.mkdir(parents=True,exist_ok=True);path.write_bytes(glb)
print(f'Original Rush GLB: {len(glb)} bytes, {sum(len(v) for v in geo.values())//3} triangles, {len(M)} materials')
