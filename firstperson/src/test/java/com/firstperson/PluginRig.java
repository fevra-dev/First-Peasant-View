package com.firstperson;

import com.google.inject.AbstractModule;
import com.google.inject.Guice;
import com.google.inject.Injector;
import com.google.inject.Provides;
import java.awt.Container;
import java.awt.event.KeyEvent;
import java.io.File;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.concurrent.ScheduledExecutorService;
import net.runelite.api.Client;
import net.runelite.api.events.BeforeRender;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.config.Keybind;
import net.runelite.client.config.RuneLiteConfig;
import net.runelite.client.eventbus.EventBus;
import net.runelite.client.events.PluginChanged;
import net.runelite.client.game.NPCManager;
import net.runelite.client.input.KeyManager;
import net.runelite.client.plugins.camera.CameraConfig;
import net.runelite.client.plugins.camera.CameraPlugin;
import net.runelite.client.ui.DrawManager;
import net.runelite.client.ui.overlay.OverlayManager;
import net.runelite.client.ui.overlay.tooltip.TooltipManager;

/** The real plugin and the real core Camera plugin, on RuneLite's own event bus and settings store, over a scripted client. */
class PluginRig
{
	private static final int TOGGLE_KEY = KeyEvent.VK_F7;
	private static final int EYE_KEY = KeyEvent.VK_F8;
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

	PluginRig() throws Exception
	{
		settings = settingsStore();
		set("firstperson", "toggleKey", new Keybind(TOGGLE_KEY, 0));
		set("firstperson", "eyeViewKey", new Keybind(EYE_KEY, 0));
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
				bind(NPCManager.class).toInstance(bare(NPCManager.class, IDLE_EXECUTOR));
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

	void set(String group, String key, Object value)
	{
		settings.setConfiguration(group, key, value);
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

	void pressToggleKey() throws Exception
	{
		press(TOGGLE_KEY);
	}

	void pressEyeKey() throws Exception
	{
		press(EYE_KEY);
	}

	private void press(int keyCode) throws Exception
	{
		KeyManager keys = injector.getInstance(KeyManager.class);
		keys.processKeyPressed(keyEvent(KeyEvent.KEY_PRESSED, keyCode));
		keys.processKeyReleased(keyEvent(KeyEvent.KEY_RELEASED, keyCode));
		runClientThread();
		frame();
	}

	private static KeyEvent keyEvent(int id, int keyCode)
	{
		return new KeyEvent(new Container(), id, 0, 0, keyCode, KeyEvent.CHAR_UNDEFINED)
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
			Field last = FirstPersonLookHandler.class.getDeclaredField("lastFrameNanos");
			last.setAccessible(true);
			last.setLong(look, System.nanoTime() - 20_000_000);
			frame();
		}
		look.setLookHeld(false);
	}

	void frame()
	{
		game.drawnPitch = game.pitchTarget;
		eventBus.post(new BeforeRender());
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
