# ui.py focus | texts | tap <text> | dump-free helpers for the emulator check
import subprocess, sys, re, time, xml.etree.ElementTree as T
def sh(*a): return subprocess.run(['adb','shell']+list(a),capture_output=True,text=True,errors='replace').stdout
def tree():
    for i in range(4):
        sh('rm','-f','/data/local/tmp/u.xml'); sh('uiautomator','dump','/data/local/tmp/u.xml'); x=sh('cat','/data/local/tmp/u.xml')
        try: return T.fromstring(x[x.index('<?xml'):].strip())
        except Exception: time.sleep(1)
    print('NO DUMP'); sys.exit(1)
tx=lambda n:'|'.join(q.get('text') or q.get('content-desc') or '' for q in n.iter() if q.get('text') or q.get('content-desc'))
def focus(r):
    f=[n for n in r.iter() if n.get('focused')=='true']; return tx(f[-1]) if f else 'none'
cmd=sys.argv[1]
if cmd=='focus': print(focus(tree())[:80])
elif cmd=='texts': print(tx(tree())[:1600].replace('\n',' '))
elif cmd=='tap':
    w,h=map(int,re.findall(r'(\d+)x(\d+)',sh('wm','size'))[-1])
    for i in range(5):
        for n in tree().iter():
            t=(n.get('text') or '').strip()
            if t and (sys.argv[2] in t):
                a,b,c,e=map(int,re.findall(r'-?\d+',n.get('bounds')))
                sh('input','tap',str((a+c)//2),str((b+e)//2)); print('tap',t[:40]); sys.exit(0)
        sh('input','swipe',str(w//2),str(h*3//4),str(w//2),str(h*2//5),'300'); time.sleep(1)
    print('NOT FOUND',sys.argv[2]); sys.exit(1)
elif cmd=='down':  # move by keys until focus contains the text
    key=sys.argv[3] if len(sys.argv)>3 else '20'
    for i in range(45):
        f=focus(tree())
        if sys.argv[2] in f: print('focus',f[:60],'after',i); sys.exit(0)
        sh('input','keyevent',key); time.sleep(.3)
    print('NOT REACHED',sys.argv[2],'at',f); sys.exit(1)
