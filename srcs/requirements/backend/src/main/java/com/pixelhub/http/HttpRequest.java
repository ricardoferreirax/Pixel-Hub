package com.pixelhub.http;

import java.util.HashMap;

// represents a parsed http request and stores its components
public class HttpRequest
{
	public String						 method; // http operation requested by client
	public String						 path; // requested resource without query params
	public String						 query; // optional query params after question mark
	public String						 version; // protocol version received from client
	public final HashMap<String, String> headers; // header names and values using lowercase names
	public int							 contentLength; // expected nbr of body bytes
	public byte[]						 body; // received request body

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
