"""Generate two original sculptural store emblems in the existing matte card art direction.
Run with: blender -b --python design-system/morekart/render_live_emblems.py
No external models, textures or account data.
"""
import bpy, math, subprocess
from pathlib import Path
from mathutils import Vector, Matrix
ROOT=Path(__file__).resolve().parents[2]
DEST=ROOT/'app/src/main/assets/mascots'

def srgb_to_linear(v):
    return v/12.92 if v<=.04045 else ((v+.055)/1.055)**2.4

def material(name,h,roughness=.34,metallic=.08):
    c=tuple(srgb_to_linear(int(h[i:i+2],16)/255) for i in (0,2,4))
    m=bpy.data.materials.new(name);m.diffuse_color=(*c,1);m.use_nodes=True
    p=m.node_tree.nodes.get('Principled BSDF');p.inputs['Base Color'].default_value=(*c,1)
    p.inputs['Roughness'].default_value=roughness;p.inputs['Metallic'].default_value=metallic
    return m

def bevel(obj,width=.07):
    b=obj.modifiers.new('Soft machined edges','BEVEL');b.width=width;b.segments=6
    obj.modifiers.new('Weighted surface normals','WEIGHTED_NORMAL')
    return obj

def mat(obj,m):
    obj.data.materials.append(m);return obj

def rounded_tile(m):
    bpy.ops.mesh.primitive_cube_add(size=1,location=(0,0,0))
    o=bpy.context.object;o.scale=(2.65,2.65,.43)
    bpy.ops.object.transform_apply(location=False,rotation=False,scale=True)
    return mat(bevel(o,.20),m)

def cyl(radius,depth,z,m):
    bpy.ops.mesh.primitive_cylinder_add(vertices=128,radius=radius,depth=depth,location=(0,0,z))
    o=bpy.context.object
    for p in o.data.polygons:p.use_smooth=True
    return mat(bevel(o,.055),m)

def ring(radius,minor,z,m):
    bpy.ops.mesh.primitive_torus_add(major_segments=128,minor_segments=24,major_radius=radius,minor_radius=minor,location=(0,0,z))
    o=bpy.context.object
    for p in o.data.polygons:p.use_smooth=True
    return mat(o,m)

def raised_text(text,size,loc,m,italic=False):
    bpy.ops.object.text_add(location=loc);o=bpy.context.object
    o.data.body=text;o.data.align_x='CENTER';o.data.align_y='CENTER';o.data.size=size
    font='/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold'+('Oblique' if italic else '')+'.ttf'
    o.data.font=bpy.data.fonts.load(font)
    o.data.extrude=.049;o.data.bevel_depth=.025;o.data.bevel_resolution=4
    return mat(o,m)

def tube(points,m,z=.255):
    c=bpy.data.curves.new('Raised rounded corner','CURVE');c.dimensions='3D';c.resolution_u=16
    c.bevel_depth=.075;c.bevel_resolution=5;c.use_fill_caps=True
    s=c.splines.new('POLY');s.points.add(len(points)-1)
    for p,(x,y) in zip(s.points,points):p.co=(x,y,z,1)
    o=bpy.data.objects.new('Raised bracket',c);bpy.context.collection.objects.link(o);return mat(o,m)

def leaf(m):
    # Lens shaped leaf with a real, softly curved surface.
    verts=[];faces=[];n=36
    for i in range(n+1):
        t=i/n;length=-.50+t;w=.21*math.sin(math.pi*t)
        for j in range(16):
            a=2*math.pi*j/16
            verts.append((length,w*math.cos(a),.105*math.sin(math.pi*t)*math.sin(a)))
    for i in range(n):
        for j in range(16):
            k=i*16+j;l=i*16+(j+1)%16
            faces.append((k,l,l+16,k+16))
    mesh=bpy.data.meshes.new('Leaf');mesh.from_pydata(verts,[],faces);mesh.update()
    o=bpy.data.objects.new('Sculpted green leaf',mesh);bpy.context.collection.objects.link(o)
    o.location=(.43,.88,.34);o.rotation_euler[2]=math.radians(25)
    for p in mesh.polygons:p.use_smooth=True
    return mat(o,m)

def camera_light():
    sc=bpy.context.scene;sc.render.engine='CYCLES';sc.cycles.samples=128;sc.cycles.use_denoising=False
    sc.render.resolution_x=sc.render.resolution_y=512;sc.render.resolution_percentage=100
    sc.render.film_transparent=True;sc.render.image_settings.file_format='PNG';sc.render.image_settings.color_mode='RGBA'
    sc.world.use_nodes=True;sc.world.node_tree.nodes['Background'].inputs['Strength'].default_value=.28
    sc.view_settings.view_transform='AgX';sc.view_settings.look='AgX - Medium High Contrast'
    bpy.ops.object.camera_add(location=(-2.0,-1.6,8.5));cam=bpy.context.object
    back=cam.location.normalized();right=Vector((0,1,0)).cross(back).normalized();up=back.cross(right)
    cam.rotation_euler=Matrix((right,up,back)).transposed().to_euler()
    cam.data.type='ORTHO';cam.data.ortho_scale=3.85;sc.camera=cam
    for loc,power,size in [((-3.5,4.0,6.0),620,4.0),((4.0,-1.5,4.0),280,3.8),((1,5,1.3),220,2.5)]:
        bpy.ops.object.light_add(type='AREA',location=loc);o=bpy.context.object;o.data.energy=power;o.data.shape='DISK';o.data.size=size
        o.rotation_euler=(Vector((0,0,0))-o.location).to_track_quat('-Z','Y').to_euler()

for store in ('magnit','pyaterochka'):
    bpy.ops.object.select_all(action='SELECT');bpy.ops.object.delete(use_global=False)
    red=material('Brand red','E6000E' if store=='magnit' else 'E52322',.31,.08)
    white=material('Ivory white','FCFCF7',.3,.03)
    if store=='magnit':
        rounded_tile(red)
        raised_text('M',1.70,(0,.02,.28),white)
        upper=[(-1.03,-.20)]+[( -.79+.24*math.cos(math.radians(a)),.79+.24*math.sin(math.radians(a))) for a in range(180,89,-5)]+[(.96,1.03)]
        tube(upper,white)
        tube([(-x,-y) for x,y in upper],white)
    else:
        cyl(1.37,.43,0,red);ring(1.09,.055,.25,white)
        raised_text('5',1.90,(-.05,-.03,.28),white,True)
        leaf(material('Brand leaf','00923A',.35,.04))
    camera_light();out=Path('/tmp')/f'checkout-{store}.png'
    bpy.context.scene.render.filepath=str(out);bpy.ops.render.render(write_still=True)
    subprocess.run(['magick',str(out),'-strip','-quality','94',str(DEST/f'{store}.webp')],check=True)
