package com.pixelhub.server;

import com.pixelhub.http.HttpParser;
import com.pixelhub.http.HttpResponse;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.SelectionKey;
import java.nio.charset.StandardCharsets;

// handles socket communication and accumulation of fragmented http requests
public final class SocketHandler
{
	private SocketHandler()
	{
	}

	// append received bytes to persistent request buffer and preserve data received during 
	// previous socket read events until complete http header becomes available
	private static void appendRequest(Client client, int size)
	{
		int	i;

		i = 0;
		while (i < size && client.requestSize < client.requestBuffer.length) // copy incoming bytes without exceeding buffer capacity
		{
			client.requestBuffer[client.requestSize] = client.recvBuffer[i]; // append current byte after previously received data
			client.requestSize++; // update total nb of bytes accumulated in request buffer
			i++; // move to next byte in receive buffer
		}
	}

	// convert http response into bytes and store them inside client send buffer
	// enable write events after preparing complete response
	private static void sendMessage(Client client, SelectionKey key, String message) throws IOException
	{
		byte[]	data;
		int		i;

		data = message.getBytes(StandardCharsets.UTF_8); // convert response into UTF-8 encoded bytes
		if (data.length > client.sendBuffer.length) // prevent copying more bytes than available buffer capacity
			throw new IOException("Response exceeds send buffer capacity");
		i = 0;
		while (i < data.length)
		{
			client.sendBuffer[i] = data[i]; // copy response bytes into send buffer
			i++;
		}
		client.pendingBytes = data.length; // store total nb of bytes waiting to be sent
		key.interestOps(SelectionKey.OP_WRITE); // temp suspend reading and enable writing
	}

	// receive incoming bytes and accumulate fragmented http data
	// search for end of header section and wait for additional data when headers are still incomplete
	public static boolean readClient(Client client, SelectionKey key) throws IOException
	{
		int		bytesRead;
		int		headerEnd;
		String	response;

		bytesRead = client.socket.read(ByteBuffer.wrap(client.recvBuffer)); // receive available bytes from client socket
		if (bytesRead == -1) // client closed its sending side
			return (false);
		if (bytesRead == 0) // no incoming data is currently available
			return (true);
		System.out.println("[SERVER] >> Received " + bytesRead + " bytes from " + client.address);
		appendRequest(client, bytesRead); // preserve incoming bytes across multiple read events
		headerEnd = HttpParser.findHeaderEnd(client.requestBuffer, client.requestSize); // search for end of http headers
		if (headerEnd == -1) // wait for additional bytes if headers are incomplete
		{
			if (client.requestSize == client.requestBuffer.length) // reject headers exceeding request buffer capacity
			{
				response = HttpResponse.headerTooLarge();
				sendMessage(client, key, response);
			}
			else
				System.out.println("[HTTP] >> Waiting for remaining headers.");
			return (true);
		}
		response = HttpResponse.notImplemented(); // send temp response until http parsing is implemented
		sendMessage(client, key, response);
		return (true);
	}

	// send pending response bytes through client socket and preserve unsent bytes when 
	// partial write occurs and request disconnection after sending the complete response
	public static boolean writeClient(Client client) throws IOException
	{
		int	bytesSent;
		int	i;

		bytesSent = client.socket.write(ByteBuffer.wrap(client.sendBuffer, 0, client.pendingBytes)); // send only valid bytes stored in send buffer
		if (bytesSent == 0) // socket cannot currently accept additional data
			return (true);
		System.out.println("[SERVER] >> Sent " + bytesSent + " bytes to " + client.address);
		client.pendingBytes -= bytesSent; // subtract successfully sent bytes
		i = 0;
		while (i < client.pendingBytes)
		{
			client.sendBuffer[i] = client.sendBuffer[i + bytesSent]; // move remaining bytes to beginning of send buffer
			i++;
		}
		if (client.pendingBytes > 0)
			return (true); // keep monitoring write events while data is pending
		return (false); // request disconnection after sending complete http response
	}
}
