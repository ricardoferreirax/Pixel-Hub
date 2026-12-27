package com.pixelhub.http;

import com.pixelhub.database.Database;
import com.pixelhub.utils.Logger;
import java.util.HashMap;

// store registered http endpoints and determine which function must process
// each incoming http request
public final class HttpRouter
{
	private static final HashMap<String, String[]>	routes; // http paths and their supported methods
	private static final byte[]						HEALTH_RESPONSE; // reusable read only response for health endpoint

	// init routing table and static health response once when class is loaded
	static
	{
		routes = new HashMap<>();
		routes.put("/api/health", new String[]{"GET", "HEAD"});
		routes.put("/api/async", new String[]{"GET", "HEAD"});
		routes.put("/api/db/health", new String[]{"GET", "HEAD"});
		HEALTH_RESPONSE = HttpResponse.jsonResponse(200, "{\"status\":\"ok\",\"service\":\"pixel-hub\",\"version\":\"0.1.0\"}");
	}

	private HttpRouter()
	{
	}

	// determine whether requested endpoint requires asynchronous processing
	// forward expensive operations and blocking database queries to worker threads
	public static boolean isAsync(HttpRequest request)
	{
		if (!"GET".equals(request.method) && !"HEAD".equals(request.method))
			return (false);
		return ("/api/async".equals(request.path) || "/api/db/health".equals(request.path));
	}

	// search for requested path and verify if method is allowed
	// execute corresponding endpoint or return appropriate error
	// returned response bytes must not be modified by caller
	public static byte[] route(HttpRequest request)
	{
		String[]	methods;
		String		allowed;

		methods = routes.get(request.path);
		if (methods == null)
			return (HttpResponse.errorResponse(404));
		if (!isMethodAllowed(methods, request.method))
		{
			allowed = String.join(", ", methods);
			return (HttpResponse.methodNotAllowed(allowed));
		}
		switch (request.path)
		{
			case "/api/health":
				return (health());
			case "/api/async":
				return (async());
			case "/api/db/health":
				return (databaseHealth());
			default:
				return (HttpResponse.errorResponse(500));
		}
	}

	// compare received method with each method registered for requested endpoint
	// stop searching as soon as an exact match is found
	private static boolean isMethodAllowed(String[] methods, String method)
	{
		int i;

		i = 0;
		while (i < methods.length)
		{
			if (methods[i].equals(method))
				return (true);
			i++;
		}
		return (false);
	}

	// return previously generated backend status and version information
	// reuse response because endpoint content does not change between requests
	private static byte[] health()
	{
		if (Logger.DEBUG)
			System.out.println("[HTTP] >> Health endpoint requested.");
		return (HEALTH_RESPONSE);
	}

	// simulate an expensive operation to verify asynchronous task processing
	// this temporary endpoint must execute inside worker thread
	private static byte[] async()
	{
		String body;

		if (Logger.DEBUG)
			System.out.println("[HTTP] >> Async endpoint requested by " + Thread.currentThread().getName());
		try
		{
			Thread.sleep(3000);
		}
		catch (InterruptedException e)
		{
			Thread.currentThread().interrupt();
			return (HttpResponse.errorResponse(503));
		}
		body = "{\"status\":\"ok\",\"message\":\"Asynchronous task completed\"}";
		return (HttpResponse.jsonResponse(200, body));
	}

	// verify database availability by executing a sql query inside worker thread
	// return service unavailable when PostgreSQL cannot process the request
	private static byte[] databaseHealth()
	{
		String body;

		if (Logger.DEBUG)
			System.out.println("[DATABASE] >> Connection requested by " + Thread.currentThread().getName());
		if (!Database.checkConnection())
			return (HttpResponse.errorResponse(503));
		body = "{\"status\":\"ok\",\"database\":\"connected\"}";
		return (HttpResponse.jsonResponse(200, body));
	}
}
