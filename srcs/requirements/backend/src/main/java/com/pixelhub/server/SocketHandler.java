package com.pixelhub.server;

import com.pixelhub.http.HttpParser;
import com.pixelhub.http.HttpRequest;
import com.pixelhub.http.HttpResponse;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.SelectionKey;

public final class SocketHandler
{
	private SocketHandler()
	{
	}

	// append incoming http headers across multiple socket reads
	// return first pos after headers or -1 if incomplete
	private static int appendRequest(Client client, int size)
	{
		int	i;

		i = 0;
		while (i < size && client.requestSize < client.requestBuffer.length)
		{
			client.requestBuffer[client.requestSize] = client.recvBuffer[i];
			client.requestSize++; // update accumulated header size
			i++; // advance to next received byte
			if (HttpParser.headersComplete(client.requestBuffer, client.requestSize))
				return (i); // complete headers have been received -> return first pos after headers
		}
		return (-1); // complete headers have not been received yet
	}

	// copy incoming http body bytes into request body buffer and preserve previously 
	// received data across multiple read events
	private static void appendBody(Client client, int i, int size)
	{
		while (i < size && client.bodySize < client.request.contentLength)
		{
			client.request.body[client.bodySize] = client.recvBuffer[i];
			client.bodySize++; // update received body size
			i++; // advance through incoming socket data
		}
	}

	// parse http request line and headers, validate http version and allocate memory 
	// for expected request body
	private static int prepareRequest(Client client)
	{
		HttpRequest	request;
		int			status;

		request = HttpParser.parseRequestLine(client.requestBuffer, client.requestSize);
		if (request == null)
			return (400); // reject malformed http request lines
		client.request = request; // associate parsed request with client
		if (request.version.charAt(5) != '1')
			return (505); // reject unsupported http major versions
		if (!HttpParser.parseHeaders(request, client.requestBuffer, client.requestSize))
			return (400); // reject malformed http headers
		status = HttpParser.parseContentLength(request);
		if (status != 0)
			return (status); // propagate content length parsing errors
		request.body = new byte[request.contentLength]; // allocate validated body size
		System.out.println("[HTTP] >> Method: " + request.method);
		System.out.println("[HTTP] >> Path: " + request.path);
		System.out.println("[HTTP] >> Version: " + request.version);
		System.out.println("[HTTP] >> Content-Length: " + request.contentLength);
		return (0); // request successfully prepared
	}

	// process complete http request and generate corresponding response
	private static byte[] processRequest(HttpRequest request)
	{
		String	body;

		if (!request.path.equals("/api/health"))
			return (HttpResponse.errorResponse(404)); // requested endpoint is not health check -> requested resource doesnt exist
		if (!request.method.equals("GET") && !request.method.equals("HEAD"))
			return (HttpResponse.errorResponse(405)); // method isnt GET or HEAD -> reject request with method not allowed
		body = "{\"status\":\"ok\",\"service\":\"pixel-hub\",\"version\":\"0.1.0\"}"; // build json response for health check endpoint
		System.out.println("[HTTP] >> Health endpoint requested.");
		return (HttpResponse.jsonResponse(200, body)); // build http response with json content type and health check body
	}

	// store complete http response in client send buffer
	// enable socket write events and suspend further read operations
	private static void sendMessage(Client client, SelectionKey key, byte[] response)
	{
		int	i;

		client.sendBuffer = response; // store response
		client.pendingBytes = response.length; // register total bytes waiting to be sent
		if (client.request != null && "HEAD".equals(client.request.method))
		{
			i = 4;
			while (i < response.length && !HttpParser.headersComplete(response, i))
				i++; // locate end of response headers
			client.pendingBytes = i; // send only headers for HEAD requests
		}
		key.interestOps(SelectionKey.OP_WRITE); // monitor socket to write response and suspend read events until response is sent
	}

	// receive incoming socket data and append fragmented http requests
	// validate headers, receive complete body and prepare a response
	public static boolean readClient(Client client, SelectionKey key) throws IOException
	{
		int		bytesRead;
		int		status;
		int		i;
		byte[]	response;

		bytesRead = client.socket.read(ByteBuffer.wrap(client.recvBuffer)); // read incoming socket data into receive buffer
		if (bytesRead == -1)
		{
			if (client.requestSize == 0)
				return (false); // client disconnected without sending a request
			sendMessage(client, key, HttpResponse.errorResponse(400));
			return (true); // attempt to reply to an incomplete request
		}
		if (bytesRead == 0)
			return (true); // no incoming data is currently available
		i = 0;
		if (client.request == null)
		{
			i = appendRequest(client, bytesRead); // append incoming http headers
			if (i == -1)
			{
				if (client.requestSize == client.requestBuffer.length)
					sendMessage(client, key, HttpResponse.errorResponse(431)); // headers exceed buffer size -> reject with request header fields too large
				else
					System.out.println("[HTTP] >> Waiting for remaining headers.");
				return (true); // continue receiving fragmented http headers
			}
			status = prepareRequest(client); // parse and validate http request
			if (status != 0)
			{
				response = HttpResponse.errorResponse(status); // request is invalid -> build corresponding error response
				sendMessage(client, key, response);
				return (true);
			}
		}
		appendBody(client, i, bytesRead); // preserve body bytes received with or after headers
		if (client.bodySize < client.request.contentLength)
		{
			System.out.println("[HTTP] >> Waiting for remaining body.");
			return (true); // continue receiving fragmented http body
		}
		response = processRequest(client.request); // process complete http request
		sendMessage(client, key, response); // prepare response for socket writing
		return (true);
	}

	// send pending http response bytes through non blocking socket and preserve unsent 
	// bytes after a partial write and disconnect client once complete response has been transmitted
	public static boolean writeClient(Client client) throws IOException
	{
		int	bytesSent;
		int	i;

		if (client.pendingBytes == 0)
			return (false); // no outgoing data remains
		bytesSent = client.socket.write(ByteBuffer.wrap(client.sendBuffer, 0, client.pendingBytes));
		if (bytesSent == 0)
			return (true); // socket cannot currently accept more data
		System.out.println("[SERVER] >> Sent " + bytesSent + " bytes to " + client.address);
		client.pendingBytes -= bytesSent; // subtract successfully transmitted bytes
		i = 0;
		while (i < client.pendingBytes)
		{
			client.sendBuffer[i] = client.sendBuffer[i + bytesSent]; // copy unsent bytes to beginning of send buffer for next write event
			i++;
		}
		if (client.pendingBytes > 0)
			return (true); // there are still unsent bytes -> continue monitoring socket write events
		return (false); // disconnect after sending complete http response
	}
}
