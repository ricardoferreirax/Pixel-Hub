package com.pixelhub.http;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;

public final class HttpResponse
{
	private static final HashMap<Integer, String>	responses;

	// init a static map of http status codes and their corresponding reason, once 
	static
	{
		responses = new HashMap<>();

		// successful responses
		responses.put(200, "OK");
		responses.put(201, "Created");
		responses.put(204, "No Content");

		// client error responses
		responses.put(400, "Bad Request");
		responses.put(401, "Unauthorized");
		responses.put(403, "Forbidden");
		responses.put(404, "Not Found");
		responses.put(405, "Method Not Allowed");
		responses.put(413, "Content Too Large");
		responses.put(414, "URI Too Long");
		responses.put(417, "Expectation Failed");
		responses.put(431, "Request Header Fields Too Large");

		// server error responses
		responses.put(500, "Internal Server Error");
		responses.put(501, "Not Implemented");
		responses.put(505, "HTTP Version Not Supported");
	}

	private HttpResponse()
	{
	}

	// build complete http response containing status line, response headers and message body
	public static byte[] buildResponse(int status, String contentType, byte[] body)
	{
		String	headers;
		byte[]	headerBytes;
		byte[]	response;
		int		i;

		if (!responses.containsKey(status))
			return (errorResponse(500)); // fallback to internal server error
		headers = "HTTP/1.1 " + status + " " + responses.get(status) + "\r\n";
		if (status == 204 || body == null)
			body = new byte[0]; // no body is provided or status code is 204 -> send empty body
		if (status != 204)
		{
			if (contentType != null)
			{
				if (contentType.contains("\r") || contentType.contains("\n"))
					return (errorResponse(500)); // content type contains cr or lf -> reject header
				headers += "Content-Type: " + contentType + "\r\n"; // if content type is provided -> include content type header
			}
			headers += "Content-Length: " + body.length + "\r\n"; // if body is present -> include content length header
		}
		if (status == 405)
			headers += "Allow: GET, HEAD\r\n"; // methods supported
		headers += "Connection: close\r\n"; // close connection after sending complete response
		headers += "\r\n"; // mark end of http headers
		headerBytes = headers.getBytes(StandardCharsets.US_ASCII); // convert headers into bytes
		response = new byte[headerBytes.length + body.length]; // allocate exact response size
		i = 0;
		while (i < headerBytes.length)
		{
			response[i] = headerBytes[i]; // copy http headers into response
			i++;
		}
		i = 0;
		while (i < body.length)
		{
			response[headerBytes.length + i] = body[i]; // append body after headers
			i++;
		}
		return (response);
	}

	// convert json string into UTF-8 bytes and build http response using corresponding json content type
	public static byte[] jsonResponse(int status, String body)
	{
		byte[]	data;

		data = body.getBytes(StandardCharsets.UTF_8); // encode json into bytes
		return (buildResponse(status, "application/json", data)); // build http response with json content type
	}

	// build json error response containing http status code and its corresponding error
	public static byte[] errorResponse(int status)
	{
		String	body;
		String	reason;

		if (status < 400 || !responses.containsKey(status))
			status = 500; // status code is valid or server error -> fallback to internal server error
		reason = responses.get(status); // get error
		body = "{\"status\":" + status + ",\"error\":\"" + reason + "\"}"; // build json error response
		return (jsonResponse(status, body));
	}
}
