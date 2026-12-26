package com.pixelhub.utils;

// provide common operations on ascii chars and strings
public final class CharUtils
{
	private CharUtils()
	{
	}

	public static boolean isDigit(char c)
	{
		return (c >= '0' && c <= '9');
	}

	public static boolean isAlpha(char c)
	{
		return ((c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z'));
	}

	public static boolean isAlnum(char c)
	{
		return (isAlpha(c) || isDigit(c));
	}

	public static boolean isHex(char c)
	{
		return (isDigit(c) || (c >= 'A' && c <= 'F') || (c >= 'a' && c <= 'f'));
	}

	// search for a char inside a string
	public static boolean contains(String str, char c)
	{
		int i;

		i = 0;
		while (i < str.length())
		{
			if (str.charAt(i) == c)
				return (true);
			i++;
		}
		return (false);
	}

	public static String toLower(String str)
	{
		char[]	chars;
		int		i;

		chars = str.toCharArray();
		i = 0;
		while (i < chars.length)
		{
			if (chars[i] >= 'A' && chars[i] <= 'Z')
				chars[i] = (char)(chars[i] + 'a' - 'A');
			i++;
		}
		return (new String(chars));
	}
}
