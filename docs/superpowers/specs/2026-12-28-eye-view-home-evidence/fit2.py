import sys,statistics as st
sys.argv=[sys.argv[0],sys.argv[1]]
src=open(__file__.replace('fit2','fit')).read().split('W=lambda')[0]
exec(src)
crawl=[];kinds={}
old=[];new=[];new_dir=[]
lim=None
for a,c in zip(rows,rows[1:]):
    if not a or not c or a[4]!='OFF' or c[4]!='OFF': lim=None; continue
    dt=(c[0]-a[0])/10
    if dt>120: lim=None; continue
    tgt,act,nxt=a[2][0],a[2][5],c[2][5]
    gap=tgt-act
    kind='down(target>=actual)' if gap>0 else 'up' if gap<0 else 'none'
    ex='exact' if nxt==tgt else 'other'
    kinds[(kind,ex)]=kinds.get((kind,ex),0)+1
    if gap<-100 and nxt!=tgt and nxt<act: crawl.append(((act-nxt)/(act-1))/(dt/20))
    # predictor: limited last frame -> crawl from there; otherwise land on the target
    held = act>a[2][1] and a[2][5]!=0 and lim is not None
    if tgt>=act: p=tgt
    elif lim is not None: p=max(tgt,round(lim-(lim-1)*(dt/20)/80))
    else: p=tgt
    lim = nxt if nxt>tgt else None
    if gap or c[2][4]!=nxt:
        old.append(abs(c[2][4]-nxt)); new.append(abs(p-nxt))
print(kinds)
print('crawl share per 20ms tick: n',len(crawl),'median',st.median(crawl),'1/80 =',1/80)
def q(v): s=sorted(v); return [s[int(len(s)*f)] for f in (.5,.9,.99)]+[s[-1]]
print('moving frames',len(old),'\nold prediction error p50 p90 p99 max',q(old),'\nnew',q(new), 'frames >100 off: old',sum(x>100 for x in old),'new',sum(x>100 for x in new))
