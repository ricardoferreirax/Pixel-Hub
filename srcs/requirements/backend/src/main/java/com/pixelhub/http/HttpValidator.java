package com.pixelhub.http;

import com.pixelhub.utils.CharUtils;
import com.pixelhub.utils.Parser;

// validate syntax of http request components before processing them
final class HttpValidator
{
	private HttpValidator()
	{
	}

	// validate raw request line bytes before converting them into strings
	// reject control chars and non ascii bytes
	static boolean isValidRequestLine(byte[] buffer, int size)
	{
		int i;
		int c;

		i = 0;
		while (i < size)
		{
			c = buffer[i] & 0xFF;
			if (c < 32 || c > 126)
				return (false);
			i++;
		}
		return (true);
	}

	// validate http tokens used by request methods and header names
	// accept alphanumeric chars and allowed special chars
	static boolean isValidToken(String token)
	{
		int		i;
		char	c;
		String	special;

		i = 0;
		special = "!#$%&'*+-.^_`|~";
		if (token.length() == 0)
			return (false);
		while (i < token.length())
		{
			c = token.charAt(i);
			if (!CharUtils.isAlnum(c) && !CharUtils.contains(special, c))
				return (false);
			i++;
		}
		return (true);
	}

	// validate request target and reject invalid uri chars
	// verify that percent encoded chars contain two hexadecimal digits
	static boolean isValidPath(String target)
	{
		int		i;
		char	c;
		String	special;

		i = 0;
		special = "-._~!$&'()*+,;=:@/?";
		if (target.length() == 0 || target.charAt(0) != '/')
			return (false);
		while (i < target.length())
		{
			c = target.charAt(i);
			if (c == '%')
			{
				if (i + 2 >= target.length() || !CharUtils.isHex(target.charAt(i + 1))
					|| !CharUtils.isHex(target.charAt(i + 2)))
					return (false);
				i += 3;
				continue;
			}
			if (!CharUtils.isAlnum(c) && !CharUtils.contains(special, c))
				return (false);
			i++;
		}
		return (true);
	}

	// validate http version syntax using HTTP/X.X format
	// verify protocol name, separators and numeric version chars
	static boolean isValidVersion(String version)
	{
		if (version.length() != 8)
			return (false);
		if (!version.startsWith("HTTP/") || version.charAt(6) != '.')
			return (false);
		return (CharUtils.isDigit(version.charAt(5)) && CharUtils.isDigit(version.charAt(7)));
	}

	// validate hostname and optional port from http host header
	// reject invalid chars, empty labels and invalid port nbrs
	static boolean isValidHost(String host)
	{
		int		i;
		int		length;
		char	c;

		i = 0;
		length = 0;
		while (i < host.length() && host.charAt(i) != ':')
		{
			c = host.charAt(i);
			if (c == '.')
			{
				if (length == 0 || host.charAt(i - 1) == '-')
					return (false);
				length = 0;
			}
			else
			{
				if ((!CharUtils.isAlnum(c) && c != '-') || (c == '-' && length == 0))
					return (false);
				length++;
				if (length > 63)
					return (false);
			}
			i++;
		}
		if (length == 0 || i > 253 || host.charAt(i - 1) == '-')
			return (false);
		if (i == host.length())
			return (true);
		try
		{
			Parser.parsePort(host.substring(i + 1));
		}
		catch (IllegalArgumentException e)
		{
			return (false);
		}
		return (true);
	}
}
