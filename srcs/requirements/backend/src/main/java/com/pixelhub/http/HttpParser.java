package com.pixelhub.http;

import com.pixelhub.utils.ByteUtils;
import com.pixelhub.utils.CharUtils;
import java.nio.charset.StandardCharsets;

// extract and validate http request line, header fields and body size
public final class HttpParser
{
	private static final int	MAX_BODY_SIZE = 1024 * 1024; // max body size of 1 MiB
	private static final int	MAX_TARGET_SIZE = 8192; // max request target size of 8 KiB
	private static final int	MAX_HEADERS = 100; // max nbr of header fields

	private HttpParser()
	{
	}

	// extract and validate http method, request target and protocol version
	// check target size before creating strings and separate optional query params
	private static int parseRequestLine(HttpRequest request, byte[] buffer, int lineEnd)
	{
		String	method;
		String	target;
		String	version;
		int		methodEnd;
		int		start;
		int		i;

		if (lineEnd <= 0 || !HttpValidator.isValidRequestLine(buffer, lineEnd))
			return (400);
		i = 0;
		while (i < lineEnd && buffer[i] != ' ')
			i++;
		if (i == 0 || i == lineEnd)
			return (400);
		methodEnd = i;
		start = i + 1;
		i = start;
		while (i < lineEnd && buffer[i] != ' ')
			i++;
		if (i == start || i == lineEnd)
			return (400);
		if (i - start > MAX_TARGET_SIZE)
			return (414);
		method = new String(buffer, 0, methodEnd, StandardCharsets.US_ASCII);
		target = new String(buffer, start, i - start, StandardCharsets.US_ASCII);
		version = new String(buffer, i + 1, lineEnd - i - 1, StandardCharsets.US_ASCII);
		if (!HttpValidator.isValidToken(method) || !HttpValidator.isValidPath(target)
			|| !HttpValidator.isValidVersion(version))
			return (400);
		request.method = method;
		request.version = version;
		i = 0;
		while (i < target.length() && target.charAt(i) != '?')
			i++;
		request.path = target.substring(0, i);
		if (i < target.length())
			request.query = target.substring(i + 1);
		return (0);
	}

	// extract header name and value using first colon as separator
	// normalize header name and store validated fields inside request map
	private static boolean parseHeader(HttpRequest request, String line)
	{
		String	name;
		String	value;
		int		i;
		int		end;

		i = 0;
		while (i < line.length() && line.charAt(i) != ':')
			i++;
		if (i == 0 || i == line.length())
			return (false);
		name = line.substring(0, i);
		if (!HttpValidator.isValidToken(name))
			return (false);
		name = CharUtils.toLower(name);
		i++;
		end = line.length();
		while (i < end && (line.charAt(i) == ' ' || line.charAt(i) == '\t'))
			i++;
		while (end > i && (line.charAt(end - 1) == ' ' || line.charAt(end - 1) == '\t'))
			end--;
		value = line.substring(i, end);
		if (request.headers.containsKey(name))
			return (false);
		if (name.equals("host") && !HttpValidator.isValidHost(value))
			return (false);
		request.headers.put(name, value);
		return (true);
	}

	// iterate through all http header lines following request line
	// validate field contents, configured field limit and required host header
	private static int parseHeaders(HttpRequest request, byte[] buffer, int i, int headerEnd)
	{
		int		start;
		int		c;
		int		count;
		String	line;

		count = 0;
		while (i < headerEnd)
		{
			start = i;
			while (i < headerEnd && buffer[i] != '\r')
			{
				c = buffer[i] & 0xFF;
				if ((c < 32 && c != '\t') || c == 127)
					return (400);
				i++;
			}
			if (i + 1 >= headerEnd || buffer[i + 1] != '\n')
				return (400);
			if (i == start)
			{
				if (i + 2 != headerEnd)
					return (400);
				if (!request.version.equals("HTTP/1.0") && !request.headers.containsKey("host"))
					return (400);
				return (0);
			}
			if (count >= MAX_HEADERS)
				return (431);
			line = new String(buffer, start, i - start, StandardCharsets.ISO_8859_1);
			if (!parseHeader(request, line))
				return (400);
			count++;
			i += 2;
		}
		return (400);
	}

	// validate content length and determine expected http body size
	// reject conflicting length information, unsupported encodings and oversized bodies
	private static int parseContentLength(HttpRequest request)
	{
		String	value;
		int		length;
		int		digit;
		int		i;

		value = request.headers.get("content-length");
		if (request.headers.containsKey("transfer-encoding"))
		{
			if (value != null)
				return (400);
			return (501);
		}
		if (request.headers.containsKey("expect"))
			return (417);
		if (value == null)
			return (0);
		if (value.length() == 0)
			return (400);
		i = 0;
		while (i < value.length())
		{
			if (!CharUtils.isDigit(value.charAt(i)))
				return (400);
			i++;
		}
		i = 0;
		length = 0;
		while (i < value.length())
		{
			digit = value.charAt(i) - '0';
			if (length > (MAX_BODY_SIZE - digit) / 10)
				return (413);
			length = length * 10 + digit;
			i++;
		}
		request.contentLength = length;
		return (0);
	}

	// parse complete request headers in protocol order and determine body size
	// return zero on success or corresponding http status on validation failure
	public static int parseRequest(HttpRequest request, byte[] buffer, int size)
	{
		int lineEnd;
		int status;

		lineEnd = ByteUtils.findLineEnd(buffer, size);
		status = parseRequestLine(request, buffer, lineEnd);
		if (status != 0)
			return (status);
		if (!request.version.equals("HTTP/1.0") && !request.version.equals("HTTP/1.1"))
			return (505);
		status = parseHeaders(request, buffer, lineEnd + 2, size);
		if (status != 0)
			return (status);
		return (parseContentLength(request));
	}
}
