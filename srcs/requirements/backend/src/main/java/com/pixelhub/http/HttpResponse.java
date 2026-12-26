package com.pixelhub.http;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;

// build http responses containing status line, headers and optional message body
public final class HttpResponse
{
	private static final HashMap<Integer, String>	responses; // associate status codes with reason phrases

	// init status code map once when class is initialized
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
		responses.put(408, "Request Timeout");
		responses.put(413, "Content Too Large");
		responses.put(414, "URI Too Long");
		responses.put(417, "Expectation Failed");
		responses.put(429, "Too Many Requests");
		responses.put(431, "Request Header Fields Too Large");

		// server error responses
		responses.put(500, "Internal Server Error");
		responses.put(501, "Not Implemented");
		responses.put(503, "Service Unavailable");
		responses.put(505, "HTTP Version Not Supported");
	}

	private HttpResponse()
	{
	}

	// assemble complete response containing status line, previously prepared headers
	// and optional message body, allocate exact nbr of bytes required for transmission
	private static byte[] assembleResponse(int status, String fields, byte[] body)
	{
		String	headers;
		byte[]	headerBytes;
		byte[]	response;
		int		bodyLength;

		bodyLength = 0;
		if (status != 204 && body != null)
			bodyLength = body.length;
		headers = "HTTP/1.1 " + status + " " + responses.get(status) + "\r\n";
		if (status != 204)
		{
			headers += fields;
			headers += "Content-Length: " + bodyLength + "\r\n";
		}
		headers += "Connection: close\r\n\r\n";
		headerBytes = headers.getBytes(StandardCharsets.US_ASCII);
		response = new byte[headerBytes.length + bodyLength];
		System.arraycopy(headerBytes, 0, response, 0, headerBytes.length);
		if (bodyLength > 0)
			System.arraycopy(body, 0, response, headerBytes.length, bodyLength);
		return (response);
	}

	// validate status code and prepare Content-Type header
	// reject values containing line breaks before assembling response
	public static byte[] buildResponse(int status, String contentType, byte[] body)
	{
		String fields;

		if (!responses.containsKey(status) || status == 405)
			return (errorResponse(500));
		fields = "";
		if (contentType != null)
		{
			if (contentType.contains("\r") || contentType.contains("\n"))
				return (errorResponse(500));
			fields = "Content-Type: " + contentType + "\r\n";
		}
		return (assembleResponse(status, fields, body));
	}

	// convert json string into UTF-8 bytes and build response using application/json content type
	public static byte[] jsonResponse(int status, String body)
	{
		byte[] data;

		if (body == null)
			return (errorResponse(500));
		data = body.getBytes(StandardCharsets.UTF_8);
		return (buildResponse(status, "application/json", data));
	}

	// get error associated with status code and build json string containing status and error message
	private static String errorBody(int status)
	{
		String reason;

		reason = responses.get(status);
		return ("{\"status\":" + status + ",\"error\":\"" + reason + "\"}");
	}

	// validate error status and generate complete json error response
	// use internal server error when requested status cannot be generated
	public static byte[] errorResponse(int status)
	{
		String body;

		if (status < 400 || !responses.containsKey(status) || status == 405)
			status = 500;
		body = errorBody(status);
		return (jsonResponse(status, body));
	}

	// build http 405 response when requested endpoint exists but does not support
	// method received from client and include Allow header
	public static byte[] methodNotAllowed(String allowed)
	{
		String	fields;
		byte[]	body;

		if (allowed == null || allowed.length() == 0)
			return (errorResponse(500));
		if (allowed.contains("\r") || allowed.contains("\n"))
			return (errorResponse(500));
		fields = "Content-Type: application/json\r\n";
		fields += "Allow: " + allowed + "\r\n";
		body = errorBody(405).getBytes(StandardCharsets.UTF_8);
		return (assembleResponse(405, fields, body));
	}
}
