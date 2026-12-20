package com.pixelhub.http;

import com.pixelhub.utils.Parser;
import java.nio.charset.StandardCharsets;

public final class HttpParser
{
	private HttpParser()
	{
	}

	// search for \r\n\r\n marking end of http headers
	// return pos after delimiter or -1 if headers are incomplete
	public static int findHeaderEnd(byte[] buffer, int size)
	{
		int	i;

		i = 0;
		while (i <= size - 4)
		{
			if (buffer[i] == '\r' && buffer[i + 1] == '\n' && buffer[i + 2] == '\r' && buffer[i + 3] == '\n')
				return (i + 4); // return beginning of http body
			i++;
		}
		return (-1);
	}

	// locate first \r\n sequence and return pos of first byte of \r excluding both delimiter 
	// bytes from request line
	private static int findLineEnd(byte[] buffer, int size)
	{
		int	i;

		i = 0;
		while (i < size - 1)
		{
			if (buffer[i] == '\r' && buffer[i + 1] == '\n')
				return (i);
			i++;
		}
		return (-1);
	}

	// validate http tokens used by request methods and header names
	// accept alpha chars, digits and allowed special chars
	private static boolean isValidToken(String token)
	{
		int		i;
		int		j;
		char	c;
		String	special;

		i = 0;
		special = "!#$%&'*+-.^_`|~";
		if (token.length() == 0)
			return (false);
		while (i < token.length())
		{
			c = token.charAt(i);
			if ((c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9'))
			{
				i++; // accept alphanumeric chars
				continue;
			}
			j = 0;
			while (j < special.length() && special.charAt(j) != c)
				j++; // search for allowed special char
			if (j == special.length())
				return (false); // char not found
			i++;
		}
		return (true);
	}

	// validate request target and reject invalid uri chars
	// verify percent encoded chars contain two hexadecimal digits
	private static boolean isValidPath(String target)
	{
		int		i;
		int		j;
		char	c;
		String	special;

		i = 0;
		special = "-._~!$&'()*+,;=:@/?";
		if (target.length() == 0 || target.charAt(0) != '/')
			return (false); // reject empty paths or missing leading slash
		while (i < target.length())
		{
			c = target.charAt(i);
			if ((c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9'))
			{
				i++; // accept alphanumeric chars
				continue;
			}
			if (c == '%') // validate percent encoded sequence
			{
				if (i + 2 >= target.length())
					return (false); // incomplete percent encoded sequence
				j = 1;
				while (j <= 2) // validate two hexadecimal digits
				{
					c = target.charAt(i + j);
					if (!(c >= '0' && c <= '9') && !(c >= 'A' && c <= 'F') && !(c >= 'a' && c <= 'f'))
						return (false); // invalid hexadecimal digit
					j++;
				}
				i += 3; // skip validated percent encoded sequence
				continue;
			}
			j = 0;
			while (j < special.length() && special.charAt(j) != c)
				j++; // search for allowed uri char
			if (j == special.length())
				return (false); // char not found
			i++;
		}
		return (true);
	}

	// validate http version syntax using HTTP/X.X format
	// verify protocol name, separators and numeric version chars
	private static boolean isValidVersion(String version)
	{
		if (version.length() != 8)
			return (false); // HTTP/X.X requires 8 chars
		if (version.charAt(0) != 'H' || version.charAt(1) != 'T' || version.charAt(2) != 'T' || version.charAt(3) != 'P'
			|| version.charAt(4) != '/')
			return (false); // invalid protocol name
		if (version.charAt(5) < '0' || version.charAt(5) > '9')
			return (false); // invalid major version
		if (version.charAt(6) != '.')
			return (false); // invalid version separator
		if (version.charAt(7) < '0' || version.charAt(7) > '9')
			return (false); // invalid minor version
		return (true);
	}

	// validate hostname and optional port from http host header
	// reject invalid chars, empty labels and invalid port nbs
	private static boolean isValidHost(String host)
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
					return (false); // reject empty labels or trailing hyphens
				length = 0; // start new hostname label
			}
			else
			{
				if (c == '-' && length == 0)
					return (false); // hostname label cannot start with hyphen
				if (!(c >= 'a' && c <= 'z') && !(c >= 'A' && c <= 'Z') && !(c >= '0' && c <= '9') && c != '-')
					return (false); // invalid hostname char
				length++;
				if (length > 63)
					return (false); // hostname label exceeds max size
			}
			i++;
		}
		if (length == 0 || i > 253 || host.charAt(i - 1) == '-')
			return (false); // reject invalid hostname
		if (i == host.length())
			return (true); // hostname without port
		try
		{
			Parser.parsePort(host.substring(i + 1)); // validate port and integer overflow
		}
		catch (IllegalArgumentException e)
		{
			return (false);
		}
		return (true);
	}

	// extract and validate http method, request target and protocol version
	// separate optional query params from requested resource path
	public static HttpRequest parseRequestLine(byte[] buffer, int size)
	{
		HttpRequest	request;
		String		target;
		int			lineEnd;
		int			start;
		int			i;

		lineEnd = findLineEnd(buffer, size); // locate end of request line
		if (lineEnd <= 0)
			return (null); // reject empty or malformed request lines
		request = new HttpRequest();
		i = 0;
		while (i < lineEnd && buffer[i] != ' ')
			i++; // locate first space separating method and target
		if (i == 0 || i == lineEnd)
			return (null); // missing method or separator
		request.method = new String(buffer, 0, i, StandardCharsets.US_ASCII); // extract request method
		if (!isValidToken(request.method))
			return (null); // invalid method syntax
		i++; // skip first space
		start = i; // store beginning of request target
		while (i < lineEnd && buffer[i] != ' ')
			i++; // locate second space separating target and version
		if (i == start || i == lineEnd)
			return (null); // missing target or version
		target = new String(buffer, start, i - start, StandardCharsets.US_ASCII); // extract request target
		if (!isValidPath(target))
			return (null); // invalid request target
		i++; // skip second space
		request.version = new String(buffer, i, lineEnd - i, StandardCharsets.US_ASCII); // extract http version
		if (!isValidVersion(request.version))
			return (null); // invalid http version
		i = 0;
		while (i < target.length() && target.charAt(i) != '?')
			i++; // locate optional query separator
		request.path = target.substring(0, i); // extract resource path
		if (i < target.length())
			request.query = target.substring(i + 1); // extract query params
		return (request);
	}

	// extract header name and value using first colon as separator
	// normalize header name and store validated fields inside request map
	private static boolean parseHeader(HttpRequest request, String line)
	{
		String	name;
		String	value;
		char[]	chars;
		int		i;
		int		end;

		i = 0;
		while (i < line.length() && line.charAt(i) != ':')
			i++; // locate first colon
		if (i == 0 || i == line.length())
			return (false); // empty header name or missing colon
		name = line.substring(0, i); // extract header name
		if (!isValidToken(name))
			return (false); // reject invalid header names
		chars = name.toCharArray(); // convert string into mutable array
		for (i = 0; i < chars.length; i++)
		{
			if (chars[i] >= 'A' && chars[i] <= 'Z')
				chars[i] = (char)(chars[i] + 'a' - 'A'); // convert to lowercase
		}
		name = new String(chars); // rebuild normalized header name
		i = name.length() + 1; // skip colon
		end = line.length(); // store end of header line
		while (i < end && (line.charAt(i) == ' ' || line.charAt(i) == '\t'))
			i++; // skip leading spaces and tabs
		while (end > i && (line.charAt(end - 1) == ' ' || line.charAt(end - 1) == '\t'))
			end--; // remove trailing spaces and tabs
		value = line.substring(i, end); // extract header value
		if (request.headers.containsKey(name))
			return (false); // reject duplicate headers in current implementation
		if (name.equals("host") && !isValidHost(value))
			return (false); // validate hostname and optional port
		request.headers.put(name, value); // insert validated header into map
		return (true);
	}

	// iterate through all http header lines following request line
	// validate field contents and ensure required host header exists
	public static boolean parseHeaders(HttpRequest request, byte[] buffer, int headerEnd)
	{
		int		i;
		int		start;
		int		c;
		String	line;

		i = findLineEnd(buffer, headerEnd); // locate end of request line
		if (i <= 0)
			return (false);
		i += 2; // skip request line \r\n and advance to first header line
		while (i < headerEnd)
		{
			start = i; // store beginning of current header
			while (i < headerEnd && buffer[i] != '\r')
			{
				c = buffer[i] & 0xFF; // interpret received byte as unsigned
				if ((c < 32 && c != '\t') || c == 127)
					return (false); // reject invalid control chars
				i++;
			}
			if (i + 1 >= headerEnd || buffer[i + 1] != '\n')
				return (false); // reject invalid CRLF sequence
			if (i == start) // empty line marks end of headers
			{
				if (i + 2 != headerEnd)
					return (false);
				if (!request.version.equals("HTTP/1.0") && !request.headers.containsKey("host"))
					return (false); // host is required for HTTP/1.1
				return (true);
			}
			line = new String(buffer, start, i - start,
				StandardCharsets.ISO_8859_1); // preserve original header bytes
			if (!parseHeader(request, line))
				return (false); // reject malformed header
			i += 2; // skip CRLF and advance to next header
		}
		return (false);
	}
}
