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

	// append received bytes to persistent request buffer and preserve incoming data
	// across multiple socket read events until complete http headers become available
	private static void appendRequest(Client client, int size)
	{
		int	i;

		i = 0;
		while (i < size && client.requestSize < client.requestBuffer.length)
		{
			client.requestBuffer[client.requestSize] = client.recvBuffer[i];
			client.requestSize++; // update total accumulated bytes
			i++;
		}
	}

	// convert http response into bytes and prepare client send buffer
	// for non-blocking socket write operations
	private static void sendMessage(Client client, SelectionKey key, String message) throws IOException
	{
		byte[]	data;
		int		i;

		data = message.getBytes(StandardCharsets.UTF_8); // convert response into UTF-8 bytes
		if (data.length > client.sendBuffer.length)
			throw new IOException("Response exceeds send buffer capacity");
		i = 0;
		while (i < data.length)
		{
			client.sendBuffer[i] = data[i]; // copy response bytes into send buffer
			i++;
		}
		client.pendingBytes = data.length; // store bytes waiting to be sent
		key.interestOps(SelectionKey.OP_WRITE); // suspend reading and enable writing
	}

	// parse http request line and headers before processing incoming requests
	// reject malformed requests and unsupported http versions
	private static String processRequest(Client client, int headerEnd)
	{
		HttpRequest	request;

		request = HttpParser.parseRequestLine(client.requestBuffer, headerEnd);
		if (request == null)
		{
			System.out.println("[HTTP] >> Invalid request line.");
			return (HttpResponse.buildResponse(400)); // bad request
		}
		if (request.version.charAt(5) != '1')
			return (HttpResponse.buildResponse(505)); // unsupported major version
		if (!HttpParser.parseHeaders(request, client.requestBuffer, headerEnd))
		{
			System.out.println("[HTTP] >> Invalid request headers.");
			return (HttpResponse.buildResponse(400)); // bad request
		}
		System.out.println("[HTTP] >> Request parsed successfully.");
		System.out.println("[HTTP] >> Method: " + request.method);
		System.out.println("[HTTP] >> Path: " + request.path);
		if (request.query != null)
			System.out.println("[HTTP] >> Query: " + request.query); // optional query params
		System.out.println("[HTTP] >> Version: " + request.version);
		System.out.println("[HTTP] >> Total headers: " + request.headers.size());
		if (request.headers.containsKey("host"))
			System.out.println("[HTTP] >> Host: " + request.headers.get("host"));
		if (request.headers.containsKey("content-type"))
			System.out.println("[HTTP] >> Content-Type: " + request.headers.get("content-type"));
		if (request.headers.containsKey("connection"))
			System.out.println("[HTTP] >> Connection: " + request.headers.get("connection"));
		if (request.headers.containsKey("accept"))
			System.out.println("[HTTP] >> Accept: " + request.headers.get("accept"));
		return (HttpResponse.buildResponse(501)); // temporary response
	}

	// receive incoming socket data and accumulate fragmented http requests
	// until the complete header section becomes available
	public static boolean readClient(Client client, SelectionKey key) throws IOException
	{
		int		bytesRead;
		int		headerEnd;
		String	response;

		bytesRead = client.socket.read(ByteBuffer.wrap(client.recvBuffer));
		if (bytesRead == -1)
			return (false); // client closed connection
		if (bytesRead == 0)
			return (true); // no incoming data available
		System.out.println("[SERVER] >> Received " + bytesRead + " bytes from " + client.address);
		appendRequest(client, bytesRead); // accumulate received bytes
		headerEnd = HttpParser.findHeaderEnd(client.requestBuffer, client.requestSize);
		if (headerEnd == -1) // incomplete or oversized headers
		{
			if (client.requestSize == client.requestBuffer.length) // reject requests exceeding buffer capacity
			{
				response = HttpResponse.buildResponse(431); // request header fields too large
				sendMessage(client, key, response);
			}
			else
				System.out.println("[HTTP] >> Waiting for remaining headers.");
			return (true);
		}
		response = processRequest(client, headerEnd); // validate request line and headers
		sendMessage(client, key, response); // prepare response for socket writing
		return (true); // continue monitoring write events
	}

	// send pending response bytes through client socket and preserve unsent
	// bytes after partial writes until complete response is sent
	public static boolean writeClient(Client client) throws IOException
	{
		int	bytesSent;
		int	i;

		bytesSent = client.socket.write(ByteBuffer.wrap(client.sendBuffer, 0, client.pendingBytes));
		if (bytesSent == 0)
			return (true); // socket cannot currently accept more data
		System.out.println("[SERVER] >> Sent " + bytesSent + " bytes to " + client.address);
		client.pendingBytes -= bytesSent; // subtract successfully sent bytes
		i = 0;
		while (i < client.pendingBytes)
		{
			client.sendBuffer[i] = client.sendBuffer[i + bytesSent]; // add remaining bytes to beginning of send buffer
			i++;
		}
		if (client.pendingBytes > 0)
			return (true); // continue monitoring write events
		return (false); // close connection after sending complete response
	}
}
