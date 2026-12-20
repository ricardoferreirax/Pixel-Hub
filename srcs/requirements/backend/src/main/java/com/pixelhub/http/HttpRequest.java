package com.pixelhub.http;

// stores components extracted from an http request line
public class HttpRequest
{
	public String	method;
	public String	path;
	public String	query;
	public String	version;

	public HttpRequest()
	{
		this.method = null;
		this.path = null;
		this.query = null;
		this.version = null;
	}
}
