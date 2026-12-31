"""Installs Perigee on an emulator, uses it like a person would and saves a picture after each step."""
import os, re, subprocess, sys, time
OUT = sys.argv[1]; os.makedirs(OUT, exist_ok=True)
P = 'dev.koede.perigee'
notes, n = [], 0
def adb(*a, check=False, timeout=60):
    r = subprocess.run(['adb', *a], capture_output=True, text=True, timeout=timeout, errors='replace')
    if check and r.returncode: raise SystemExit(f'{a}: {r.stdout}{r.stderr}')
    return (r.stdout + r.stderr).strip()
def sh(s): return adb('shell', s)
def shot(name):
    global n; n += 1
    f = f'{OUT}/{n:02d}-{name}.png'
    open(f, 'wb').write(subprocess.run(['adb', 'exec-out', 'screencap', '-p'], capture_output=True).stdout)
    print('shot', f, flush=True)
def dump():
    for _ in range(3):
        sh('uiautomator dump /sdcard/u.xml')
        x = sh('cat /sdcard/u.xml')
        if '<node' in x: return x
        time.sleep(1)
    return ''
def find(text, x=None, exact=False):
    for m in re.finditer(r'<node [^>]*>', x or dump()):
        s = m.group(0)
        if re.search(rf'(text|content-desc)="{text}{"" if exact else '[^"]*'}"', s):
            b = list(map(int, re.findall(r'\d+', re.search(r'bounds="([^"]+)"', s).group(1))))
            if b[2] > b[0] and b[0] >= 0 and b[0] < W: return (b[0] + b[2]) // 2, (b[1] + b[3]) // 2
def tap(p): sh(f'input tap {p[0]} {p[1]}')
def swipe(x1, y1, x2, y2, ms=220): sh(f'input swipe {x1} {y1} {x2} {y2} {ms}')
def hold_drag(x1, y1, x2, y2):
    sh(f'input motionevent DOWN {x1} {y1}'); time.sleep(.9)
    for i in range(1, 13):
        sh(f'input motionevent MOVE {x1 + (x2 - x1) * i // 12} {y1 + (y2 - y1) * i // 12}')
def say(what, **k): sh(f'am broadcast -a dev.koede.demo.GO -n dev.koede.demo/.Go --es what {what}')
def ok(name, good): notes.append(f'{"PASS" if good else "FAIL"}  {name}'); print(notes[-1], flush=True)
def front(): return sh("dumpsys activity activities | grep -m1 -E 'topResumedActivity|mResumedActivity'")

sh('cmd overlay enable-exclusive --category com.android.internal.display.cutout.emulation.hole')
sh('settings put global heads_up_notifications_enabled 0')
for apk in sys.argv[2:]: print(adb('install', '-r', '-g', apk, check=True, timeout=240))
time.sleep(4)
W, H = map(int, re.findall(r'(\d+)x(\d+)', sh('wm size'))[-1])
print('screen', W, H)
adb('logcat', '-G', '16M'); adb('logcat', '-c'); sh('setprop log.tag.Perigee DEBUG')
sh(f'cmd package set-home-activity {P}/.HomeActivity')
sh('input keyevent HOME'); time.sleep(6)
shot('home-first-run')
ok('is the home app', P in front())
sh('input keyevent HOME')
sh(f'cmd notification allow_listener {P}/{P}.NotifService')
sh(f'appops set {P} WRITE_SETTINGS allow'); sh(f'cmd notification allow_dnd {P}')
sh(f'settings put secure enabled_accessibility_services {P}/{P}.OverlayService'); sh('settings put secure accessibility_enabled 1')
time.sleep(3)
sh(f'am start -n {P}/.SettingsActivity'); time.sleep(3); shot('settings')
swipe(W//2, H*3//4, W//2, H//4); time.sleep(1); shot('settings-lower')
sh('input keyevent HOME'); time.sleep(2)
say('message'); time.sleep(1.3); shot('island-message'); time.sleep(4.5)
shot('home-with-badge')
say('music'); time.sleep(1.6); shot('island-music')
mid = (W//2, 70)
tap(mid); time.sleep(1.2); shot('island-music-open')
tap((W//2, H//2)); time.sleep(1)
say('timer'); time.sleep(1.5); shot('island-timer-and-music')
tap(mid); time.sleep(1.2); shot('island-timer-open'); tap((W//2, H//2)); time.sleep(1)
swipe(W//2, H//3, W//2, H*2//3, 260); time.sleep(1.6); shot('shade')
x = dump(); ok('shade lists the message', 'Mira' in x)
r = find('Reply', x)
if r: tap(r); time.sleep(2); shot('shade-reply'); sh('input keyevent BACK'); time.sleep(1.2)
sh('input keyevent BACK'); time.sleep(1.2)
swipe(W//2, H*2//3, W//2, H*2//3 - 90, 200); time.sleep(1.2)
sh('input motionevent DOWN %d %d' % (W//2, H//3))
for i in range(1, 9): sh('input motionevent MOVE %d %d' % (W//2, H//3 + i * H // 45))
shot('shade-half-pulled'); sh('input motionevent UP %d %d' % (W//2, H//3)); time.sleep(1.2)
sh('input keyevent BACK'); time.sleep(1)
swipe(W//2, 4, W//2, H//2, 260); time.sleep(1.4); shot('pulled-from-top-edge')
sh('input keyevent BACK'); time.sleep(3)
ok('closing the island opens nothing under it', P in front())
say('clear'); time.sleep(1)
say('call'); time.sleep(1.2); tap(mid); time.sleep(1.2); shot('island-call'); say('clear'); time.sleep(1.2)
# other apps
say('progress'); sh('am start -n dev.koede.demo/.Demo'); time.sleep(3); shot('other-app-island')
tap(mid); time.sleep(1.3); shot('other-app-island-open')
tap((W//2, H*3//4)); time.sleep(1); say('message'); time.sleep(1.4); shot('other-app-message'); time.sleep(4.5)
swipe(W//2, 70, W//2, 400, 200); time.sleep(1.8); shot('other-app-shade')
sh('input keyevent BACK'); time.sleep(1.2); say('clear')
sh('input keyevent HOME'); time.sleep(2.5); shot('back-home')
# pages, search
sh('input keyevent HOME'); time.sleep(1)
swipe(W//2, H*2//3, W//2, H//4, 220); time.sleep(2); shot('search-empty')
ok('swipe up opens search', 'Close search' in dump())
sh("input text 'cal'"); time.sleep(1.2); shot('search-cal')
for _ in range(3): sh('input keyevent DEL')
sh("input text 'sqrt(2)*3'"); time.sleep(1.2); shot('search-sum')
sh('input keyevent BACK'); time.sleep(.8); sh('input keyevent BACK'); time.sleep(1.2)
# long press, folder, drag
x = dump(); apps = []
for m in re.finditer(r'<node [^>]*content-desc="([^"]+)"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', x):
    a, b, c, d = map(int, m.groups()[1:])
    if 0 <= a < W and H * .33 < b < H * .8 and 120 < c - a < W // 3: apps.append((m.group(1), (a + c)//2, (b + d)//2))
print('icons', [a[0] for a in apps])
if len(apps) > 3:
    a, b = apps[0], apps[1]
    sh(f'input swipe {a[1]} {a[2]} {a[1]} {a[2]} 900'); time.sleep(1.2); shot('icon-menu'); sh('input keyevent BACK'); time.sleep(1)
    hold_drag(a[1], a[2], b[1], b[2]); time.sleep(.5); shot('dragging-onto'); sh(f'input motionevent UP {b[1]} {b[2]}'); time.sleep(1.5)
    shot('folder-made')
    x = dump(); f = find('Folder, folder of 2', x); ok('two icons make a folder', bool(f))
    if f: tap(f); time.sleep(1.2); shot('folder-open'); sh('input keyevent BACK'); time.sleep(1.2)
    c = apps[2]; hold_drag(c[1], c[2], W//2, H*3//5); time.sleep(.5); shot('dragging-to-gap'); sh(f'input motionevent UP {W//2} {H*3//5}'); time.sleep(1.2); shot('after-drop')
# home menu, sorting, widgets
def menu():
    # an empty spot on the last page
    for _ in range(6): swipe(W*5//6, H//2, W//6, H//2, 160)
    time.sleep(1); sh(f'input swipe {W*4//5} {H*3//4} {W*4//5} {H*3//4} 900'); time.sleep(1.2)
menu(); shot('home-menu')
t = find('Sort all apps into folders')
if t: tap(t); time.sleep(2.2); shot('sorted-into-folders')
ok('sorting is offered', bool(t))
menu(); t = find('Add a widget')
if t:
    tap(t); time.sleep(3); shot('widget-picker')
    t = find('Phone status')
    if t: tap(t); time.sleep(2.5); shot('tile-added')
    menu(); tap(find('Add a widget') or (0, 0)); time.sleep(2.5)
    swipe(W//2, H*3//4, W//2, H//3); time.sleep(1.5)
    t = find('Digital clock') or find('Digital') or find('Analog clock') or find('Search')
    if t:
        tap(t); time.sleep(3); shot('widget-bind')
        t = find('Create', exact=True) or find('CREATE', exact=True)
        if t: tap(t); time.sleep(3)
        shot('widget-style')
        t = find('Solid')
        if t: tap((t[0], t[1] - 250)); time.sleep(3)
        shot('widget-added')
        ok('widget is on the home screen', '"t":2' in sh(f'run-as {P} cat files/layout.json'))
sh('input keyevent HOME'); time.sleep(1.5); sh('input keyevent HOME'); time.sleep(1.5); shot('home-final')
sh('input keyevent BACK'); time.sleep(1); sh(f'run-as {P} cat files/layout.json')
# settings that redraw home: fewer rows push things to page two, icons in wallpaper colours
sh('am force-stop ' + P)
x = sh(f'run-as {P} cat shared_prefs/perigee.xml') if 'perigee.xml' in sh(f'run-as {P} ls shared_prefs') else ''
extra = '<int name="rows" value="4" /><boolean name="tinted" value="true" />'
x = x.replace('</map>', extra + '</map>') if '</map>' in x else f'<?xml version="1.0" encoding="utf-8" standalone="yes" ?><map>{extra}</map>'
subprocess.run(['adb', 'shell', f"run-as {P} sh -c 'mkdir -p shared_prefs; cat > shared_prefs/perigee.xml'"], input=x, text=True)
print(sh(f'run-as {P} cat shared_prefs/perigee.xml'))
sh('input keyevent HOME'); time.sleep(5); shot('tinted-four-rows')
import json
lay = json.loads(sh(f'run-as {P} cat files/layout.json')); its = lay['items']
ok('a smaller grid keeps everything on a page', lay['rows'] == 4 and all(i['p'] < 0 or i['y'] + i['h'] <= 4 for i in its) and max(i['p'] for i in its) > 0)
swipe(W*5//6, H//2, W//6, H//2); time.sleep(1.6); shot('page-two')
ok('swiping turns the page', 'Battery' in dump())
swipe(W//6, H//2, W*5//6, H//2); time.sleep(1.6); shot('page-one-again')
# survives being killed
before = sh(f'run-as {P} cat files/layout.json')
sh(f'am force-stop {P}'); time.sleep(1); sh('input keyevent HOME'); time.sleep(5)
ok('layout survives a restart', before == sh(f'run-as {P} cat files/layout.json') and len(before) > 100)
log = adb('logcat', '-d', '-v', 'brief')
mine = [l for l in log.splitlines() if re.search(r'AndroidRuntime|Perigee|StrictMode|dev\.koede', l)]
open(f'{OUT}/log.txt', 'w').write('\n'.join(mine[-600:]))
open(f'{OUT}/own.txt', 'w').write('\n'.join(l for l in log.splitlines() if re.match(r'./(Perigee|AndroidRuntime) *\(', l)))
ok('no crashes', not re.search(r'FATAL EXCEPTION[\s\S]{0,300}dev\.koede\.perigee', log))
open(f'{OUT}/results.txt', 'w').write('\n'.join(notes) + '\n')
print('\n'.join(notes))
