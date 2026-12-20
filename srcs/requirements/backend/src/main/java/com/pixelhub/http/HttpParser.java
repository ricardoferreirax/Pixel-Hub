package com.pixelhub.http;

import java.nio.charset.StandardCharsets;

// parses and validates incoming http requests
public final class HttpParser
{
	private HttpParser()
	{
	}

	// search for \r\n\r\n marking end of http header section
	// return pos immediately after delimiter or -1 when headers are still incomplete
	public static int findHeaderEnd(byte[] buffer, int size)
	{
		int	i;

		i = 0;
		if (size < 4) // reject incomplete headers
			return (-1);
		while (i <= size - 4)
		{
			if (buffer[i] == '\r' && buffer[i + 1] == '\n' && buffer[i + 2] == '\r' && buffer[i + 3] == '\n')
				return (i + 4);
			i++;
		}
		return (-1);
	}

	// search for first \r\n in request buffer
	// return pos of \r char excluding both delimiter bytes from request line
	private static int findLineEnd(byte[] buffer, int size)
	{
		int	i;

		i = 0;
		while (i < size - 1) // search for two consecutive delimiter bytes
		{
			if (buffer[i] == '\r' && buffer[i + 1] == '\n')
				return (i);
			i++;
		}
		return (-1);
	}

	// validate http method chars according to token syntax
	// accept ascii letters, digits and allowed special chars
	private static boolean isValidMethod(String method)
	{
		int		i;
		int		j;
		char	c;
		String	special;

		i = 0;
		special = "!#$%&'*+-.^_`|~";
		if (method.length() == 0) // reject empty methods
			return (false);
		while (i < method.length())
		{
			c = method.charAt(i);
			if ((c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')) // accept alphanumeric chars
			{
				i++;
				continue;
			}
			j = 0;
			while (j < special.length() && special.charAt(j) != c) // search for allowed special chars
				j++;
			if (j == special.length()) // char was not found
				return (false);
			i++;
		}
		return (true);
	}

	// validate origin form request target
	// require absolute path beginning with '/' and reject invalid chars and malformed percent encoded bytes
	private static boolean isValidPath(String target)
	{
		int		i;
		int		j;
		char	c;
		String	special;

		i = 0;
		special = "-._~!$&'()*+,;=:@/?";
		if (target.length() == 0 || target.charAt(0) != '/') // reject empty targets and paths without leading slash
			return (false);
		while (i < target.length())
		{
			c = target.charAt(i);
			if ((c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')) // accept ascii letters and digits
			{
				i++;
				continue;
			}
			if (c == '%') // validate percent encoded chars
			{
				if (i + 2 >= target.length()) // two hexadecimal digits must follow '%'
					return (false);
				j = 1;
				while (j <= 2)
				{
					c = target.charAt(i + j);
					if (!(c >= '0' && c <= '9') && !(c >= 'A' && c <= 'F') && !(c >= 'a' && c <= 'f')) // reject non-hexadecimal chars
						return (false);
					j++;
				}
				i += 3; // skip validated percent encoded sequence
				continue;
			}
			j = 0;
			while (j < special.length() && special.charAt(j) != c) // search for permitted uri chars
				j++;
			if (j == special.length())
				return (false);
			i++;
		}
		return (true);
	}

	// validate http version syntax
	// require http prefix followed by a major version, a period and a minor version.
	private static boolean isValidVersion(String version)
	{
		if (version.length() != 8) // HTTP/X.X requires exactly 8 chars
			return (false);
		if (version.charAt(0) != 'H' || version.charAt(1) != 'T' || version.charAt(2) != 'T' || version.charAt(3) != 'P' 
			|| version.charAt(4) != '/') // validate protocol name and separator
			return (false);
		if (version.charAt(5) < '0' || version.charAt(5) > '9') // validate major version
			return (false);
		if (version.charAt(6) != '.') // validate version separator
			return (false);
		if (version.charAt(7) < '0' || version.charAt(7) > '9') // validate minor version
			return (false);
		return (true);
	}

	// extract and validate http request line
	public static HttpRequest parseRequestLine(byte[] buffer, int size)
	{
		HttpRequest	request;
		String		target;
		int			lineEnd;
		int			start;
		int			i;

		lineEnd = findLineEnd(buffer, size); // locate end of first http line
		if (lineEnd <= 0)
			return (null);
		request = new HttpRequest(); // allocate new request to store extracted components
		i = 0;
		while (i < lineEnd && buffer[i] != ' ') // find first space separating method and request target
			i++;
		if (i == 0 || i == lineEnd) // reject missing method or missing separator
			return (null);
		request.method = new String(buffer, 0, i, StandardCharsets.US_ASCII); // extract method from received bytes
		if (!isValidMethod(request.method))
			return (null);
		i++; // move past first space
		start = i; // store start of request target
		while (i < lineEnd && buffer[i] != ' ') // locate second space separating target and version
			i++;
		if (i == start || i == lineEnd) // reject empty target or missing protocol version
			return (null);
		target = new String(buffer, start, i - start, StandardCharsets.US_ASCII); // extract complete request target
		if (!isValidPath(target))
			return (null);
		i++; // move past second space
		request.version = new String(buffer, i, lineEnd - i, StandardCharsets.US_ASCII); // extract remaining bytes as http version
		if (!isValidVersion(request.version))
			return (null);
		i = 0;
		while (i < target.length() && target.charAt(i) != '?') // search for query separator inside request target
			i++;
		request.path = target.substring(0, i); // extract path without query params
		if (i < target.length())
			request.query = target.substring(i + 1); // extract optional query string
		return (request);
	}
}
