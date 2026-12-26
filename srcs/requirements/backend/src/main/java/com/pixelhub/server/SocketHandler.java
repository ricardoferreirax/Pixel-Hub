package com.pixelhub.server;

import com.pixelhub.http.HttpParser;
import com.pixelhub.http.HttpRequest;
import com.pixelhub.http.HttpResponse;
import com.pixelhub.http.HttpRouter;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.SelectionKey;

// handle socket communication between server and connected clients
// receive fragmented requests, forward complete requests to router and send
// generated responses through corresponding client socket
public final class SocketHandler
{
	private SocketHandler()
	{
	}

	// append incoming header bytes to persistent request buffer and preserve
	// previously received bytes, return first pos after headers
	private static int appendRequest(Client client, int size)
	{
		int i;

		i = 0; // first byte received from socket
		while (i < size && client.requestSize < client.requestBuffer.length)
		{
			client.requestBuffer[client.requestSize] = client.recvBuffer[i]; // append current byte into request buffer
			client.requestSize++; // update total number of appended header bytes
			i++; // next byte
			if (HttpParser.headersComplete(client.requestBuffer, client.requestSize)) // check if last four bytes contain \r\n\r\n
				return (i); // return first pos where body may begin
		}
		return (-1); // complete headers have not been received
	}

	// copy incoming body bytes from receive buffer into request body and
	// preserve previously received bytes
	private static void appendBody(Client client, int i, int size)
	{
		while (i < size && client.bodySize < client.request.contentLength) // process available bytes without exceeding body size
		{
			client.request.body[client.bodySize] = client.recvBuffer[i]; // append current byte into request body
			client.bodySize++; // update total number of body bytes
			i++; // next byte
		}
	}

	// parse request line and headers before processing message body
	// and validate version and Content-Length
	private static int prepareRequest(Client client)
	{
		HttpRequest	request;
		int			status;

		status = HttpParser.validateRequestLine(client.requestBuffer, client.requestSize); // validate raw request line and target size
		if (status != 0)
			return (status); // propagate corresponding request line error
		request = HttpParser.parseRequestLine(client.requestBuffer, client.requestSize); // extract method, path, query and version from request line
		if (request == null)
			return (400); // reject malformed request with bad request
		client.request = request; // associate parsed request with connected client
		client.headRequest = "HEAD".equals(request.method); // preserve request method independently from request ownership
		if (!request.version.equals("HTTP/1.0") && !request.version.equals("HTTP/1.1"))
			return (505); // reject unsupported http versions
		status = HttpParser.parseHeaders(request, client.requestBuffer, client.requestSize); // extract and validate individual header fields
		if (status != 0)
			return (status); // reject malformed headers or exceeded header limits
		status = HttpParser.parseContentLength(request); // validate content length and determine expected body size
		if (status != 0)
			return (status); // propagate corresponding error status
		request.body = new byte[request.contentLength]; // allocate validated request body
		System.out.println("[HTTP] >> Method: " + request.method);
		System.out.println("[HTTP] >> Path: " + request.path);
		System.out.println("[HTTP] >> Version: " + request.version);
		System.out.println("[HTTP] >> Content-Length: " + request.contentLength);
		return (0); // request line and headers were successfully processed
	}

	// store generated response inside client send buffer, initialize response timestamp and
	// enable socket write events
	// this function must only be called by the network event loop
	static void sendMessage(Client client, SelectionKey key, byte[] response)
	{
		int i;

		client.processing = false; // client is no longer waiting for asynchronous processing
		client.processingStartedAt = 0; // reset asynchronous processing timestamp
		client.sendBuffer = response; // store complete response
		client.pendingBytes = response.length; // register total bytes waiting to be sent
		client.sendOffset = 0; // start transmission at first byte of response
		client.responseStartedAt = System.nanoTime(); // start response transmission timeout
		if (client.headRequest) // HEAD requests must only receive response headers, not a message body
		{
			i = 4; // bytes required to detect end of headers (\r\n\r\n)
			while (i < response.length && !HttpParser.headersComplete(response, i))
				i++; // search until end of response headers
			client.pendingBytes = i; // restrict socket transmission to headers
		}
		key.interestOps(SelectionKey.OP_WRITE); // suspend reads and monitor write events
	}

	// prepare http timeout response and wait for socket write readiness
	// before sending response to client
	static void sendTimeout(Client client, SelectionKey key)
	{
		byte[] response;

		response = HttpResponse.errorResponse(408); // generate timeout response
		sendMessage(client, key, response);
	}

	// receive incoming data and append fragmented requests
	// update connection activity, validate headers and wait until all expected
	// body bytes have arrived before forwarding complete request to router
	public static boolean readClient(Server server, Client client, SelectionKey key) throws IOException
	{
		int		bytesRead;
		int		status;
		int		i;
		byte[]	response;

		bytesRead = client.socket.read(ByteBuffer.wrap(client.recvBuffer)); // read incoming socket data into receive buffer
		if (bytesRead == -1) // client has closed its sending side connection
		{
			if (client.requestSize == 0)
				return (false); // no request bytes were received -> inform server that connection can be closed
			if (client.request != null)
				client.request.body = null; // release incomplete request body
			sendMessage(client, key, HttpResponse.errorResponse(400)); // prepare error for an incomplete request
			return (true); // keep socket available to attempt sending error response
		}
		if (bytesRead == 0)
			return (true); // has no available data -> continue monitoring incoming socket events
		client.updateActivity(); // update timestamp only when bytes are received
		if (client.requestSize == 0)
			client.requestStartedAt = client.lastActivity; // first bytes of request have arrived -> start request timeout
		i = 0; // start processing at first byte received from socket
		if (client.request == null) // request headers have not been completely parsed yet
		{
			i = appendRequest(client, bytesRead); // append incoming header bytes and find beginning of body
			if (i == -1) // header terminator has not been found
			{
				if (client.requestSize == client.requestBuffer.length)
					sendMessage(client, key, HttpResponse.errorResponse(431)); // reject headers exceeding buffer capacity
				else
					System.out.println("[HTTP] >> Waiting for remaining headers.");
				return (true); // wait for additional socket data
			}
			status = prepareRequest(client); // parse appended request line and headers, validate version and content length
			if (status != 0)
			{
				response = HttpResponse.errorResponse(status); // generate error response
				sendMessage(client, key, response); // store error and enable socket write events
				return (true); // keep connection open until response is sent
			}
		}
		appendBody(client, i, bytesRead); // append body bytes received, together with or after headers
		if (client.bodySize < client.request.contentLength)
		{
			System.out.println("[HTTP] >> Waiting for remaining body.");
			return (true); // continue monitoring read events until complete body has arrived
		}
		if (HttpRouter.isAsync(client.request)) // forward expensive operations to worker threads instead of blocking event loop
		{
			if (!server.submitTask(client, key))
			{
				client.request = null; // release request when task cannot be accepted
				sendMessage(client, key, HttpResponse.errorResponse(503)); // server is temporarily overloaded
			}
			return (true); // keep connection open while waiting for asynchronous response
		}
		response = HttpRouter.route(client.request); // find requested endpoint and generate corresponding response
		client.request.body = null; // request processing is complete and body is no longer required
		sendMessage(client, key, response);
		return (true); // keep connection open until complete response is sent
	}

	// send pending response bytes through client socket, update connection
	// activity and preserve unsent bytes when socket accepts only part of response
	public static boolean writeClient(Client client) throws IOException
	{
		int bytesSent;

		if (client.pendingBytes == 0)
			return (false); // there are no response bytes remaining -> connection can be closed
		bytesSent = client.socket.write(ByteBuffer.wrap(client.sendBuffer, client.sendOffset, client.pendingBytes)); // send only remaining response bytes
		if (bytesSent == 0)
			return (true); // socket cannot accept more bytes -> continue monitoring write events
		client.updateActivity(); // update timestamp only when bytes are sent
		System.out.println("[SERVER] >> Sent " + bytesSent + " bytes to " + client.address);
		client.pendingBytes -= bytesSent; // subtract sent bytes from total bytes waiting to be sent
		client.sendOffset += bytesSent; // advance to first unsent byte without copying remaining bytes
		if (client.pendingBytes > 0)
			return (true); // part of response still needs to be sent -> continue monitoring socket write events
		return (false); // complete response sent and connection can now be closed
	}
}
