package com.pixelhub.http;

import java.nio.charset.StandardCharsets;
import java.util.HashMap; // associate status codes with their corresponding reason

public final class HttpResponse
{
	private static final HashMap<Integer, String>	responses;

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

	// assemble a complete response containing status line, previously prepared 
	// headers and optional message body and allocate exact bytes required to store response
	private static byte[] assembleResponse(int status, String fields, byte[] body)
	{
		String	headers;
		byte[]	headerBytes;
		byte[]	response;
		int		i;

		headers = "HTTP/1.1 " + status + " " + responses.get(status) + "\r\n"; // build status line using status code and reason
		if (status == 204 || body == null)
			body = new byte[0]; // create an empty body when no content should be transmitted
		if (status != 204) // http 204 responses cannot contain a message body or Content-Length header
		{
			headers += fields; // append previously prepared headers such as Content-Type and Allow
			headers += "Content-Length: " + body.length + "\r\n"; // inform client how many body bytes will be transmitted
		}
		headers += "Connection: close\r\n"; // inform client that server will close connection after transmission
		headers += "\r\n"; // mark end of http headers
		headerBytes = headers.getBytes(StandardCharsets.US_ASCII); // convert headers into ascii bytes
		response = new byte[headerBytes.length + body.length]; // allocate enough memory to store both headers and body
		i = 0; // start copying at first header byte
		while (i < headerBytes.length)
		{
			response[i] = headerBytes[i]; // copy each header byte into response buffer
			i++;
		}
		i = 0; // restart to copy message body
		while (i < body.length)
		{
			response[headerBytes.length + i] = body[i]; // copy body bytes immediately after headers
			i++;
		}
		return (response); // return complete response ready for socket transmission
	}

	// validate status code and prepare Content-Type header
	public static byte[] buildResponse(int status, String contentType, byte[] body)
	{
		String	fields;

		if (!responses.containsKey(status) || status == 405)
			return (errorResponse(500)); // reject unknown status codes or 405 response without an Allow header
		fields = "";
		if (contentType != null)
		{
			if (contentType.contains("\r") || contentType.contains("\n"))
				return (errorResponse(500)); // reject cr or lf chars that could terminate current header
			fields = "Content-Type: " + contentType + "\r\n"; // inform client about format of response body
		}
		return (assembleResponse(status, fields, body)); // combine status line, headers and body into a single byte array
	}

	// convert json string into UTF-8 bytes and build response using application/json content type
	public static byte[] jsonResponse(int status, String body)
	{
		byte[]	data;

		data = body.getBytes(StandardCharsets.UTF_8); // encode json into bytes before calculating its content length
		return (buildResponse(status, "application/json", data)); // generate complete response containing json
	}

	// get error associated with status code and build json string containing both 
	// status and error message
	private static String errorBody(int status)
	{
		String	body;
		String	reason;

		reason = responses.get(status); // get error associated with status code
		body = "{\"status\":" + status + ",\"error\":\"" + reason + "\"}"; // build json error message
		return (body); // return json body without headers
	}

	// validate error status and generate complete json error response
	public static byte[] errorResponse(int status)
	{
		String	body;

		if (status < 400 || !responses.containsKey(status) || status == 405)
			status = 500; // fallback to internal server error when error response is unsupported
		body = errorBody(status); // generate json containing status code and error
		return (jsonResponse(status, body)); // build complete error response
	}

	// build http 405 response when requested endpoint exists but does not support
	// method received from client
	// include Allow header using methods registered in http router
	public static byte[] methodNotAllowed(String allowed)
	{
		String	fields;
		byte[]	body;

		if (allowed.contains("\r") || allowed.contains("\n"))
			return (errorResponse(500));
		fields = "Content-Type: application/json\r\n"; // inform client that error body contains json
		fields += "Allow: " + allowed + "\r\n"; // inform which methods are supported by this endpoint
		body = errorBody(405).getBytes(StandardCharsets.UTF_8); // convert method not allowed error message into UTF-8 bytes
		return (assembleResponse(405, fields, body)); // build complete response including Allow header
	}
}
