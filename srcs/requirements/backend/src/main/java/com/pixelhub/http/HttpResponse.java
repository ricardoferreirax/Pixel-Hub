package com.pixelhub.http;

import java.util.HashMap;

// builds http responses using status codes and reason
public final class HttpResponse
{
	private static final HashMap<Integer, String> responses;

	// init http status codes and reason once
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
		responses.put(431, "Request Header Fields Too Large");

		// server error responses
		responses.put(500, "Internal Server Error");
		responses.put(501, "Not Implemented");
		responses.put(505, "HTTP Version Not Supported");
	}

	private HttpResponse()
	{
	}

	// build http response containing a status line and headers
	// get corresponding reason from status map and close connection after sending response
	public static String buildResponse(int status)
	{
		String	response;
		String	reason;

		reason = responses.get(status); // get reason
		if (reason == null) // fallback to 500 when status is unknown
		{
			status = 500;
			reason = responses.get(status);
		}
		response = "HTTP/1.1 " + status + " " + reason + "\r\n"; // build http status line
		if (status != 204)
			response += "Content-Length: 0\r\n"; // current responses contain no message body
		response += "Connection: close\r\n"; // close connection after sending response
		response += "\r\n"; // mark end of http header section
		return (response);
	}
}
