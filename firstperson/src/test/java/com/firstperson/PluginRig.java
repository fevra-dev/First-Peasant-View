package com.firstperson;

import static org.junit.Assert.assertEquals;

import com.google.inject.AbstractModule;
import com.google.inject.Guice;
import com.google.inject.Injector;
import com.google.inject.Provides;
import java.awt.Container;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.io.File;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.concurrent.ScheduledExecutorService;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.MenuAction;
import net.runelite.api.NPC;
import net.runelite.api.Renderable;
import net.runelite.api.events.BeforeRender;
import net.runelite.api.events.FocusChanged;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.MenuOptionClicked;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.callback.RenderCallbackManager;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.config.Keybind;
import net.runelite.client.config.RuneLiteConfig;
import net.runelite.client.eventbus.EventBus;
import net.runelite.client.events.PluginChanged;
import net.runelite.client.game.SpriteManager;
import net.runelite.client.input.KeyListener;
import net.runelite.client.input.KeyManager;
import net.runelite.client.input.MouseManager;
import net.runelite.client.plugins.camera.CameraConfig;
import net.runelite.client.plugins.camera.CameraPlugin;
import net.runelite.client.ui.DrawManager;
import net.runelite.client.ui.overlay.OverlayManager;
import net.runelite.client.ui.overlay.tooltip.TooltipManager;

/** The real plugin and the real core Camera plugin, on RuneLite's own event bus and settings store, over a scripted client. */
class PluginRig
{
	private static final int TOGGLE_KEY = KeyEvent.VK_F7;
	private static final ScheduledExecutorService IDLE_EXECUTOR = FakeClient.proxy(ScheduledExecutorService.class, (name, args) -> null);

	final FakeClient game = new FakeClient();
	final EventBus eventBus = new EventBus(e ->
	{
		throw new AssertionError(e);
	});
	final FirstPersonPlugin plugin = new FirstPersonPlugin();
	final CameraPlugin cameraPlugin = new CameraPlugin();
	private final ConfigManager settings;
	private final Injector injector;
	private long nanos = 1_000_000_000;
	private int eyeKey;
	private char eyeCharacter;

	PluginRig() throws Exception
	{
		plugin.nanoClock = () -> nanos;
		settings = settingsStore();
		set("firstperson", "toggleKey", new Keybind(TOGGLE_KEY, 0));
		set("firstperson", "eyeZoom", 128);
		set("firstperson", "lockZoom", true);
		set("firstperson", "zoomCloseness", 1034);
		set("firstperson", "indoorOverhead", true);
		bindEyeKey(KeyEvent.VK_3, '3');
		injector = Guice.createInjector(new AbstractModule()
		{
			@Override
			protected void configure()
			{
				bind(Client.class).toInstance(game.client);
				bind(EventBus.class).toInstance(eventBus);
				bind(ConfigManager.class).toInstance(settings);
				bind(OverlayManager.class).toInstance(bare(OverlayManager.class, settings, game.client));
				bind(TooltipManager.class).toInstance(bare(TooltipManager.class));
				bind(SpriteManager.class).toInstance(bare(SpriteManager.class));
				bind(FirstPersonPlugin.class).toInstance(plugin);
				bind(CameraPlugin.class).toInstance(cameraPlugin);
			}

			@Provides
			FirstPersonConfig ours()
			{
				return settings.getConfig(FirstPersonConfig.class);
			}

			@Provides
			RuneLiteConfig runeLites()
			{
				return settings.getConfig(RuneLiteConfig.class);
			}

			@Provides
			CameraConfig theirs()
			{
				return settings.getConfig(CameraConfig.class);
			}
		});
	}

	void bindEyeKey(int keyCode, char character)
	{
		eyeKey = keyCode;
		eyeCharacter = character;
		set("firstperson", "eyeViewKey", new Keybind(keyCode, 0));
	}

	/** What core Key Remapping does to a key it remaps, when it gets the key first. Call before starting the plugin. */
	void remapEyeKeyTo(int keyCode)
	{
		keys().registerKeyListener(new KeyAdapter()
		{
			@Override
			public void keyPressed(KeyEvent e)
			{
				e.setKeyCode(keyCode);
				e.setKeyChar(KeyEvent.CHAR_UNDEFINED);
			}
		});
	}

	void set(String group, String key, Object value)
	{
		settings.setConfiguration(group, key, value);
	}

	<T> T get(String group, String key, Class<T> type)
	{
		return settings.getConfiguration(group, key, type);
	}

	void startPlugin() throws Exception
	{
		plugin.startUp();
		eventBus.register(plugin);
		eventBus.post(new PluginChanged(plugin, true));
		runClientThread();
	}

	void stopPlugin() throws Exception
	{
		eventBus.unregister(plugin);
		plugin.shutDown();
		eventBus.post(new PluginChanged(plugin, false));
		runClientThread();
	}

	void startCameraPlugin() throws Exception
	{
		set("runelite", "cameraplugin", true);
		invoke(cameraPlugin, "startUp");
		eventBus.register(cameraPlugin);
		eventBus.post(new PluginChanged(cameraPlugin, true));
		runClientThread();
	}

	void stopCameraPlugin() throws Exception
	{
		set("runelite", "cameraplugin", false);
		eventBus.unregister(cameraPlugin);
		invoke(cameraPlugin, "shutDown");
		eventBus.post(new PluginChanged(cameraPlugin, false));
		runClientThread();
	}

	void pressToggleKey()
	{
		keys().processKeyPressed(keyEvent(KeyEvent.KEY_PRESSED, TOGGLE_KEY, KeyEvent.CHAR_UNDEFINED));
		keys().processKeyReleased(keyEvent(KeyEvent.KEY_RELEASED, TOGGLE_KEY, KeyEvent.CHAR_UNDEFINED));
		clientTurn();
	}

	/** A tap, and time for everything it starts. */
	void pressEyeKey()
	{
		tapEyeKey();
		passMs(Glide.IN_MS);
		passMs(Glide.OUT_MS);
	}

	void tapEyeKey()
	{
		eyeKeyDown();
		eyeKeyUp();
	}

	/** One press, or one repeat while held. Answers whether the game got it. */
	boolean eyeKeyDown()
	{
		KeyEvent pressed = keyEvent(KeyEvent.KEY_PRESSED, eyeKey, eyeCharacter);
		KeyEvent typed = typed(eyeCharacter);
		keys().processKeyPressed(pressed);
		keys().processKeyTyped(typed);
		assertEquals("the press and its character go the same way", pressed.isConsumed(), typed.isConsumed());
		clientTurn();
		return !pressed.isConsumed();
	}

	void eyeKeyUp()
	{
		eyeKeyUpBeforeTheNextFrame();
		clientTurn();
	}

	void eyeKeyUpBeforeTheNextFrame()
	{
		keys().processKeyReleased(keyEvent(KeyEvent.KEY_RELEASED, eyeKey, eyeCharacter));
	}

	boolean typeReachesGame(char character)
	{
		KeyEvent typed = typed(character);
		keys().processKeyTyped(typed);
		return !typed.isConsumed();
	}

	boolean clickReachesGame(int x, int y)
	{
		MouseEvent click = new MouseEvent(new Container(), MouseEvent.MOUSE_PRESSED, 0, 0, x, y, 1, false, MouseEvent.BUTTON1);
		return !injector.getInstance(MouseManager.class).processMousePressed(click).isConsumed();
	}

	boolean actionReachesGame(MenuAction action)
	{
		return actionReachesGame(action, null);
	}

	boolean actionReachesGame(MenuAction action, NPC npc)
	{
		MenuOptionClicked chosen = new MenuOptionClicked(FakeClient.menuEntry(action, npc));
		eventBus.post(chosen);
		return !chosen.isConsumed();
	}

	/** Whether a cursor left of the middle turns the view, and the view is then put back. */
	boolean cursorSteers() throws Exception
	{
		int yaw = game.yawTarget;
		game.mouseX = 0;
		frame();
		steeringFrame();
		boolean turned = game.yawTarget != yaw;
		game.mouseX = FakeClient.CENTER_X;
		game.yawTarget = yaw;
		return turned;
	}

	void loseFocus()
	{
		FocusChanged event = new FocusChanged();
		event.setFocused(false);
		eventBus.post(event);
		clientTurn();
	}

	void enter(GameState state)
	{
		game.gameState = state;
		GameStateChanged event = new GameStateChanged();
		event.setGameState(state);
		eventBus.post(event);
		clientTurn();
	}

	void passMs(long ms)
	{
		nanos += ms * 1_000_000;
		clientTurn();
	}

	/** Plays on at 50 frames a second. */
	void playMs(int ms)
	{
		for (int played = 0; played < ms; played += 20)
		{
			game.tick();
			passMs(20);
		}
	}

	private void clientTurn()
	{
		runClientThread();
		frame();
	}

	private KeyManager keys()
	{
		return injector.getInstance(KeyManager.class);
	}

	private abstract static class KeyAdapter extends java.awt.event.KeyAdapter implements KeyListener
	{
	}

	private static KeyEvent typed(char character)
	{
		return new KeyEvent(new Container(), KeyEvent.KEY_TYPED, 0, 0, KeyEvent.VK_UNDEFINED, character);
	}

	private static KeyEvent keyEvent(int id, int keyCode, char character)
	{
		return new KeyEvent(new Container(), id, 0, 0, keyCode, character)
		{
			@Override
			public int getExtendedKeyCode()
			{
				return keyCode;
			}
		};
	}

	void lookUpFor(int frames) throws Exception
	{
		steerFor(frames, 0);
	}

	void lookDownFor(int frames) throws Exception
	{
		steerFor(frames, FakeClient.CENTER_Y * 2);
	}

	private void steerFor(int frames, int cursorY) throws Exception
	{
		FirstPersonLookHandler look = plugin.getLookHandler();
		look.setLookHeld(true);
		game.mouseX = FakeClient.CENTER_X;
		game.mouseY = cursorY;
		for (int i = 0; i < frames; i++)
		{
			steeringFrame();
		}
		look.setLookHeld(false);
	}

	/** A frame that the look handler takes for 20 ms. */
	void steeringFrame() throws Exception
	{
		Field last = FirstPersonLookHandler.class.getDeclaredField("lastFrameNanos");
		last.setAccessible(true);
		last.setLong(plugin.getLookHandler(), nanos - 20_000_000);
		frame();
	}

	void frame()
	{
		beforeRender();
		drawComplete();
	}

	void beforeRender()
	{
		game.drawnPitch = Math.max(game.pitchTarget, (int) Math.round(game.pitchFloor));
		eventBus.post(new BeforeRender());
	}

	int pixelsDrawnOverTheGame()
	{
		BufferedImage screen = new BufferedImage(FakeClient.CENTER_X * 2, FakeClient.CENTER_Y * 2, BufferedImage.TYPE_INT_ARGB);
		injector.getInstance(FirstPersonOverlay.class).render(screen.createGraphics());
		int drawn = 0;
		for (int rgb : screen.getRGB(0, 0, screen.getWidth(), screen.getHeight(), null, 0, screen.getWidth()))
		{
			drawn += rgb == 0 ? 0 : 1;
		}
		return drawn;
	}

	boolean draws(Renderable entity)
	{
		return injector.getInstance(RenderCallbackManager.class).addEntity(entity, false);
	}

	void drawComplete()
	{
		injector.getInstance(DrawManager.class).processDrawComplete(() -> null);
	}

	void runClientThread()
	{
		try
		{
			invoke(injector.getInstance(ClientThread.class), "invoke");
		}
		catch (Exception e)
		{
			throw new AssertionError(e);
		}
	}

	private ConfigManager settingsStore() throws Exception
	{
		ConfigManager manager = construct(ConfigManager.class, eventBus, IDLE_EXECUTOR);
		Field profile = ConfigManager.class.getDeclaredField("configProfile");
		profile.setAccessible(true);
		Constructor<?> empty = profile.getType().getDeclaredConstructor(File.class);
		empty.setAccessible(true);
		profile.set(manager, empty.newInstance(new File("no-such-profile")));
		return manager;
	}

	private static <T> T bare(Class<T> type, Object... known)
	{
		try
		{
			return construct(type, known);
		}
		catch (Exception e)
		{
			throw new AssertionError(e);
		}
	}

	private static <T> T construct(Class<T> type, Object... known) throws Exception
	{
		Constructor<?> constructor = type.getDeclaredConstructors()[0];
		constructor.setAccessible(true);
		Object[] args = new Object[constructor.getParameterCount()];
		for (int i = 0; i < args.length; i++)
		{
			for (Object candidate : known)
			{
				if (constructor.getParameterTypes()[i].isInstance(candidate))
				{
					args[i] = candidate;
				}
			}
		}
		return type.cast(constructor.newInstance(args));
	}

	private static void invoke(Object target, String method) throws Exception
	{
		Method m = target.getClass().getDeclaredMethod(method);
		m.setAccessible(true);
		m.invoke(target);
	}
}
