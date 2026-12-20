package com.pixelhub.server;

import com.pixelhub.http.HttpParser;
import com.pixelhub.http.HttpRequest;
import com.pixelhub.http.HttpResponse;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.SelectionKey;
import java.nio.charset.StandardCharsets;

// handles non-blocking socket communication and http requests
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
		while (i < size && client.requestSize < client.requestBuffer.length) // prevent writing outside request buffer
		{
			client.requestBuffer[client.requestSize] = client.recvBuffer[i];
			client.requestSize++;
			i++;
		}
	}

	// convert http response into bytes and prepare client send buffer for non-blocking socket 
	// write operations.
	private static void sendMessage(Client client, SelectionKey key, String message) throws IOException
	{
		byte[]	data;
		int		i;

		data = message.getBytes(StandardCharsets.UTF_8); // convert http response into UTF-8 bytes
		if (data.length > client.sendBuffer.length)
			throw new IOException("Response exceeds send buffer capacity");
		i = 0;
		while (i < data.length)
		{
			client.sendBuffer[i] = data[i]; // copy response bytes into send buffer
			i++;
		}
		client.pendingBytes = data.length; // store bytes waiting to be sent
		key.interestOps(SelectionKey.OP_WRITE); // suspend reading and enable socket write events
	}

	// parse http request line and validate its components
	private static String processRequest(Client client, int headerEnd)
	{
		HttpRequest	request;

		request = HttpParser.parseRequestLine(client.requestBuffer, headerEnd); // extract method, path, query and version
		if (request == null)
		{
			System.out.println("[HTTP] >> Invalid request line.");
			return (HttpResponse.buildResponse(400)); // reject malformed request lines
		}
		if (request.version.charAt(5) != '1')
			return (HttpResponse.buildResponse(505)); // reject unsupported major versions
		System.out.println("[HTTP] >> Request line parsed successfully.");
		System.out.println("[HTTP] >> Method: " + request.method);
		System.out.println("[HTTP] >> Path: " + request.path);
		if (request.query != null)
			System.out.println("[HTTP] >> Query: " + request.query);
		System.out.println("[HTTP] >> Version: " + request.version);
		return (HttpResponse.buildResponse(501)); // temp response
	}

	// receive incoming socket data and append fragmented http requests until complete 
	// headers are available.
	public static boolean readClient(Client client, SelectionKey key) throws IOException
	{
		int		bytesRead;
		int		headerEnd;
		String	response;

		bytesRead = client.socket.read(ByteBuffer.wrap(client.recvBuffer)); // receive available bytes from client socket
		if (bytesRead == -1) // client has closed connection
			return (false);
		if (bytesRead == 0) // no data is currently available
			return (true);
		System.out.println("[SERVER] >> Received " + bytesRead + " bytes from " + client.address);
		appendRequest(client, bytesRead); // append incoming bytes across multiple read events
		headerEnd = HttpParser.findHeaderEnd(client.requestBuffer, client.requestSize); // locate end of http headers
		if (headerEnd == -1) // handle incomplete or oversized headers
		{
			if (client.requestSize == client.requestBuffer.length)
			{
				response = HttpResponse.buildResponse(431);
				sendMessage(client, key, response);
			}
			else
				System.out.println("[HTTP] >> Waiting for remaining headers.");
			return (true);
		}
		response = processRequest(client, headerEnd); // validate request line and prepare http response
		sendMessage(client, key, response); // register response for socket writing
		return (true);
	}

	// send pending response bytes through client socket and preserve remaining bytes when a partial 
	// write occurs and disconnect after sending complete response.
	public static boolean writeClient(Client client) throws IOException
	{
		int	bytesSent;
		int	i;

		bytesSent = client.socket.write(ByteBuffer.wrap(client.sendBuffer, 0, client.pendingBytes)); // send only pending bytes stored in send buffer
		if (bytesSent == 0) // socket cannot currently accept more data
			return (true);
		System.out.println("[SERVER] >> Sent " + bytesSent + " bytes to " + client.address);
		client.pendingBytes -= bytesSent; // subtract successfully sent bytes
		i = 0;
		while (i < client.pendingBytes)
		{
			client.sendBuffer[i] = client.sendBuffer[i + bytesSent]; // move unsent bytes to beginning of send buffer
			i++;
		}
		if (client.pendingBytes > 0)
			return (true); // continue monitoring write events while data is pending
		return (false); // close connection after sending complete http response
	}
}
