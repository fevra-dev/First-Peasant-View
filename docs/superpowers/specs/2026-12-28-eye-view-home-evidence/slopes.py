"""How often did the engine hold the drawn pitch above the target while that floor was rising?"""
import re,sys
rows=[]
for l in open(sys.argv[1]):
    if 'camera state' in l or 'dip' in l or 'map fix' in l and 'widest' not in l and 'LEAK' not in l: rows.append(None)
    m=re.search(r'\[TRACE\] (\d+) yaw [-\d ]+ pitch ([-\d ]+) drift',l)
    if m: rows.append((int(m[1]),[int(x) for x in m[2].split()]))
rise=fall=hold=0; err=[]
for a,c in zip(rows,rows[1:]):
    if not a or not c or c[0]-a[0]>1200: continue
    target,before,after=max(1,a[1][0]),a[1][5],c[1][5]
    if after<=target: continue
    if after>before: rise+=1; err.append(after-before)
    elif after<before: fall+=1
    else: hold+=1
print('held above target: falling',fall,'steady',hold,'rising',rise,'largest rise in one frame',max(err,default=0))
