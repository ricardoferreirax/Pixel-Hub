package com.pixelhub.utils;

public final class Parser
{
	private static final int MAX_PORT = 65535; // max port

	// prevent instantiation of utility class
	private Parser()
	{
	}

	private static boolean isDigit(char c)
	{
		return (c >= '0' && c <= '9');
	}

	public static int parsePositiveInt(String str)
	{
		int result;
		int digit;
		int i;

		if (str == null || str.length() == 0)
			throw new IllegalArgumentException("Empty numeric value");
		result = 0;
		i = 0;
		while (i < str.length())
		{
			if (!isDigit(str.charAt(i)))
				throw new IllegalArgumentException("Invalid numeric value");
			digit = str.charAt(i) - '0';
			if (result > (Integer.MAX_VALUE - digit) / 10)
				throw new IllegalArgumentException("Integer overflow");
			result = result * 10 + digit;
			i++;
		}
		return (result);
	}

	public static int parsePort(String str)
	{
		int port;

		port = parsePositiveInt(str);
		if (port < 1 || port > MAX_PORT)
			throw new IllegalArgumentException("Port must be between 1 and 65535");
		return (port);
	}
}
