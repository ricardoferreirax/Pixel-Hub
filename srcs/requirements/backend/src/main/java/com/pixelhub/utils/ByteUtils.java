package com.pixelhub.utils;

// provide common operations on byte buffers
public final class ByteUtils
{
	private ByteUtils()
	{
	}

	// check if last four bytes contain two consecutive crlf sequences
	// return true when complete header section is available
	public static boolean headersComplete(byte[] buffer, int size)
	{
		if (size < 4)
			return (false);
		return (buffer[size - 4] == '\r' && buffer[size - 3] == '\n'
			&& buffer[size - 2] == '\r' && buffer[size - 1] == '\n');
	}

	// find first crlf sequence and return pos of carriage return
	// return -1 when line delimiter has not been found
	public static int findLineEnd(byte[] buffer, int size)
	{
		int i;

		i = 0;
		while (i < size - 1)
		{
			if (buffer[i] == '\r' && buffer[i + 1] == '\n')
				return (i);
			i++;
		}
		return (-1);
	}
}
