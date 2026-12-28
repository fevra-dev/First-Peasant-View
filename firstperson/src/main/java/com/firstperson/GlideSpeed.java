package com.firstperson;

public enum GlideSpeed
{
	OFF(0, 0),
	QUICK(150, 90),
	NORMAL(250, 150),
	SLOW(400, 240);

	final int inMs;
	final int outMs;

	GlideSpeed(int inMs, int outMs)
	{
		this.inMs = inMs;
		this.outMs = outMs;
	}
}
