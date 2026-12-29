package com.firstperson;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import com.firstperson.FirstPersonConfig.DamageLook;
import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import net.runelite.api.HitsplatID;
import net.runelite.api.gameval.SpriteID;
import org.junit.Test;

public class DamageTakenTest
{
	private static final Rectangle VIEW = new Rectangle(10, 20, 800, 500);
	private static final int MIDDLE_X = VIEW.x + VIEW.width / 2;
	private static final int MIDDLE_Y = VIEW.y + VIEW.height / 2;
	private static final int HITPOINTS = 80;
	private static final Set<DamageLook> AROUND_THE_CROSSHAIR = EnumSet.range(DamageLook.RING, DamageLook.LINE);
	private static final Color GAME_RED = new Color(200, 0, 1);
	private static final Color GAME_BLUE = new Color(0, 1, 200);

	private boolean gameHasImages = true;
	private final DamageTaken damage = new DamageTaken(id -> !gameHasImages ? null
		: square(id == SpriteID.Hitmark.HITSPLAT_BLUE_MISS ? GAME_BLUE : GAME_RED));

	@Test
	public void everyLookShowsAHitAndThenIsGone()
	{
		for (DamageLook look : DamageLook.values())
		{
			damage.add(HitsplatID.DAMAGE_ME, 9, 1000);
			assertEquals(look + " during", look != DamageLook.OFF, isAnythingDrawn(draw(look, 1150)));
			assertEquals(look + " after", false, isAnythingDrawn(draw(look, 1000 + DamageTaken.LIFE_MS)));
		}
	}

	@Test
	public void edgesAreStrongerForABiggerHitAndNeverHideTheGame()
	{
		assertEquals("a block", 0, edgeStrength(0));
		assertTrue("a small hit shows", edgeStrength(1) > 30);
		assertTrue("a big hit shows more", edgeStrength(30) > edgeStrength(5) + 20);
		assertTrue("you can still see through the biggest", edgeStrength(500) < 160);
	}

	@Test
	public void edgesLeaveTheMiddleAlone()
	{
		damage.add(HitsplatID.DAMAGE_ME, 60, 1000);
		BufferedImage image = draw(DamageLook.EDGES, 1100);
		assertTrue(isEmpty(image, new Rectangle(MIDDLE_X - 200, MIDDLE_Y - 120, 400, 240)));
	}

	@Test
	public void noLookCostsMuchMoreThanOnePicture()
	{
		Rectangle fullScreen = new Rectangle(0, 0, 1440, 900);
		BufferedImage picture = new BufferedImage(1440, 900, BufferedImage.TYPE_INT_ARGB);
		Graphics2D graphics = new BufferedImage(1440, 900, BufferedImage.TYPE_INT_ARGB).createGraphics();
		damage.add(HitsplatID.DAMAGE_ME, 60, 1000);
		for (DamageLook look : DamageLook.values())
		{
			long onePicture = Long.MAX_VALUE;
			long fastest = Long.MAX_VALUE;
			for (int i = 0; i < 100; i++)
			{
				Graphics2D faded = (Graphics2D) graphics.create();
				faded.setComposite(AlphaComposite.SrcOver.derive(0.5f));
				onePicture = Math.min(onePicture, nanosFor(() -> faded.drawImage(picture, 0, 0, null)));
				fastest = Math.min(fastest, nanosFor(() -> damage.draw(graphics, fullScreen, look, HITPOINTS, 1100)));
			}
			assertTrue(look + " took " + fastest + " ns, a full-screen picture " + onePicture, fastest < 4 * onePicture);
		}
	}

	private static long nanosFor(Runnable work)
	{
		long start = System.nanoTime();
		work.run();
		return System.nanoTime() - start;
	}

	@Test
	public void edgesDoNotAddUp()
	{
		damage.add(HitsplatID.DAMAGE_ME, 20, 1000);
		int one = alpha(draw(DamageLook.EDGES, 1100), VIEW.x, MIDDLE_Y);
		damage.add(HitsplatID.DAMAGE_ME, 20, 1000);
		assertEquals(one, alpha(draw(DamageLook.EDGES, 1100), VIEW.x, MIDDLE_Y));
	}

	@Test
	public void looksAroundTheCrosshairLeaveItFreeAndStayNearIt()
	{
		for (DamageLook look : AROUND_THE_CROSSHAIR)
		{
			for (int amount : new int[]{0, 1, 9, 99})
			{
				for (long age = 0; age < DamageTaken.LIFE_MS; age += 50)
				{
					BufferedImage image = drawFresh(look, amount, age);
					String when = look + " " + amount + " after " + age;
					assertTrue(when, isEmpty(image, new Rectangle(MIDDLE_X - 8, MIDDLE_Y - 8, 16, 16)));
					int all = drawnPixels(image);
					assertEquals(when, all, drawnPixels(image.getSubimage(MIDDLE_X - 75, MIDDLE_Y - 75, 150, 150)));
				}
			}
		}
	}

	@Test
	public void redIsDamageAndBlueIsABlock()
	{
		for (DamageLook look : AROUND_THE_CROSSHAIR)
		{
			assertTrue(look + " hit", reddish(drawFresh(look, 9, 200)) > 0);
			assertEquals(look + " hit", 0, bluish(drawFresh(look, 9, 200)));
			assertTrue(look + " block", bluish(drawFresh(look, 0, 200)) > 0);
			assertEquals(look + " block", 0, reddish(drawFresh(look, 0, 200)));
		}
	}

	@Test
	public void aBiggerHitShowsMore()
	{
		for (DamageLook look : List.of(DamageLook.ENSO, DamageLook.RIPPLE, DamageLook.DIAL, DamageLook.DOT, DamageLook.LINE))
		{
			int small = reddish(drawFresh(look, 2, 400));
			int middling = reddish(drawFresh(look, 20, 400));
			int half = reddish(drawFresh(look, HITPOINTS / 2, 400));
			assertTrue(look + ": " + small + ", " + middling + ", " + half, small * 1.1 < middling && middling * 1.1 < half);
		}
	}

	@Test
	public void aBlockedSealIsOnlyItsOutline()
	{
		int inked = reddish(drawFresh(DamageLook.SEAL, 9, 200));
		int outline = bluish(drawFresh(DamageLook.SEAL, 0, 200));
		assertTrue(outline + " of " + inked, outline > 0 && outline * 2 < inked);
	}

	@Test
	public void splatIsTheGamesOwnImage()
	{
		damage.add(HitsplatID.DAMAGE_ME, 9, 1000);
		assertTrue(has(draw(DamageLook.SPLAT, 1100), GAME_RED));
		damage.add(HitsplatID.BLOCK_ME, 0, 3000);
		assertTrue(has(draw(DamageLook.SPLAT, 3100), GAME_BLUE));
	}

	@Test
	public void splatIsANumberUntilTheGameHasItsImages()
	{
		gameHasImages = false;
		damage.add(HitsplatID.DAMAGE_ME, 9, 1000);
		assertTrue(isAnythingDrawn(draw(DamageLook.SPLAT, 1100)));
	}

	@Test
	public void healingIsNotDamage()
	{
		damage.add(HitsplatID.HEAL, 20, 1000);
		damage.add(HitsplatID.PRAYER_DRAIN, 20, 1000);
		assertTrue(!isAnythingDrawn(draw(DamageLook.NUMBER, 1100)));
		damage.add(HitsplatID.POISON, 6, 1000);
		assertTrue("poison is", isAnythingDrawn(draw(DamageLook.NUMBER, 1100)));
	}

	@Test
	public void twoHitsAtOnceAreBothReadable()
	{
		damage.add(HitsplatID.DAMAGE_ME, 9, 1000);
		int one = drawnPixels(draw(DamageLook.NUMBER, 1100));
		damage.add(HitsplatID.DAMAGE_ME, 9, 1000);
		assertEquals(2 * one, drawnPixels(draw(DamageLook.NUMBER, 1100)));
		assertNotEquals(0, one);
	}

	private int edgeStrength(int amount)
	{
		DamageTaken fresh = new DamageTaken(id -> null);
		fresh.add(HitsplatID.DAMAGE_ME, amount, 1000);
		return alpha(draw(fresh, DamageLook.EDGES, 1100), VIEW.x, MIDDLE_Y);
	}

	private static BufferedImage drawFresh(DamageLook look, int amount, long ageMs)
	{
		DamageTaken fresh = new DamageTaken(id -> null);
		fresh.add(amount == 0 ? HitsplatID.BLOCK_ME : HitsplatID.DAMAGE_ME, amount, 1000);
		return draw(fresh, look, 1000 + ageMs);
	}

	private static int reddish(BufferedImage image)
	{
		return pixelsWhere(image, color -> color.getRed() > color.getBlue() + 60);
	}

	private static int bluish(BufferedImage image)
	{
		return pixelsWhere(image, color -> color.getBlue() > color.getRed() + 30);
	}

	private static int pixelsWhere(BufferedImage image, Predicate<Color> wanted)
	{
		int found = 0;
		for (int rgb : image.getRGB(0, 0, image.getWidth(), image.getHeight(), null, 0, image.getWidth()))
		{
			found += rgb >>> 24 > 60 && wanted.test(new Color(rgb)) ? 1 : 0;
		}
		return found;
	}

	private BufferedImage draw(DamageLook look, long nowMs)
	{
		return draw(damage, look, nowMs);
	}

	private static BufferedImage draw(DamageTaken damage, DamageLook look, long nowMs)
	{
		BufferedImage image = new BufferedImage(VIEW.x + VIEW.width + 10, VIEW.y + VIEW.height + 10, BufferedImage.TYPE_INT_ARGB);
		Graphics2D graphics = image.createGraphics();
		damage.draw(graphics, VIEW, look, HITPOINTS, nowMs);
		graphics.dispose();
		return image;
	}

	private static BufferedImage square(Color color)
	{
		BufferedImage image = new BufferedImage(24, 23, BufferedImage.TYPE_INT_ARGB);
		Graphics2D graphics = image.createGraphics();
		graphics.setColor(color);
		graphics.fillRect(0, 0, 24, 23);
		graphics.dispose();
		return image;
	}

	private static int alpha(BufferedImage image, int x, int y)
	{
		return image.getRGB(x, y) >>> 24;
	}

	private static boolean isAnythingDrawn(BufferedImage image)
	{
		return drawnPixels(image) > 0;
	}

	private static int drawnPixels(BufferedImage image)
	{
		int drawn = 0;
		for (int rgb : image.getRGB(0, 0, image.getWidth(), image.getHeight(), null, 0, image.getWidth()))
		{
			drawn += rgb >>> 24 > 0 ? 1 : 0;
		}
		return drawn;
	}

	private static boolean isEmpty(BufferedImage image, Rectangle area)
	{
		return drawnPixels(image.getSubimage(area.x, area.y, area.width, area.height)) == 0;
	}

	private static boolean has(BufferedImage image, Color color)
	{
		for (int rgb : image.getRGB(0, 0, image.getWidth(), image.getHeight(), null, 0, image.getWidth()))
		{
			if (rgb == color.getRGB())
			{
				return true;
			}
		}
		return false;
	}
}
