/**
 * One-time probe: for each yaw, which axis-aligned (dx, dy) vector is
 * "forward" under Perspective#localToCanvasCpu's rotation. Reference only.
 *
 * INTERPRETATION NOTE, corrected: this probe's output was always right,
 * but the compass label originally attached to it was not. At yaw 0 it
 * prints dx=0 dy=+1, and dy=+1 is NORTH (WorldArea#canTravelInDirection:
 * traveling dy>0 checks BLOCK_MOVEMENT_SOUTH on the destination — you
 * enter from its south side, so you move north). Camera yaw 0 faces
 * north; increasing yaw turns counterclockwise on the compass
 * (N -> W -> S -> E). The earlier "yaw 0 = south" reading came from
 * inverting the dy convention while reading the same output.
 */
public class YawCheck
{
	static final int[] SINE = new int[2048];
	static final int[] COSINE = new int[2048];
	static final double UNIT = 0.0030679615d; // exact constant from Perspective.java

	public static void main(String[] args)
	{
		for (int i = 0; i < 2048; i++)
		{
			SINE[i] = (int) (Math.sin(i * UNIT) * 65536);
			COSINE[i] = (int) (Math.cos(i * UNIT) * 65536);
		}

		// Exact rotation from Perspective.localToCanvasCpu, camera-relative
		// X', Y' = world - camera, both verified real local-coordinate axes.
		// Probe each axis direction in isolation to read off the forward
		// look-vector at a given yaw: x1 = X'*yawCos + Y'*yawSin,
		// y1 = Y'*yawCos - X'*yawSin. Forward needs x1 == 0, y1 > 0.
		int[] testYaws = {0, 256, 512, 768, 1024, 1280, 1536, 1792};
		String[] labels = {"yaw0", "yaw256", "yaw512", "yaw768", "yaw1024", "yaw1280", "yaw1536", "yaw1792"};

		for (int t = 0; t < testYaws.length; t++)
		{
			int yaw = testYaws[t];
			long yawSin = SINE[yaw];
			long yawCos = COSINE[yaw];

			// Solve for the (dx, dy) unit vector where x1 == 0 and y1 > 0,
			// by testing the four axis-aligned candidates directly against
			// the real rotation formula instead of inverting it by hand.
			int[][] candidates = {{0, 1}, {0, -1}, {1, 0}, {-1, 0}};
			for (int[] c : candidates)
			{
				long x1 = c[0] * yawCos + c[1] * yawSin;
				long y1 = c[1] * yawCos - c[0] * yawSin;
				if (x1 == 0 && y1 > 0)
				{
					System.out.println(labels[t] + " -> forward vector dx=" + c[0] + " dy=" + c[1]);
				}
			}
		}
	}
}
