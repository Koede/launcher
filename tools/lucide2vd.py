"""Turn Lucide SVG icons (ISC licence) into Android vector drawables."""
import sys, re, os
import xml.etree.ElementTree as ET
src, dst = sys.argv[1], sys.argv[2]
def f(v): return ('%.3f' % float(v)).rstrip('0').rstrip('.')
def path(e):
    t = e.tag.split('}')[-1]; g = lambda k, d=0: float(e.get(k, d))
    if t == 'path': return e.get('d')
    if t == 'line': return f"M{f(g('x1'))},{f(g('y1'))}L{f(g('x2'))},{f(g('y2'))}"
    if t in ('polyline', 'polygon'):
        n = re.findall(r'-?[\d.]+', e.get('points'))
        return 'M' + 'L'.join(f"{a},{b}" for a, b in zip(n[::2], n[1::2])) + ('Z' if t == 'polygon' else '')
    if t in ('circle', 'ellipse'):
        rx = g('r') or g('rx'); ry = g('r') or g('ry'); x, y = g('cx'), g('cy')
        return f"M{f(x-rx)},{f(y)}a{f(rx)},{f(ry)} 0 1,0 {f(2*rx)},0a{f(rx)},{f(ry)} 0 1,0 {f(-2*rx)},0Z"
    if t == 'rect':
        x, y, w, h = g('x'), g('y'), g('width'), g('height'); r = g('rx') or g('ry')
        return (f"M{f(x+r)},{f(y)}h{f(w-2*r)}a{f(r)},{f(r)} 0 0 1 {f(r)},{f(r)}v{f(h-2*r)}a{f(r)},{f(r)} 0 0 1 {f(-r)},{f(r)}"
                f"h{f(2*r-w)}a{f(r)},{f(r)} 0 0 1 {f(-r)},{f(-r)}v{f(2*r-h)}a{f(r)},{f(r)} 0 0 1 {f(r)},{f(-r)}z") if r else f"M{f(x)},{f(y)}h{f(w)}v{f(h)}h{f(-w)}z"
for spec in sys.argv[3:]:
    name, out = (spec.split('=') + [spec])[:2] if '=' in spec else (spec, spec.replace('-', '_'))
    solid = out in ('play', 'pause', 'skip_back', 'skip_forward')
    root = ET.parse(os.path.join(src, name + '.svg')).getroot()
    body = ''.join(f'''
    <path android:pathData="{path(e)}" android:strokeColor="#FFFFFF" android:strokeWidth="2"
        android:strokeLineCap="round" android:strokeLineJoin="round"{' android:fillColor="#FFFFFF"' if solid else ''} />''' for e in root)
    open(os.path.join(dst, f'ic_{out}.xml'), 'w').write(f'''<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="24dp" android:height="24dp" android:viewportWidth="24" android:viewportHeight="24">{body}
</vector>
''')
