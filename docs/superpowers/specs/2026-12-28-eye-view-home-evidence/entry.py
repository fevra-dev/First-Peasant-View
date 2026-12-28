import re,sys,math
seg=[];segs=[];off=None;kind=''
for l in open(sys.argv[1]):
    m=re.search(r'state (\w+) -> (\w+)',l)
    if m:
        if seg: segs.append((kind,seg))
        seg=[]; 
        if m[1]=='OFF': off=l[:8]
        kind=f'{l[:8]} '+('first after 1' if off and m[2]=='EYE' else m[2])
        if m[2]=='EYE': off=None
        cur=m[2]; continue
    m=re.search(r'\[TRACE\] (\d+) yaw ([-\d ]+) pitch ([-\d ]+) drift (\d+) fps (\d+)',l)
    if m: seg.append((int(m[1]),[int(x) for x in m[2].split()],[int(x) for x in m[3].split()],int(m[4]),int(m[5])))
segs.append((kind,seg))
for k,s in segs:
    if 'ORBIT' in k or len(s)<5: continue
    t0=s[0][0]; out=[]
    for lim in (400,200,100,50):
        t=[r for r in s if r[2][5]<=lim]; out.append(f'<={lim}:{(t[0][0]-t0)/10000:.2f}s' if t else f'<={lim}:-')
    after=[r for r in s if 2600<r[0]-t0<60000]
    dr=[r[3] for r in after]; pe=[abs(r[2][4]-r[2][5]) for r in after]; ye=[abs(r[1][4]-r[1][5]) for r in after]
    jumps=sorted(abs(a-b) for a,b in zip(dr,dr[1:]))
    print(k,'start pitch',s[0][2][5],*out,'| 0.26-6s: drift',(min(dr),max(dr)) if dr else None,'pitch err max',max(pe,default=0),'yaw err max',max(ye,default=0),'drift step p90/max',(jumps[int(len(jumps)*.9)],jumps[-1]) if jumps else None,'fps',min(r[4] for r in s))
