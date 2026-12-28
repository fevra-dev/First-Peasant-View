import re,sys,math
def rows(p):
    for l in open(p):
        m=re.search(r'\[TRACE\] (\d+) yaw ([-\d ]+) pitch ([-\d ]+) drift',l)
        if m: yield int(m[1]),[int(x) for x in m[2].split()],[int(x) for x in m[3].split()]
def predict(prev,dt,use_floor):
    t,y,p=prev; T=max(1,p[0]); d=p[5]
    return None
def replay(path,use_floor):
    errs=[];yerr=[];n=0;prev=None;pp=None
    for r in rows(path):
        if prev and r[0]-prev[0]<1500 and pp is not None and prev[0]-pp[0]<1500:
            dt=(prev[0]-pp[0])/10/20
            floor=prev[2][5] if prev[2][5]>max(1,pp[2][0]) else None
            fallen=1 if floor is None or not use_floor else round(floor-(floor-1)*min(6,dt)/80)
            guess=max(1,max(prev[2][0],fallen))
            if prev[2][0]!=prev[2][5] or prev[1][0]!=prev[1][5] or r[2][5]!=prev[2][5]:
                errs.append(abs(guess-r[2][5])); yerr.append(abs(prev[1][0]-r[1][5]))
        pp=prev; prev=r
    errs.sort(); yerr.sort(); q=lambda a,f:a[min(len(a)-1,int(len(a)*f))]
    print(path[-6:],'floor' if use_floor else 'NO FLOOR',len(errs),'pitch p50/90/99/max',q(errs,.5),q(errs,.9),q(errs,.99),errs[-1],'yaw max',yerr[-1])
S=sys.argv[1]
for f in ('r4.log','r5.log'):
    for u in (True,False): replay(f'{S}/{f}',u)
def settle(f0,ms,follow,glide=250):
    floor=float(f0); drawn=1024 if f0>=1024 else max(f0,400); start=drawn; tgt=drawn; t=0; clock=0; seen=None; path=[];below=0;last=drawn
    while t<8000:
        t+=ms; n=int(t//20)-int((t-ms)//20)
        for _ in range(n): floor=1+(floor-1)*(79/80)
        d=max(tgt,round(floor)); path.append(d)
        if tgt<floor-1: below+=1
        k=min(1,t/glide); want=round(start+(1-start)*k*k*(3-2*k))
        if follow:
            if d>tgt+0: seen=(d,t)
            if seen:
                f=1+(seen[0]-1)*(79/80)**((t-seen[1])/20); m=1+2*(f-1)/80
                want=max(want,min(d,math.ceil(f+m)))
        tgt=max(1,want)
        if d<=2 and tgt==1: break
    steps=[a-b for a,b in zip(path,path[1:])]
    to50=next((i*ms for i,x in enumerate(path) if x<=50),None)
    tail=steps[5:]; grow=max([b-a for a,b in zip(tail,tail[1:])],default=0)
    print('floor',f0,'frame',ms,'follow',follow,'to<=50 ms',to50,'frames below floor',below,'largest step growth',grow,'first',steps[:12])
for f0 in (1024,750,1):
    for ms in (20,28,40):
        for fol in (False,True): settle(f0,ms,fol)
