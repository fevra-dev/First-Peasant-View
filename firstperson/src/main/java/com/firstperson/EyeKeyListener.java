package com.firstperson;

import java.awt.event.KeyEvent;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.gameval.VarClientID;
import net.runelite.api.vars.InputType;
import net.runelite.api.widgets.Widget;
import net.runelite.client.config.Keybind;
import net.runelite.client.input.KeyListener;

/** Decides, as the eye view key goes down, whether that press belongs to the plugin or to whatever is being typed (ADR-0003 rule 3, ADR-0004). */
class EyeKeyListener implements KeyListener
{
	private enum Owner { NOBODY, GAME, PLUGIN, CHAT_UNTIL_HELD }

	private final Client client;
	private final FirstPersonPlugin plugin;
	private final FirstPersonConfig config;

	private Owner owner = Owner.NOBODY;
	private int heldKeyCode;
	private char heldCharacter;
	private boolean swallowing;

	@Inject
	EyeKeyListener(Client client, FirstPersonPlugin plugin, FirstPersonConfig config)
	{
		this.client = client;
		this.plugin = plugin;
		this.config = config;
	}

	/** RuneLite withholds even releases on the login screen from listeners that say no here. */
	@Override
	public boolean isEnabledOnLoginScreen()
	{
		return true;
	}

	@Override
	public synchronized void keyPressed(KeyEvent e)
	{
		if (!config.eyeViewKey().matches(e))
		{
			return;
		}
		boolean repeat = owner != Owner.NOBODY && e.getExtendedKeyCode() == heldKeyCode;
		if (!repeat)
		{
			release();
			begin(e);
		}
		swallowing = owner == Owner.PLUGIN || owner == Owner.CHAT_UNTIL_HELD && repeat;
		boolean modifier = Keybind.getModifierForKeyCode(e.getKeyCode()) != null;
		if (swallowing && !modifier)
		{
			e.consume();
		}
	}

	private void begin(KeyEvent e)
	{
		heldKeyCode = e.getExtendedKeyCode();
		heldCharacter = e.getKeyChar();
		owner = ownerOfNewPress(e);
		if (owner == Owner.PLUGIN)
		{
			plugin.eyeKey.pressed(plugin.nowForKeysMs());
		}
		else if (owner == Owner.CHAT_UNTIL_HELD)
		{
			plugin.eyeKey.pressedIntoChat(plugin.nowForKeysMs());
		}
	}

	@Override
	public synchronized void keyTyped(KeyEvent e)
	{
		if (swallowing && e.getKeyChar() == heldCharacter)
		{
			e.consume();
		}
	}

	@Override
	public synchronized void keyReleased(KeyEvent e)
	{
		if (e.getExtendedKeyCode() == heldKeyCode)
		{
			release();
		}
	}

	@Override
	public synchronized void focusLost()
	{
		release();
	}

	private void release()
	{
		if (owner == Owner.PLUGIN || owner == Owner.CHAT_UNTIL_HELD)
		{
			plugin.eyeKey.released(plugin.nowForKeysMs());
		}
		owner = Owner.NOBODY;
		swallowing = false;
	}

	private Owner ownerOfNewPress(KeyEvent e)
	{
		if (isOnLoginScreen() || isSomethingElseTakingKeys() || isDialogueOpen() && (couldBeAnAnswer(e) || isTypingInABox()))
		{
			return Owner.GAME;
		}
		if (client.getVarcStrValue(VarClientID.CHATINPUT).isEmpty())
		{
			return Owner.PLUGIN;
		}
		return plugin.isEyeStateForInput() ? Owner.CHAT_UNTIL_HELD : Owner.GAME;
	}

	private boolean couldBeAnAnswer(KeyEvent e)
	{
		return isDigitOrSpace(config.eyeViewKey().getKeyCode())
			|| isDigitOrSpace(e.getKeyCode())
			|| e.getKeyChar() == ' ' || e.getKeyChar() >= '0' && e.getKeyChar() <= '9';
	}

	private static boolean isDigitOrSpace(int keyCode)
	{
		return keyCode == KeyEvent.VK_SPACE
			|| keyCode >= KeyEvent.VK_0 && keyCode <= KeyEvent.VK_9
			|| keyCode >= KeyEvent.VK_NUMPAD0 && keyCode <= KeyEvent.VK_NUMPAD9;
	}

	private boolean isTypingInABox()
	{
		return client.getVarcIntValue(VarClientID.MESLAYERMODE) != InputType.NONE.getType() || isPinPadOpen();
	}

	private boolean isPinPadOpen()
	{
		return !isHidden(InterfaceID.BankpinKeypad.UNIVERSE);
	}

	private boolean isOnLoginScreen()
	{
		GameState state = client.getGameState();
		return state == GameState.LOGIN_SCREEN || state == GameState.LOGIN_SCREEN_AUTHENTICATOR || state == GameState.LOGGING_IN;
	}

	/** Same checks as core KeyRemappingPlugin.chatboxFocused(), RuneLite 1.13.8. */
	private boolean isSomethingElseTakingKeys()
	{
		Widget chatbox = client.getWidget(InterfaceID.Chatbox.UNIVERSE);
		return chatbox == null || chatbox.getOnKeyListener() == null
			|| isOpen(InterfaceID.Worldmap.MAPLIST_DISPLAY) && client.getVarcIntValue(VarClientID.WORLDMAP_SEARCHING) == 1
			|| isOpen(InterfaceID.Reportabuse.UNIVERSE)
			|| isOpen(InterfaceID.DisplaynameMenu.ENTERNAME) && client.getVarcIntValue(VarClientID.DISPLAYNAME_INPUT_LISTENING) == 1
			|| client.getFocusedInputFieldWidget() != null;
	}

	/** Same checks as core KeyRemappingPlugin.isDialogOpen() and isOptionsDialogOpen(), RuneLite 1.13.8. */
	private boolean isDialogueOpen()
	{
		return isHidden(InterfaceID.Chatbox.MES_LAYER_HIDE)
			|| isHidden(InterfaceID.Chatbox.CHATDISPLAY)
			|| isPinPadOpen()
			|| isOpen(InterfaceID.Chatmenu.OPTIONS);
	}

	private boolean isOpen(int component)
	{
		return client.getWidget(component) != null;
	}

	private boolean isHidden(int component)
	{
		Widget widget = client.getWidget(component);
		return widget == null || widget.isSelfHidden();
	}
}
