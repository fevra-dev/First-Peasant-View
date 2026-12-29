"""Do the three clipping screenshots fit a renderer that draws nothing closer than 100 units? Pixels are read off the 2x screenshots."""
import math
SCALE = 472 * math.exp(0.00271 * (286 - 128))  # round 3: 472 at zoom 128; growth per zoom step as in Glide.java
CENTRE_X, CENTRE_Y, HALF_WIDTH = 1184, 780, 592

def wall_beside(near, cut_px, degrees_off_the_wall):
    """Sideways distance from the camera to a wall whose drawn part ends at cut_px, if it ends `near` units ahead."""
    across = abs(cut_px - CENTRE_X) / 2 / SCALE * near
    a = math.radians(degrees_off_the_wall)
    return across * math.cos(a) + near * math.sin(a)

def highest_drawn_px(near, ahead, degrees_down):
    """Screen height above which something upright, `ahead` units away, is closer than `near`."""
    p = math.radians(degrees_down)
    return CENTRE_Y - 2 * SCALE * (ahead / near - math.cos(p)) / math.sin(p)

for near in (50, 100, 150):
    west = 8004 % 128 + wall_beside(near, 1795, 4260 * 360 / 16384 - 90)
    east = 8009 % 128 + wall_beside(near, 515, 270 - 11915 * 360 / 16384)
    print(f'near {near}: the north wall would stand at {west:.0f} (looking west) and {east:.0f} (looking east) of 0..128 across the tile')
for thick in (0, 16, 24):
    print(f'near 100: doorway cloth {thick} units in front of the tile edge is cut above y = {highest_drawn_px(100, 126 - thick, 781 * 360 / 16384):.0f} px')
for zoom in (128, 286, 335, 450, 550, 650):
    s = 472 * math.exp(0.00271 * (zoom - 128))
    print(f'zoom {zoom}: view {2 * math.degrees(math.atan(HALF_WIDTH / s)):.0f} degrees wide; the cut shows on walls closer than {HALF_WIDTH / s * 100:.0f} units sideways')
