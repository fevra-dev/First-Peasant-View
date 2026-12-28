package com.firstperson;

final class Framing
{
	final int zoom;
	final int pitch;
	final double cameraUnits;

	Framing(int zoom, int pitch, double cameraUnits)
	{
		this.zoom = zoom;
		this.pitch = pitch;
		this.cameraUnits = cameraUnits;
	}
}
