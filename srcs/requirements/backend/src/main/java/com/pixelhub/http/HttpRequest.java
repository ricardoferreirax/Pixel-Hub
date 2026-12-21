package com.pixelhub.http;

import java.util.HashMap;

// represents a parsed http request and stores its components
public class HttpRequest
{
	public String							method;
	public String							path;
	public String							query;
	public String							version;
	public final HashMap<String, String>	headers;
	public int								contentLength;
	public byte[]							body;

	// initialize empty http request and allocate header map
	public HttpRequest()
	{
		this.method = null;
		this.path = null;
		this.query = null;
		this.version = null;
		this.headers = new HashMap<>();
		this.contentLength = 0;
		this.body = null;
	}
}
