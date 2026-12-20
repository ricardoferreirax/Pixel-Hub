package com.pixelhub.http;

// http responses returned by server
public final class HttpResponse
{
	private HttpResponse()
	{
	}

	// return a temp http response
	public static String notImplemented()
	{
		String	response;

		response = "HTTP/1.1 501 Not Implemented\r\n";
		response += "Content-Length: 0\r\n";
		response += "Connection: close\r\n";
		response += "\r\n";
		return (response);
	}

	// reject requests whose header section exceeds max nb of bytes of request buffer
	public static String headerTooLarge()
	{
		String	response;

		response = "HTTP/1.1 431 Request Header Fields Too Large\r\n";
		response += "Content-Length: 0\r\n";
		response += "Connection: close\r\n";
		response += "\r\n";
		return (response);
	}
}
