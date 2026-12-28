import re,sys
rows=[];lines=[]
for l in open(sys.argv[1]):
    m=re.search(r'\[TRACE\] (\d+) yaw ([-\d ]+) pitch ([-\d ]+) drift (\d+) fps (\d+)',l)
    if m: rows.append((int(m[1]),[int(x) for x in m[2].split()],[int(x) for x in m[3].split()],int(m[4]),int(m[5])))
q=lambda v:(lambda s:[s[int(len(s)*f)] for f in(.5,.9,.99)]+[s[-1]])(sorted(v)) if v else None
mv=[r for r in rows if r[2][4]!=r[2][5] or r[2][0]!=r[2][5]]
print('frames',len(rows),'pitch err placed vs drawn',q([abs(r[2][4]-r[2][5]) for r in mv]),'yaw',q([abs(r[1][4]-r[1][5]) for r in rows]))
print('drift all',q([r[3] for r in rows]))
fps=[r[4] for r in rows]; print('fps p10 p50',sorted(fps)[len(fps)//10],sorted(fps)[len(fps)//2])
