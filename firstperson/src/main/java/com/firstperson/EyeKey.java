package com.firstperson;

final class EyeKey
{
	static final long TAP_MS = 300;

	enum Release { NONE, TAP, HOLD }

	private enum Press { NONE, WAITING, WAITING_FOR_HOLD }

	private boolean held;
	private boolean spent;
	private boolean clicked;
	private long pressedMs;
	private Press press = Press.NONE;
	private Release release = Release.NONE;

	synchronized void pressed(long nowMs)
	{
		begin(nowMs, Press.WAITING);
	}

	synchronized void pressedIntoChat(long nowMs)
	{
		begin(nowMs, Press.WAITING_FOR_HOLD);
	}

	private void begin(long nowMs, Press kind)
	{
		if (held)
		{
			return;
		}
		held = true;
		spent = false;
		clicked = false;
		pressedMs = nowMs;
		press = kind;
		release = Release.NONE;
	}

	synchronized void released(long nowMs)
	{
		if (isDown())
		{
			release = isHold(nowMs) ? Release.HOLD : Release.TAP;
		}
		if (press == Press.WAITING_FOR_HOLD)
		{
			press = Press.NONE;
		}
		held = false;
	}

	synchronized boolean isHold(long nowMs)
	{
		return isDown() && (clicked || nowMs - pressedMs >= TAP_MS);
	}

	synchronized void clickLanded()
	{
		clicked = held;
	}

	synchronized boolean takePress()
	{
		return take(Press.WAITING);
	}

	synchronized boolean takeHeldPress(long nowMs)
	{
		return nowMs - pressedMs >= TAP_MS && take(Press.WAITING_FOR_HOLD);
	}

	private boolean take(Press kind)
	{
		if (press != kind)
		{
			return false;
		}
		press = Press.NONE;
		return true;
	}

	synchronized Release takeRelease()
	{
		Release taken = release;
		release = Release.NONE;
		return taken;
	}

	synchronized boolean isDown()
	{
		return held && !spent && press != Press.WAITING_FOR_HOLD;
	}

	synchronized void clear()
	{
		spent = held;
		press = Press.NONE;
		release = Release.NONE;
	}
}
