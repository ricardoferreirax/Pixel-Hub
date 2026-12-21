package com.pixelhub.http;

import java.util.HashMap; // store http paths and their supported methods

// store registered http endpoints and determine which function must process 
// each incoming http request
public final class HttpRouter
{
	private static final HashMap<String, String[]>	routes; // each http path with its supported methods

	// init routing table once when class is loaded
	// each entry contains http path and an array of allowed methods
	static
	{
		routes = new HashMap<>(); // create a routing table shared by all requests
		routes.put("/api/health", new String[]{"GET", "HEAD"}); // allow GET and HEAD requests on health endpoint
	}

	private HttpRouter()
	{
	}

	// search for requested path and verify if method is allowed, execute function associated with 
	// requested endpoint or return corresponding error when request cannot be processed
	public static byte[] route(HttpRequest request)
	{
		String[]	methods;
		String		allowed;

		methods = routes.get(request.path); // search routing table using path extracted by parser
		if (methods == null) // no endpoint is registered under requested path
			return (HttpResponse.errorResponse(404)); // inform client that requested resource does not exist
		if (!isMethodAllowed(methods, request.method)) // requested method is not supported by this endpoint
		{
			allowed = String.join(", ", methods);
			return (HttpResponse.methodNotAllowed(allowed)); // return 405 and inform client which methods are accepted
		}
		switch (request.path) // select the function to execute according to requested path
		{
			case "/api/health": // client requested backend health endpoint
				return (health()); // execute health and return its complete response
			default:
				return (HttpResponse.errorResponse(500)); // report an internal routing configuration error
		}
	}

	// compare method received from client with each method registered for 
	// requested endpoint, stop searching as soon as an exact match is found
	private static boolean isMethodAllowed(String[] methods, String method)
	{
		int	i;

		i = 0; // first registered method
		while (i < methods.length)
		{
			if (methods[i].equals(method)) // compare registered method with method received from client
				return (true); // match was found and request can be processed
			i++;
		}
		return (false); // all registered methods were checked and none matched
	}

	// generate json response containing backend name, version and status
	// clients can use this endpoint to verify server is running and capable of receiving and processing requests
	private static byte[] health()
	{
		String	body;

		body = "{\"status\":\"ok\",\"service\":\"pixel-hub\",\"version\":\"0.1.0\"}"; // backend information
		System.out.println("[HTTP] >> Health endpoint requested.");
		return (HttpResponse.jsonResponse(200, body)); // build a complete 200 response
	}
}
