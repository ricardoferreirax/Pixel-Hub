package com.pixelhub.server;

import com.pixelhub.http.HttpParser;
import com.pixelhub.http.HttpRequest;
import com.pixelhub.http.HttpResponse;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.SelectionKey;
import java.nio.charset.StandardCharsets;

public final class SocketHandler
{
	private SocketHandler()
	{
	}

	// append incoming bytes to request buffer until CRLF CRLF is found
	// return number of consumed bytes or -1 if headers are incomplete
	private static int appendRequest(Client client, int size)
	{
		int	i;

		i = 0;
		while (i < size && client.requestSize < client.requestBuffer.length)
		{
			client.requestBuffer[client.requestSize] = client.recvBuffer[i];
			client.requestSize++; // update accumulated header bytes
			i++; // advance to next received byte
			if (HttpParser.headersComplete(client.requestBuffer, client.requestSize))
				return (i); // return beginning of body inside recvBuffer
		}
		return (-1);
	}

	// append incoming body bytes until declared content length is reached
	// preserve body data across multiple socket read events
	private static void appendBody(Client client, int i, int size)
	{
		while (i < size && client.bodySize < client.request.contentLength)
		{
			client.request.body[client.bodySize] = client.recvBuffer[i];
			client.bodySize++; // update accumulated body bytes
			i++; // advance to next received byte
		}
	}

	// parse request line, validate headers and determine expected body size
	// allocate body memory only after successful validation
	private static int prepareRequest(Client client)
	{
		HttpRequest	request;
		int			status;

		request = HttpParser.parseRequestLine(client.requestBuffer, client.requestSize);
		if (request == null)
			return (400); // malformed request line
		if (request.version.charAt(5) != '1')
			return (505); // unsupported http major version
		if (!HttpParser.parseHeaders(request, client.requestBuffer, client.requestSize))
			return (400); // invalid request headers
		status = HttpParser.parseContentLength(request);
		if (status != 0)
			return (status); // invalid content length or unsupported encoding
		request.body = new byte[request.contentLength]; // allocate required body memory
		client.request = request; // preserve parsed request across read events
		System.out.println("[HTTP] >> Headers parsed successfully.");
		System.out.println("[HTTP] >> Expected body size: " + request.contentLength + " bytes.");
		return (0);
	}

	// process complete http request after receiving all expected body bytes
	// return temporary response until http routing is implemented
	private static String processRequest(HttpRequest request)
	{
		System.out.println("[HTTP] >> Method: " + request.method);
		System.out.println("[HTTP] >> Path: " + request.path);
		System.out.println("[HTTP] >> Version: " + request.version);
		System.out.println("[HTTP] >> Total headers: " + request.headers.size());
		if (request.headers.containsKey("host"))
			System.out.println("[HTTP] >> Host: " + request.headers.get("host"));
		if (request.headers.containsKey("content-type"))
			System.out.println("[HTTP] >> Content-Type: " + request.headers.get("content-type"));
		System.out.println("[HTTP] >> Body size: " + request.body.length + " bytes.");
		return (HttpResponse.buildResponse(501)); // temporary response
	}

	// convert http response into bytes and prepare client send buffer
	// for non-blocking socket write operations
	private static void sendMessage(Client client, SelectionKey key, String message) throws IOException
	{
		byte[]	data;
		int		i;

		data = message.getBytes(StandardCharsets.UTF_8); // convert response into bytes
		if (data.length > client.sendBuffer.length)
			throw new IOException("Response exceeds send buffer capacity");
		i = 0;
		while (i < data.length)
		{
			client.sendBuffer[i] = data[i]; // copy response into send buffer
			i++;
		}
		client.pendingBytes = data.length; // store bytes waiting to be sent
		key.interestOps(SelectionKey.OP_WRITE); // enable socket writing
	}

	// receive fragmented http requests and separate headers from body
	// process request only after receiving all expected bytes
	public static boolean readClient(Client client, SelectionKey key) throws IOException
	{
		int		bytesRead;
		int		status;
		int		i;
		String	response;

		bytesRead = client.socket.read(ByteBuffer.wrap(client.recvBuffer)); // read incoming bytes into receive buffer
		if (bytesRead == -1)
		{
			if (client.requestSize == 0)
				return (false); // connection closed without request
			sendMessage(client, key, HttpResponse.buildResponse(400)); // send bad request response for incomplete request
			return (true); // incomplete request before end of stream
		}
		if (bytesRead == 0)
			return (true); // no incoming data available
		System.out.println("[SERVER] >> Received " + bytesRead + " bytes from " + client.address);
		i = 0;
		if (client.request == null) // headers have not been parsed yet
		{
			i = appendRequest(client, bytesRead);
			if (i == -1)
			{
				if (client.requestSize == client.requestBuffer.length)
					sendMessage(client, key, HttpResponse.buildResponse(431)); // request headers exceed buffer capacity
				else
					System.out.println("[HTTP] >> Waiting for remaining headers.");
				return (true);
			}
			status = prepareRequest(client); // validate headers and allocate body
			if (status != 0)
			{
				sendMessage(client, key, HttpResponse.buildResponse(status)); // send error response for invalid headers
				return (true);
			}
		}
		appendBody(client, i, bytesRead); // accumulate available body bytes
		if (client.bodySize < client.request.contentLength) // if body is incomplete, wait for remaining bytes
		{
			System.out.println("[HTTP] >> Waiting for remaining body: " + client.bodySize + "/" + client.request.contentLength);
			return (true);
		}
		response = processRequest(client.request); // process complete request
		sendMessage(client, key, response); // prepare outgoing response
		return (true); // continue monitoring write events until response is fully sent
	}

	// send pending response bytes through client socket and preserve
	// remaining bytes when a partial write occurs
	public static boolean writeClient(Client client) throws IOException
	{
		int	bytesSent;
		int	i;

		bytesSent = client.socket.write(ByteBuffer.wrap(client.sendBuffer, 0, client.pendingBytes)); // send pending bytes through socket
		if (bytesSent == 0)
			return (true); // socket cannot currently accept more data
		System.out.println("[SERVER] >> Sent " + bytesSent + " bytes to " + client.address);
		client.pendingBytes -= bytesSent; // subtract successfully sent bytes
		i = 0;
		while (i < client.pendingBytes)
		{
			client.sendBuffer[i] = client.sendBuffer[i + bytesSent]; // preserve remaining bytes for next write event
			i++;
		}
		if (client.pendingBytes > 0)
			return (true); // if there are remaining bytes ->continue monitoring write events
		return (false); // close connection after sending complete response
	}
}
