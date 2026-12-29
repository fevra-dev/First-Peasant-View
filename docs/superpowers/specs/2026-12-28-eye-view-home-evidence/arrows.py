"""Round 6: does the view ever jerk back while turning, and how far is the camera from the eyes? Usage: arrows.py round6-arrows.log.gz"""
import gzip, math, re, statistics, sys
from collections import Counter, defaultdict

LINE = re.compile(r'^(\S+) \[TRACE\] (\d+) (\w+) yaw (\d+) (\d+) pitch (\d+) (\d+) cam (-?\d+) (-?\d+) (-?\d+) '
                  r'player (-?\d+) (-?\d+) (-?\d+) zoom (\d+) steer (\w+)')
frames = []
for line in gzip.open(sys.argv[1], 'rt'):
    g = LINE.match(line).groups()
    n = [int(x) for x in g[3:14]]
    frames.append(dict(at=g[0], ms=int(g[1]) / 10, view=g[2], yaw=n[0], pitch=n[2], target=n[3], cam=n[4:7], player=n[7:10], zoom=n[10], steer=g[14] == 'true'))

def turn(a, b):
    return (b['yaw'] - a['yaw'] + 8192) % 16384 - 8192

def jerk(first, second, least=5):
    return first * second < 0 and min(abs(first), abs(second)) > least

count = defaultdict(Counter)
eye = []
for a, b, c in zip(frames, frames[1:], frames[2:]):
    if not a['view'] == b['view'] == c['view'] or c['ms'] - a['ms'] > 200:
        continue
    if b['steer']:
        row = count[b['view'], 'standing' if a['player'] == b['player'] == c['player'] else 'moving']
        row['frames'] += 1
        row['turn jerks'] += jerk(turn(a, b), turn(b, c))
        row['tilt jerks'] += jerk(b['pitch'] - a['pitch'], c['pitch'] - b['pitch'])
    if b['steer'] and b['view'] == 'EYE':
        x, y, height = b['player']
        eye.append(math.dist(b['cam'], (x, y, height - 200)))
print(len(frames), 'frames', frames[0]['at'], 'to', frames[-1]['at'])
for key, row in sorted(count.items()):
    print('steering', *key, dict(row))
eye.sort()
print('camera to eyes while steering in eye view: median %.0f, 95%% within %.0f' % (statistics.median(eye), eye[int(.95 * len(eye))]))
for at in ('18:53:20', '18:53:28', '18:53:37', '18:54:00'):
    f = next(f for f in frames if f['at'] == at)
    print(at, f['view'], 'zoom', f['zoom'], 'looking down %.0f degrees' % (f['pitch'] * 360 / 16384))
