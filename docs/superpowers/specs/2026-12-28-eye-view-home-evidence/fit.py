import re,sys,statistics as st
from collections import defaultdict
rows=[];fix='OFF';lean=0;state='';own=None
for l in open(sys.argv[1]):
    t=l[:8]
    m=re.search(r'map fix (\w+)$',l.strip())
    if m and 'widest' not in l and 'LEAK' not in l: fix=m.group(1)
    m=re.search(r'lean back (\d+)',l)
    if m: lean=int(m.group(1))
    m=re.search(r'state \w+ -> (\w+)',l)
    if m: state=m.group(1); rows.append(None)
    if 'dip' in l: rows.append(None)
    m=re.search(r'\[TRACE\] (\d+) yaw ([-\d ]+) pitch ([-\d ]+) drift (\d+) fps (\d+)',l)
    if m: rows.append((int(m[1]),[int(x) for x in m[2].split()],[int(x) for x in m[3].split()],int(m[4]),fix,lean,t,int(m[5])))
W=lambda d:(d+8192)%16384-8192
g=defaultdict(list)
for f in ('OFF','WHOLE_DRAW'):
    r=[x for x in rows if x and x[4]==f]
    still=[x for x in r if len(set(x[2]))==1 and len(set(x[1]))==1]
    print(f,'frames',len(r),'still',len(still),'median drift-lean still',st.median([x[3]-x[5] for x in still]) if still else None)
# frame-to-frame: drawn angle now vs target written at previous frame end
for axis,name in ((1,'yaw'),(2,'pitch')):
    b=defaultdict(list)
    for a,c in zip(rows,rows[1:]):
        if not a or not c or c[4]!='OFF' : continue
        dt=(c[0]-a[0])/10
        if dt>120: continue
        gap=W(a[axis][0]-a[axis][5]); mv=W(c[axis][5]-a[axis][5])
        pred=W(c[axis][4]-c[axis][5])
        if gap: b[min(abs(gap)//64,20)].append((mv/gap,dt,gap,mv,abs(pred)))
    print(name,'gap/64  n  exact  medShare  p10  p90  medPredErr')
    for k in sorted(b):
        v=b[k]; s=sorted(x[0] for x in v)
        print(k*64,len(v),sum(x[2]==x[3] for x in v),round(st.median(s),2),round(s[len(s)//10],2),round(s[len(s)*9//10],2),st.median(x[4] for x in v))
