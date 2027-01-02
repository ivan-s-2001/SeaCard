"""Render the approved card material from the transparent, user-approved brand art.
Requires Inkscape and ImageMagick; no network or private data. Run from repository root.
"""
import base64, html, json, subprocess, tempfile, sys
from pathlib import Path
ROOT=Path(__file__).resolve().parents[2]
A=ROOT/'app/src/main/assets'
MAN=A/'morekart/manifest.json'
# These eleven stores had no upstream cover. Never overwrite the pre-existing originals.
NEW_ORIGINALS=set('aloe aprel bigam budzdorov druzhba eldorado highleague maksavit maxi poryadok start'.split())
def rgb(h):return tuple(bytes.fromhex(h.lstrip('#')))
def mix(a,b,t):return '#'+''.join(f'{round(x*(1-t)+y*t):02x}' for x,y in zip(rgb(a),rgb(b)))
def lum(c):
    q=[v/255 for v in rgb(c)]
    return sum(k*(x/12.92 if x<=.04045 else ((x+.055)/1.055)**2.4) for x,k in zip(q,(.2126,.7152,.0722)))
def contrast(a,b):
    x,y=lum(a),lum(b); return (max(x,y)+.05)/(min(x,y)+.05)
def text(x,y,s,size,c):
    return f'<text x="{x}" y="{y}" fill="{c}" font-family="Manrope,Inter,sans-serif" font-weight="700" font-size="{size}" letter-spacing="-0.8">{html.escape(s)}</text>'
with tempfile.TemporaryDirectory() as temp:
    temp=Path(temp)
    manifest=json.loads(MAN.read_text())
    only=set(sys.argv[1:])
    for r in manifest['items']:
        if only and r['file'] not in only:continue
        brand=r['brandAccent']; name=r['displayName']; filename=r['file']
        pale=mix(brand,'#F7F9F5',.89); tone=mix(brand,'#F7F9F5',.66); ink=mix(brand,'#091910',.68);rim=mix(brand,pale,.82)
        if contrast(pale,ink)<4.5:ink='#000000' if lum(pale)>.179 else '#FFFFFF'
        png=temp/'art.png'
        subprocess.run(['magick',str(A/'mascots'/filename),str(png)],check=True,capture_output=True)
        uri='data:image/png;base64,'+base64.b64encode(png.read_bytes()).decode()
        words=name.split()
        if len(name)>10 and len(words)>1:
            mid=(len(words)+1)//2; lines=[' '.join(words[:mid]),' '.join(words[mid:])]
        else:lines=[name]
        size=42 if max(map(len,lines))<11 else 34
        title=''.join(text(36,102+i*(size+1),line,size,ink) for i,line in enumerate(lines))
        svg=f'''<svg xmlns="http://www.w3.org/2000/svg" xmlns:xlink="http://www.w3.org/1999/xlink" width="600" height="381" viewBox="0 0 600 381"><defs><radialGradient id="g" cx="77%" cy="35%" r="80%"><stop stop-color="{tone}"/><stop offset="1" stop-color="{pale}"/></radialGradient><filter id="floor" x="-30%" y="-100%" width="160%" height="300%"><feGaussianBlur stdDeviation="8"/></filter></defs><rect width="600" height="381" fill="{pale}"/><path d="M470 -70 C266 -70 262 135 318 215 C358 282 305 397 395 465 H670 V-70Z" fill="url(#g)"/><path d="M483 -40 C324 -35 312 123 357 203 C401 282 343 403 428 441" stroke="{brand}" stroke-opacity=".22" stroke-width="1.5" fill="none"/><ellipse cx="432" cy="320" rx="108" ry="12" fill="{brand}" opacity=".18" filter="url(#floor)"/><image xlink:href="{uri}" x="223" y="12" width="380" height="380"/><path d="M36 39h37" stroke="{brand}" stroke-width="5" stroke-linecap="round"/>{title}<g transform="translate(39 320) scale(1.15)" stroke="{ink}" stroke-width="2.4" fill="none" stroke-linecap="round" stroke-linejoin="round"><path d="M1 7V2a1 1 0 0 1 1-1h5M19 1h5a1 1 0 0 1 1 1v5M25 19v5a1 1 0 0 1-1 1h-5M7 25H2a1 1 0 0 1-1-1v-5M1 13h24"/><path d="M7 8v10m5-10v10m5-10v10" opacity=".65"/></g></svg>'''
        f=temp/'card.svg'; f.write_text(svg)
        out=temp/'card.png'
        subprocess.run(['inkscape',str(f),'--export-filename='+str(out),'--export-width=600'],check=True,capture_output=True)
        dest=A/'cards-mascot'/filename
        subprocess.run(['magick',str(out),'-strip','-quality','94',str(dest)],check=True,capture_output=True)
        # New covers use the premium material as their original. Don't overwrite upstream assets.
        if Path(filename).stem in NEW_ORIGINALS:
            (A/'cards'/filename).write_bytes(dest.read_bytes())
        r.update(background=pale,foreground=ink,material={'accent':brand,'shadow':tone,'rim':rim})
    manifest['style']='approved matte plastic with a continuous tonal contour and isolated original brand sculpture'
    MAN.write_text(json.dumps(manifest,ensure_ascii=False,indent=2))
