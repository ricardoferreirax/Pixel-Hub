package com.pixelhub.server;

import com.pixelhub.http.HttpParser;
import com.pixelhub.http.HttpRequest;
import com.pixelhub.http.HttpResponse;
import com.pixelhub.http.HttpRouter; // forward complete requests to registered endpoints
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.SelectionKey; // control which socket events are monitored by selector

// handle non blocking socket communication between server and connected clients
// receive fragmented requests, forward complete requests to router and transmit generated 
// responses through corresponding client socket
public final class SocketHandler
{
	private SocketHandler()
	{
	}

	// append incoming header bytes to persistent request buffer and preserve previously 
	// received bytes, return first pos after headers
	private static int appendRequest(Client client, int size)
	{
		int	i;

		i = 0; // first byte received from socket
		while (i < size && client.requestSize < client.requestBuffer.length) // prevent reading or writing beyond buffer limits
		{
			client.requestBuffer[client.requestSize] = client.recvBuffer[i]; // copy current byte into request buffer
			client.requestSize++; // update total number of accumulated header bytes
			i++; // next byte
			if (HttpParser.headersComplete(client.requestBuffer, client.requestSize)) // check if last four bytes contain \r\n\r\n
				return (i); // return first pos where body may begin
		}
		return (-1); // complete headers have not been received
	}

	// copy incoming body bytes from receive buffer into request body and preserve previously 
	// received bytes
	private static void appendBody(Client client, int i, int size)
	{
		while (i < size && client.bodySize < client.request.contentLength) // process available bytes without exceeding body size
		{
			client.request.body[client.bodySize] = client.recvBuffer[i]; // copy byte into request body
			client.bodySize++; // update total number of body bytes
			i++; // next byte
		}
	}

	// parse request line and headers before processing message body and validate version and Content-Length
	private static int prepareRequest(Client client)
	{
		HttpRequest	request;
		int			status;

		request = HttpParser.parseRequestLine(client.requestBuffer, client.requestSize); // extract method, path, query and version
		if (request == null)
			return (400); // reject malformed request with Bad Request
		client.request = request; // associate parsed request with connected client
		if (request.version.charAt(5) != '1') // verify validated version uses major version 1
			return (505); // reject unsupported major versions
		if (!HttpParser.parseHeaders(request, client.requestBuffer, client.requestSize)) // extract and validate individual header fields
			return (400); // reject malformed headers
		status = HttpParser.parseContentLength(request); // validate Content-Length and determine expected body size
		if (status != 0)
			return (status); // propagate corresponding error status
		request.body = new byte[request.contentLength]; // allocate enough memory to store validated body
		System.out.println("[HTTP] >> Method: " + request.method);
		System.out.println("[HTTP] >> Path: " + request.path);
		System.out.println("[HTTP] >> Version: " + request.version);
		System.out.println("[HTTP] >> Content-Length: " + request.contentLength);
		return (0); // request line and headers were successfully processed
	}

	// store generated response inside client send buffer
	// cetermine how many bytes must be transmitted and enable socket write events
	private static void sendMessage(Client client, SelectionKey key, byte[] response)
	{
		int	i;

		client.sendBuffer = response; // store complete response
		client.pendingBytes = response.length; // register total bytes waiting to be transmitted
		if (client.request != null && "HEAD".equals(client.request.method)) // HEAD requests must only receive response headers
		{
			i = 4; // min bytes required to detect \r\n\r\n sequence
			while (i < response.length && !HttpParser.headersComplete(response, i)) // search for end of response headers
				i++; // advance until header terminator is found
			client.pendingBytes = i; // restrict socket transmission to headers
		}
		key.interestOps(SelectionKey.OP_WRITE); // suspend read events and monitor when socket can transmit data
	}

	// receive incoming data and append fragmented requests
	// validate headers before receiving body and wait until all expected bytes have arrived 
	// before forwarding complete request to router
	public static boolean readClient(Client client, SelectionKey key) throws IOException
	{
		int		bytesRead;
		int		status;
		int		i;
		byte[]	response;

		bytesRead = client.socket.read(ByteBuffer.wrap(client.recvBuffer)); // read available bytes into receive buffer
		if (bytesRead == -1) // client has closed its sending side connection
		{
			if (client.requestSize == 0)
				return (false); // no request bytes were received ->inform server that connection can be closed
			sendMessage(client, key, HttpResponse.errorResponse(400)); // prepare error for an incomplete request
			return (true); // keep socket available to attempt sending error response
		}
		if (bytesRead == 0)
			return (true); // has no available data ->continue monitoring incoming socket events
		i = 0; // start processing at beginning of received data
		if (client.request == null) // request headers have not been completely parsed yet
		{
			i = appendRequest(client, bytesRead); // append incoming headers and locate beginning of body
			if (i == -1) // header terminator has not been found
			{
				if (client.requestSize == client.requestBuffer.length)
					sendMessage(client, key, HttpResponse.errorResponse(431)); // reject headers exceeding buffer capacity
				else
					System.out.println("[HTTP] >> Waiting for remaining headers.");
				return (true); // wait for additional socket data
			}
			status = prepareRequest(client); // parse appended request line and headers
			if (status != 0)
			{
				response = HttpResponse.errorResponse(status); // generate error response
				sendMessage(client, key, response); // store error response and enable socket write events
				return (true); // keep connection open until error response is transmitted
			}
		}
		appendBody(client, i, bytesRead); // copy body bytes received together with or after headers
		if (client.bodySize < client.request.contentLength)
		{
			System.out.println("[HTTP] >> Waiting for remaining body.");
			return (true); // continue monitoring read events until complete body has arrived
		}
		response = HttpRouter.route(client.request); // find requested endpoint and execute its corresponding function
		sendMessage(client, key, response); // prepare response for socket transmission
		return (true); // keep connection open until complete HTTP response is sent
	}

	// send pending response bytes through client socket and preserve unsent bytes when
	// socket accepts only part of response
	public static boolean writeClient(Client client) throws IOException
	{
		int	bytesSent;
		int	i;

		if (client.pendingBytes == 0)
			return (false); // there are no response bytes remaining ->connection can be closed
		bytesSent = client.socket.write(ByteBuffer.wrap(client.sendBuffer, 0, client.pendingBytes)); // send only remaining response bytes
		if (bytesSent == 0)
			return (true); // socket cannot accept outgoing data -> wait for next write event
		System.out.println("[SERVER] >> Sent " + bytesSent + " bytes to " + client.address);
		client.pendingBytes -= bytesSent; // subtract bytes successfully from total bytes waiting to be sent
		i = 0; // start moving unsent bytes to beginning of send buffer
		while (i < client.pendingBytes)
		{
			client.sendBuffer[i] = client.sendBuffer[i + bytesSent]; // copy sent bytes to send buffer
			i++;
		}
		if (client.pendingBytes > 0)
			return (true); // part of response still needs to be sent -> continue monitoring socket write events
		return (false); // complete response sent and connection can now be closed
	}
}
