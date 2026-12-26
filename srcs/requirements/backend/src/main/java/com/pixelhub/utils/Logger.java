package com.pixelhub.utils;

// control detailed logs without changing normal startup and error messages
public final class Logger
{
	public static final boolean	DEBUG = "1".equals(System.getenv("PIXEL_HUB_DEBUG")); // enable detailed connection and http logs

	private Logger()
	{
	}
}
