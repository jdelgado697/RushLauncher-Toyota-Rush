"""Original Toyota Rush (2018–2021 generation) visual reconstruction.
Dimensions from Toyota 2020 Chile brochure: 4.435 x 1.695 x 1.705 m, WB 2.685.
Original procedural geometry, no source photograph/texture reproduced.
Run: blender -b -t 4 -P build_toyota_rush.py -- OUTPUT_DIR [--render]
"""
import bpy, math, sys, os
from mathutils import Vector
from math import sin,cos,pi,sqrt
args=sys.argv[sys.argv.index('--')+1:] if '--' in sys.argv else ['.']
out=os.path.abspath(args[0]);os.makedirs(out,exist_ok=True)
bpy.ops.object.select_all(action='SELECT');bpy.ops.object.delete(use_global=False)
def mat(name,col,metal=0,rough=.4):
    m=bpy.data.materials.new(name);m.diffuse_color=(*col,1);m.use_nodes=True
    b=m.node_tree.nodes.get('Principled BSDF');b.inputs['Base Color'].default_value=(*col,1);b.inputs['Metallic'].default_value=metal;b.inputs['Roughness'].default_value=rough
    return m
paint=mat('1E7 plata metalizado',(.40,.45,.50),.65,.30)
paintdark=mat('Carrocería sombreada',(.36,.40,.43),.65,.34)
glass=mat('Cristales tintados',(.026,.043,.058),.38,.17)
black=mat('Plástico negro satinado',(.007,.009,.012),.0,.66)
gblack=mat('Negro parrilla',(.006,.008,.010),.02,.45)
rubber=mat('Neumáticos',(.018,.020,.022),.0,.87)
tread=mat('Dibujo de neumáticos',(.032,.034,.035),.0,.85)
alloy=mat('Aluminio diamantado',(.57,.60,.62),.78,.24)
rimdark=mat('Fondo llanta',(.047,.050,.052),.69,.42)
chrome=mat('Cromo',(.72,.75,.77),.92,.16)
head=mat('Óptica LED',(.67,.82,.91),.27,.16)
headinner=mat('Óptica oscura',(.09,.13,.17),.4,.2)
red=mat('Pilotos rojos',(.48,.014,.021),.22,.21)
redbright=mat('Lente roja',(.81,.033,.045),.15,.23)
white=mat('Reflectante claro',(.77,.79,.80),.30,.23)
plate=mat('Matrícula neutra',(.79,.81,.83),.0,.45)
seam=mat('Juntas carrocería',(.065,.075,.08),.18,.48)
objs=[]
def mesh(name,verts,faces,m,smooth=False):
    me=bpy.data.meshes.new(name);me.from_pydata(verts,[],faces);me.update()
    ob=bpy.data.objects.new(name,me);bpy.context.collection.objects.link(ob);ob.data.materials.append(m)
    if smooth:
        for p in me.polygons:p.use_smooth=True
    objs.append(ob);return ob
def poly(name,pts,m,thick=0.0):
    ob=mesh(name,pts,[tuple(range(len(pts)))],m)
    if thick:
        mod=ob.modifiers.new('Grosor','SOLIDIFY');mod.thickness=thick
        bpy.context.view_layer.objects.active=ob;bpy.ops.object.modifier_apply(modifier=mod.name)
    return ob
def tube(name,pts,r,m,closed=False,res=6):
    # Mesh tube around 3D path, round cross-section.
    vs=[];fs=[];n=len(pts)
    for i,p in enumerate(map(Vector,pts)):
        prev=Vector(pts[(i-1)%n]) if closed or i>0 else p
        nex=Vector(pts[(i+1)%n]) if closed or i<n-1 else p
        v=(nex-prev).normalized()
        ref=Vector((0,0,1)) if abs(v.z)<.93 else Vector((0,1,0))
        a=v.cross(ref).normalized();b=v.cross(a).normalized()
        for j in range(res):
            q=p+r*(cos(j*2*pi/res)*a+sin(j*2*pi/res)*b);vs.append(tuple(q))
    for i in range(n if closed else n-1):
        z=(i+1)%n
        for j in range(res):fs.append((i*res+j,i*res+(j+1)%res,z*res+(j+1)%res,z*res+j))
    return mesh(name,vs,fs,m,True)
def cube(name,loc,scale,m,bevel=.03):
    bpy.ops.mesh.primitive_cube_add(size=1,location=loc);ob=bpy.context.object;ob.name=name
    ob.scale=scale;bpy.ops.object.transform_apply(location=False,rotation=False,scale=True)
    ob.data.materials.append(m)
    if bevel:
        mod=ob.modifiers.new('Soft edge','BEVEL');mod.width=bevel;mod.segments=3
        mod2=ob.modifiers.new('Normals','WEIGHTED_NORMAL')
        bpy.ops.object.modifier_apply(modifier=mod.name);bpy.ops.object.modifier_apply(modifier=mod2.name)
    objs.append(ob);return ob
def ellipsoid(name,loc,scale,m,seg=20,rings=12):
    bpy.ops.mesh.primitive_uv_sphere_add(segments=seg,ring_count=rings,location=loc);o=bpy.context.object;o.name=name;o.scale=scale;bpy.ops.object.transform_apply(location=False,rotation=False,scale=True);o.data.materials.append(m)
    for p in o.data.polygons:p.use_smooth=True
    objs.append(o);return o
# Scale and silhouette. Negative X is nose, positive X is tail.
front=-1.365;rear=1.320;wheel_z=.346;radius=.342;half=.8475
# Profile stations: x, maximum half width, upper shoulder/hood height, bottom sill.
stations=[(-2.214,.57,.90,.38),(-2.19,.70,.984,.30),(-2.11,.775,1.020,.245),(-1.94,.825,1.066,.235),(-1.55,.846,1.092,.225),(-1.20,.847,1.105,.224),(-.83,.838,1.13,.225),(-.30,.826,1.16,.225),(.25,.822,1.182,.228),(.82,.831,1.20,.232),(1.32,.846,1.213,.23),(1.73,.841,1.224,.232),(1.99,.81,1.229,.255),(2.15,.755,1.208,.30),(2.218,.66,1.165,.38)]
def lerp(vals,x):
    for a,b in zip(vals,vals[1:]):
        if a[0]<=x<=b[0]:
            f=(x-a[0])/(b[0]-a[0]);return tuple(a[k]*(1-f)+b[k]*f for k in range(1,len(a)))
    return tuple((vals[0] if x<vals[0][0] else vals[-1])[1:])
def arch(x):
    t=.235
    for cx in (front,rear):
        dx=abs(x-cx);rr=.405
        if dx<rr:t=max(t,wheel_z+sqrt(max(0,rr*rr-dx*dx)))
    return t
xs=sorted(set([v[0] for v in stations]+[round(-2.214+i*(4.432/108),5) for i in range(109)]+[cx+d for cx in (front,rear) for d in [-.405,-.395,-.38,-.35,.35,.38,.395,.405]]))
def sidewidth(x,z):
    w,top,bottom=lerp(stations,x);q=max(0,min(1,(z-bottom)/(top-bottom)))
    # side sculpt: pinched lower sill and crisp shoulder; flared wheel fenders
    return w*(.92+.11*sin(pi*q/1.4)-.025*q)
# Main lower shell. Longitudinal strips across 12 rings. Wheels cut into the side surface.
vs=[];fs=[]
for x in xs:
    w,top,low=lerp(stations,x);bot=max(low,arch(x))
    ring=[(0,top+.035),(.52*w,top+.025),(.86*w,top-.005),(.985*w,top-.045),(sidewidth(x,top-.18),top-.18)]
    for z in (max(bot+.035,top-.34),max(bot+.016,bot+(top-bot)*.25),bot):
        ring.append((sidewidth(x,z)*(.985 if z==bot else 1),z))
    ring += [(w*.74,bot-.015),(0,bot-.035)]
    ring+= [(-yy,zz) for yy,zz in ring[-2:0:-1]]
    vs.extend((x,y,z) for y,z in ring)
n=len(ring)
for i in range(len(xs)-1):
    for j in range(n):fs.append((i*n+j,i*n+(j+1)%n,(i+1)*n+(j+1)%n,(i+1)*n+j))
fs.append(tuple(reversed(range(n))));fs.append(tuple((len(xs)-1)*n+j for j in range(n)))
body=mesh('Carrocería principal con pasos de rueda',vs,fs,paint,True)
cube('Piso inferior',(.0,0,.265),(2.45,1.21,.14),black,.035)
# Arch trim follows both cutouts and actual fender curvature.
for cx in (front,rear):
    for s in (-1,1):
        v=[];f=[]
        for i in range(35):
            th=pi*i/34
            for rad in (.404,.443):
                x=cx+rad*cos(th);z=wheel_z+rad*sin(th)
                y=s*(sidewidth(x,z)+.024)
                v.append((x,y,z))
        for i in range(34):f.append((2*i,2*i+1,2*i+3,2*i+2))
        mesh('Molduras de pasos de rueda',v,f,black,True)
        # black wheel well backing, set inboard of visible tire
        pp=[(cx+.407*cos(pi*i/34),s*.62,wheel_z+.407*sin(pi*i/34)) for i in range(35)]
        tube('Borde interior del paso',pp,.025,black)
# Black side skirts, small metallic garnish.
for s in (-1,1):
    poly('Faldón lateral negro',[(front+.42,s*.788,.28),(rear-.42,s*.789,.28),(rear-.42,s*.784,.36),(front+.42,s*.79,.36)],black,.025)
    tube('Perfil estribo',[(front+.43,s*.792,.36),(-.3,s*.801,.362),(.65,s*.798,.365),(rear-.43,s*.789,.36)],.009,paintdark)
# cabin: x, lower window sill z, lower halfwidth, upper roof z, upper width
cab=[(-1.255,1.095,.70,1.095,.70),(-1.05,1.12,.735,1.29,.66),(-.69,1.145,.754,1.59,.61),(-.40,1.158,.765,1.657,.64),(.22,1.18,.764,1.667,.644),(.82,1.20,.754,1.651,.635),(1.42,1.22,.728,1.614,.603),(1.79,1.23,.68,1.574,.55),(2.015,1.212,.64,1.43,.55),(2.115,1.2,.61,1.226,.60)]
# top + side surface generally dark; window pillars and roof overlay follow cabin interpolation.
def cabvals(x):return lerp(cab,x)
def cabside(x,t,s,lift=0):
    base,w,roof,wr=cabvals(x);z=base+(roof-base)*t
    y=w+(wr-w)*t+.012*sin(pi*t)
    return (x,s*(y+lift),z)
def cabroof(x,u):
    base,w,roof,wr=cabvals(x);return (x,u*wr,roof+.020*(1-u*u))
# Cabin glass envelope, smooth quads.
vx=[];fx=[]
for x,*_ in cab:
    pts=[cabside(x,t,1) for t in (0,.33,.67,1)]
    pts += [cabroof(x,u) for u in (.5,0,-.5)]
    pts += [cabside(x,t,-1) for t in (1,.67,.33,0)]
    vx+=pts
nc=len(pts)
for i in range(len(cab)-1):
    for j in range(nc-1):fx.append((i*nc+j,i*nc+j+1,(i+1)*nc+j+1,(i+1)*nc+j))
mesh('Cristales panorámicos y parabrisas',vx,fx,glass,True)
# Broad solid top roof, leave forward and rear sloping windshields.
rv=[];rf=[]
roofxs=[-.69,-.52,-.40,-.1,.22,.52,.82,1.12,1.42,1.66,1.79]
for x in roofxs:
    for u in [-1,-.66,-.33,0,.33,.66,1]: rv.append(tuple([*cabroof(x,u)[:2],cabroof(x,u)[2]+.012]))
for i in range(len(roofxs)-1):
    for j in range(6):rf.append((i*7+j,i*7+j+1,(i+1)*7+j+1,(i+1)*7+j))
mesh('Techo metálico',rv,rf,paint,True)
# Side body color boundaries, window dividers and chrome/black seals; belt rises towards rear.
for s in (-1,1):
    def wp(x,t,l=.015):return cabside(x,t,s,l)
    # A pillar leading edge, roof rail surrounding glass
    tube('Pilar A plateado',[wp(-1.20,0),wp(-1.05,.91),wp(-.69,.98),wp(-.40,.98)],.034,paint)
    points=[wp(x,.96,.012) for x in [-.71,-.50,-.4,.22,.82,1.42,1.79]]
    tube('Marco superior de cristales',points,.032,paint)
    tube('Moldura ascendente bajo cristales',[wp(x,.025,.016) for x in [-1.22,-1.05,-.69,-.40,.22,.82,1.42,1.79,2.02]],.025,paint)
    # B/C upright pillars – wide black trim, narrower rear sail panel.
    for x,w in [(.05,.083),(.98,.092)]:
        poly('Pilar negro',[wp(x-w/2,0,.035),wp(x+w/2,0,.035),wp(x-.045+w/2,.97,.035),wp(x-.045-w/2,.97,.035)],black,.014)
    poly('Pilar D',[wp(1.72,0,.016),wp(2.105,0,.017),wp(2.015,1,.017),wp(1.79,.99,.018)],paint,.012)
    # Door seams from shoulder to sill on side, front and rear
    for pts in [[(-1.12,1.099),(-1.09,.86),(-.94,.68),(-.90,.40),(-.88,.31)],
                [(.07,1.195),(.065,.83),(.07,.48),(.12,.32)],
                [(1.035,1.224),(1.035,.95),(1.02,.80),(.98,.66),(1.02,.38)]]:
        tube('Junta de puerta',[(x,s*(sidewidth(x,z)+.007),z) for x,z in pts],.0048,seam)
    # Side character lines (the Rush signature angular rising crease)
    tube('Línea esculpida lateral',[(x,s*(sidewidth(x,z)+.006),z) for x,z in [(-1.85,.91),(-1.2,.96),(-.35,.985),(.45,1.025),(1.25,1.07),(1.93,1.135)]],.007,paintdark)
    for x,z in [(-.13,1.052),(.86,1.108)]:
        ellipsoid('Hueco manilla',(x,s*(sidewidth(x,z)+.006),z),(.112,.022,.029),seam,18,8)
        ellipsoid('Manilla cromada',(x-.012,s*(sidewidth(x,z)+.026),z+.005),(.081,.025,.014),chrome,18,8)
    # Door mirrors painted shell and black base and reflective plate.
    cube('Soporte retrovisor',(-.94,s*.765,1.23),(.135,.155,.055),black,.019)
    ellipsoid('Retrovisor exterior',(-.957,s*.915,1.27),(.145,.105,.073),paint,24,12)
    ellipsoid('Espejo',(-.836,s*.916,1.27),(.017,.085,.055),glass,18,10)
    tube('Intermitente espejo',[(-1.037,s*.973,1.263),(-.96,s*1.011,1.267),(-.88,s*.975,1.269)],.008,head)
    # Roof rails. Maximum exterior height ~1.705.
    rail=[(-.55,s*.49,1.665),(-.30,s*.51,1.681),(.25,s*.51,1.683),(.90,s*.49,1.673),(1.49,s*.46,1.650)]
    tube('Barras longitudinales de techo',rail,.022,black,False,10)
    for x,z in [(-.52,1.645),(1.44,1.615)]:cube('Soporte de barra',(x,s*.49,z),(.17,.063,.07),black,.016)
# Front-specific fascia. X is near the front end; different X per Y wraps toward fenders.
# Conformal facia panels: ray project every tessellated vertex onto the
# actual outer shell; lenses and vents sit flush, rather than floating.
bpy.context.view_layer.update()
def project(y,z,forward,off=0):
    direction=Vector((1 if forward else -1,0,0));start=-3 if forward else 3
    for i in range(11):
        yy=y*(1-i*.014);zz=z+(0.78-z)*i*.032
        hit,loc,n,idx=body.ray_cast(Vector((start,yy,zz)),direction)
        if hit:
            distance=.003+abs(off)*.38
            return (loc.x-(distance if forward else -distance),loc.y,loc.z)
    return ((-2.24 if forward else 2.24),y,z)
def fp(y,z,shift=0):return project(y,z,True,shift)
def projected_panel(name,yzs,m,forward,off):
    from mathutils.geometry import tessellate_polygon
    vs=[];fs=[]
    def add(a,b,c,depth):
        if depth:
            ab=(a+b)*.5;bc=(b+c)*.5;ca=(c+a)*.5
            add(a,ab,ca,depth-1);add(ab,b,bc,depth-1);add(ca,bc,c,depth-1);add(ab,bc,ca,depth-1)
        else:
            idx=len(vs);vs.extend(project(v.x,v.y,forward,off) for v in (a,b,c));fs.append((idx,idx+1,idx+2))
    points=[Vector((y,z,0)) for y,z in yzs]
    for a,b,c in tessellate_polygon([points]):
        if isinstance(a,int):a,b,c=points[a],points[b],points[c]
        add(a,b,c,3)
    return mesh(name,vs,fs,m,False)
def fpanel(name,yzs,m,off=0,thick=.008):return projected_panel(name,yzs,m,True,off)
def sidepatch(name,xzs,s,m,offset=.009):
    from mathutils.geometry import tessellate_polygon
    vs=[];fs=[]
    def pos(v):
        ok,p,n,i=body.ray_cast(Vector((v.x,s*1.4,v.y)),Vector((0,-s,0)))
        if ok:return (p.x,p.y+s*offset,p.z)
        return (v.x,s*sidewidth(v.x,v.y),v.y)
    def add(a,b,c,n):
        if n:
            ab=(a+b)*.5;bc=(b+c)*.5;ca=(c+a)*.5
            add(a,ab,ca,n-1);add(ab,b,bc,n-1);add(ca,bc,c,n-1);add(ab,bc,ca,n-1)
        else:
            i=len(vs);vs.extend(pos(v) for v in (a,b,c));fs.append((i,i+1,i+2))
    ps=[Vector((x,z,0)) for x,z in xzs]
    for a,b,c in tessellate_polygon([ps]):
        if isinstance(a,int):a,b,c=ps[a],ps[b],ps[c]
        add(a,b,c,2)
    return mesh(name,vs,fs,m)
# Black central inverse trapezoid, chrome edges with four trapezoid bars.
gr=[(-.515,.952),(.515,.952),(.478,.83),(.411,.656),(-.411,.656),(-.478,.83)]
fpanel('Parrilla frontal negra trapezoidal',gr,gblack,-.012)
tube('Marco cromado parrilla',[fp(y,z,-.024) for y,z in gr],.017,chrome,True)
for z in [.906,.849,.792,.735]:
    w=.48-((.906-z)*.30)
    tube('Lamas horizontales cromadas',[fp(y,z,-.027) for y in [-w,-w*.65,0,w*.65,w]],.014,chrome)
for s in [-1,1]:
    # Angular slim swept-back LED headlamp: face & side swept piece
    outline=[(.465,.974),(.776,1.044),(.792,.975),(.698,.898),(.482,.886)]
    fpanel('Carcasa de faro delantero',[(s*y,z) for y,z in outline],headinner,-.027,.012)
    outline2=[(.49,.96),(.76,1.026),(.77,.978),(.678,.917),(.501,.907)]
    fpanel('Cristal faro LED',[(s*y,z) for y,z in outline2],head,-.043,.007)
    tube('Firma LED frontal',[fp(s*y,z,-.05) for y,z in [(.519,.935),(.625,.945),(.704,.970),(.752,.998)]],.014,white)
    sidepatch('Óptica delantera lateral', [(-2.082,.950),(-1.895,1.031),(-1.91,.995),(-2.065,.919)],s,head,.006)
    # Light housing black tall triangle low bumper
    fog=[(.51,.66),(.73,.693),(.759,.448),(.67,.352),(.548,.388)]
    fpanel('Bisel neblinero negro',[(s*y,z) for y,z in fog],black,-.018)
    ellipsoid('Neblinero redondo',fp(s*.637,.477,-.04),(.017,.052,.052),head,24,12)
    tube('Contorno neblinero',[fp(s*y,z,-.035) for y,z in [(.535,.643),(.694,.66),(.724,.52),(.684,.402)]],.014,paintdark)
# Lower air intake and bumper skid.
fpanel('Toma de aire inferior',[(-.44,.50),(.44,.50),(.506,.365),(.38,.285),(-.38,.285),(-.506,.365)],gblack,-.016)
for z in [.343,.381,.419,.457]:
    tube('Rejilla inferior',[fp(y,z,-.03) for y in [-.41,-.21,0,.21,.41]],.011,black)
fpanel('Protector frontal inferior',[(-.48,.291),(.48,.291),(.37,.24),(-.37,.24)],paintdark,-.03)
# Wrapped lower bumper inserts continue from the frontal sculpt into the wheel arch.
for s in (-1,1):
    poly('Inserto lateral parachoques delantero',[(-2.16,s*.70,.40),(-2.088,s*.771,.35),(-1.80,s*.803,.27),(-1.81,s*.818,.38),(-2.10,s*.785,.50)],black,.006)
# Front display plate lower center
fpanel('Matrícula delantera neutra',[(-.225,.624),(.225,.624),(.225,.51),(-.225,.51)],plate,-.052,.008)
# Toyota three ellipses, original geometry, reflective rings.
def badge(name,center,scale,frontface):
    x,y,z=center;sign=-1 if frontface else 1
    for a,b,dy,dz in [(1,.60,0,0),(.25,.56,0,0),(.85,.22,0,.13)]:
        pp=[(x+sign*.002*cos(t), y+scale*(dy+a*cos(t)),z+scale*(dz+b*sin(t))) for t in [i*2*pi/36 for i in range(36)]]
        tube(name,pp,.006,chrome,True,6)
badge('Emblema frontal Toyota',fp(0,.914,-.058),.072,True)
# Hood creases and smoothly sculpted front shoulder.
for s in (-1,1):
    tube('Nervio de capó',[(-2.11,s*.48,1.042),(-1.87,s*.48,1.096),(-1.52,s*.49,1.128),(-1.19,s*.53,1.146)],.006,paintdark)
    tube('Junta capó lateral',[(-2.02,s*.69,1.073),(-1.66,s*.74,1.106),(-1.27,s*.72,1.135)],.004,seam)
# Rear fascia wrap.
def rp(y,z,off=0):return project(y,z,False,off)
def rpanel(name,yzs,m,off=0,thick=.008):return projected_panel(name,yzs,m,False,off)
# Rear hatch and its panel character. broad taillight clusters across hatch.
for s in (-1,1):
    o=[(.275,1.139),(.685,1.193),(.719,1.15),(.709,1.041),(.516,1.022),(.32,1.066)]
    rpanel('Piloto trasero horizontal rojo',[(s*y,z) for y,z in o],red,.017,.008)
    o=[(.315,1.116),(.675,1.17),(.696,1.145),(.68,1.103),(.342,1.077)]
    rpanel('Banda roja piloto trasero',[(s*y,z) for y,z in o],redbright,.029,.006)
    o=[(.43,1.075),(.685,1.095),(.698,1.07),(.662,1.047),(.452,1.049)]
    rpanel('Banda transparente reversa',[(s*y,z) for y,z in o],white,.031,.006)
    sidepatch('Piloto lateral trasero', [(1.835,1.167),(2.11,1.177),(2.13,1.100),(2.03,1.068),(1.85,1.122)],s,red,.007)
    tube('Junta portón',[(2.098,s*.61,1.405),(2.186,s*.606,1.21),(2.2,s*.585,.99),(2.2,s*.487,.61)],.005,seam)
    rpanel('Reflector trasero inferior',[(s*y,z) for y,z in [(.52,.48),(.723,.51),(.694,.409),(.54,.39)]],red,.017)
rpanel('Bajo parachoques posterior',[(-.65,.47),(.65,.47),(.66,.36),(.51,.251),(-.51,.251),(-.66,.36)],black,.013)
rpanel('Protector posterior plata',[(-.47,.321),(.47,.321),(.40,.26),(-.40,.26)],paintdark,.026)
rpanel('Hueco matrícula trasera',[(-.36,.94),(.36,.94),(.323,.68),(-.323,.68)],paintdark,.016)
rpanel('Matrícula posterior neutra',[(-.245,.865),(.245,.865),(.245,.742),(-.245,.742)],plate,.047)
tube('Moldura cromada portón',[rp(y,.976,.021) for y in [-.32,-.18,0,.18,.32]],.014,chrome)
badge('Emblema Toyota trasero',rp(0,1.09,.05),.062,False)
# lower rear bumper wrap; image reference has a dark lower bumper.
for s in (-1,1):
    poly('Inserto lateral parachoques posterior',[(1.76,s*.799,.27),(2.095,s*.749,.29),(2.18,s*.708,.34),(2.12,s*.755,.45),(1.76,s*.814,.39)],black,.008)
# rear roof spoiler, wiper, third brake light, front windshield wipers.
cube('Alerón superior trasero',(1.825,0,1.595),(.28,1.17,.074),paint,.035)
cube('Tercera luz de freno',(1.963,0,1.568),(.025,.47,.019),redbright,.006)
tube('Limpiaparabrisas trasero',[(2.074,0,1.278),(2.04,-.39,1.333)],.009,black)
tube('Escobilla posterior',[(2.043,-.405,1.338),(2.036,-.08,1.355)],.01,black)
for s in (-1,1):
    tube('Limpiaparabrisas frontal',[(-1.232,s*.43,1.125),(-1.16,s*.15,1.186)],.009,black)
# Wheels: lathed realistic tire, sidewall, alloy split spokes.
def lathe_y(name,cx,cy,cz,profile,m,n=64):
    vv=[];ff=[];k=len(profile)
    for yy,r in profile:
        for i in range(n):
            a=i*2*pi/n;vv.append((cx+r*cos(a),cy+yy,cz+r*sin(a)))
    for j in range(k-1):
        for i in range(n):ff.append((j*n+i,j*n+(i+1)%n,(j+1)*n+(i+1)%n,(j+1)*n+i))
    return mesh(name,vv,ff,m,True)
for x in (front,rear):
    for s in (-1,1):
        cy=s*.722
        profile=[(-.099,.216),(-.109,.25),(-.108,.292),(-.093,.325),(-.066,.342),(.066,.342),(.093,.325),(.108,.292),(.109,.25),(.099,.216),(-.099,.216)]
        lathe_y('Neumático 215/65 R16',x,cy,wheel_z,profile,rubber)
        # three circumferential tread channels on tire
        for dy in (-.047,0,.047):
            pp=[(x+.3425*cos(i*2*pi/72),cy+dy,wheel_z+.3425*sin(i*2*pi/72)) for i in range(72)]
            tube('Canal longitudinal neumático',pp,.0029,tread,True,5)
        disc=lathe_y('Llanta interior',x,cy,wheel_z,[(-.09,.0),(-.09,.215),(.09,.215),(.09,.0)],rimdark)
        # Rim diamond face and five pairs of spokes.
        oy=cy+s*.112
        lathe_y('Aro aluminio',x,oy,wheel_z,[(-.011,.20),(-.006,.217),(.006,.217),(.012,.203),(-.011,.20)],alloy)
        for i in range(5):
            ang=i*2*pi/5+.15
            for k in (-1,1):
                a=ang+k*.10
                def pt(r,aa,y=0):return (x+r*cos(aa),oy+s*y,wheel_z+r*sin(aa))
                poly('Radios dobles diamantados',[pt(.056,a-.12),pt(.195,a+k*.12-.065),pt(.208,a+k*.12+.045),pt(.067,a+.12)],alloy,.01)
        ellipsoid('Centro llanta',(x,oy+s*.014,wheel_z),(.064,.012,.064),alloy,24,12)
        for i in range(5):
            a=i*2*pi/5;ellipsoid('Pernos llanta',(x+.042*cos(a),oy+s*.027,wheel_z+.042*sin(a)),(.010,.009,.010),rimdark,10,6)
# Merge by material so output has bounded draw calls/nodes.
bpy.ops.object.select_all(action='DESELECT')
groups={}
for ob in objs:
    if ob.name in bpy.data.objects:
        groups.setdefault(ob.data.materials[0].name,[]).append(ob)
for name,grp in groups.items():
    bpy.ops.object.select_all(action='DESELECT')
    for ob in grp:ob.select_set(True)
    bpy.context.view_layer.objects.active=grp[0]
    if len(grp)>1:bpy.ops.object.join()
    ob=bpy.context.object;ob.name=name
    bpy.ops.object.transform_apply(location=True,rotation=True,scale=True)
# Fix face normals outward for all meshes (closed shapes, thin decorative patches double-sided).
for o in bpy.context.scene.objects:
    if o.type=='MESH':
        bpy.context.view_layer.objects.active=o;o.select_set(True)
        bpy.ops.object.mode_set(mode='EDIT');bpy.ops.mesh.select_all(action='SELECT');bpy.ops.mesh.normals_make_consistent(inside=False);bpy.ops.object.mode_set(mode='OBJECT');o.select_set(False)
bpy.ops.object.select_all(action='SELECT')
bpy.ops.export_scene.gltf(filepath=os.path.join(out,'rush_toyota_rush.glb'),export_format='GLB',use_selection=True,export_apply=True,export_yup=True,export_materials='EXPORT')
bpy.ops.wm.save_as_mainfile(filepath=os.path.join(out,'Toyota-Rush-2021-Reconstruccion.blend'))
if '--render' in args:
    # Offline presentation render with original scene, no external photo.
    bpy.ops.object.select_all(action='DESELECT')
    ground=mat('Studio floor',(.055,.075,.095),0,.64)
    cube('Piso estudio',(0,0,-.055),(200,200,.10),ground,0)
    scene=bpy.context.scene;scene.world.color=(.20,.20,.20)
    scene.render.engine='CYCLES';scene.cycles.samples=40;scene.cycles.use_denoising=False
    scene.render.resolution_x=1000;scene.render.resolution_y=650;scene.render.resolution_percentage=100;scene.render.image_settings.file_format='JPEG';scene.render.image_settings.quality=92
    scene.view_settings.view_transform='AgX'
    def light(name,loc,power,size,color):
        bpy.ops.object.light_add(type='AREA',location=loc);o=bpy.context.object;o.name=name;o.data.energy=power;o.data.shape='DISK';o.data.size=size;o.data.color=color;o.rotation_euler=(Vector((0,0,.7))-o.location).to_track_quat('-Z','Y').to_euler()
    light('Key',(-4,-5,6),1600,5,(.88,.95,1))
    light('Fill',(2,-2,4),1000,4,(1,.87,.74))
    light('Rim',(1,5,5),2000,4,(.70,.87,1))
    bpy.ops.object.camera_add();cam=bpy.context.object;scene.camera=cam;cam.data.type='ORTHO';cam.data.ortho_scale=5.9
    for name,loc in [('frontal',(-5.8,-7.1,3.4)),('trasera',(6.3,-6.8,3.2)),('lateral',(0,-9,2.05))]:
        cam.location=loc;cam.rotation_euler=(Vector((0,0,.80))-cam.location).to_track_quat('-Z','Y').to_euler()
        scene.render.filepath=os.path.join(out,name+'.jpg');bpy.ops.render.render(write_still=True)
