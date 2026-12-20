package com.pixelhub.http;

// GET /api/health HTTP/1.1
// Host: localhost
// Connection: close

// manual parsing operations for incoming http requests
public final class HttpParser
{
	private HttpParser()
	{
	}

	// search for \r\n\r\n sequence marking end of http header section
	// return nbr of bytes occupied by complete headers including final delimiter
	public static int findHeaderEnd(byte[] buffer, int size)
	{
		int	i;

		i = 0;
		if (size < 4)
			return (-1); // at least 4 bytes are required to delimiter
		while (i <= size - 4)
		{
			if (buffer[i] == '\r' && buffer[i + 1] == '\n' && buffer[i + 2] == '\r' && buffer[i + 3] == '\n')
				return (i + 4); // return pos immediately after header delimiter
			i++;
		}
		return (-1); // complete http headers have not been received yet
	}
}
