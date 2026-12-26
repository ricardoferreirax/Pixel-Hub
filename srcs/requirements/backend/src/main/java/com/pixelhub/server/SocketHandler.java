package com.pixelhub.server;

import com.pixelhub.http.HttpParser;
import com.pixelhub.http.HttpRequest;
import com.pixelhub.http.HttpResponse;
import com.pixelhub.http.HttpRouter;
import com.pixelhub.multithreading.TaskManager;
import com.pixelhub.utils.ByteUtils;
import com.pixelhub.utils.Logger;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.SelectionKey;
import java.nio.channels.SocketChannel;

// handle socket communication between server and connected clients
// receive fragmented requests, forward complete requests to router and send responses
final class SocketHandler
{
	private static final int	BUFFER_SIZE = 4096; // max bytes received during a single read
	private final byte[]		recvBuffer; // receive buffer shared by event loop
	private final ByteBuffer	readBuffer; // reusable buffer used by socket reads

	// initialize a single receive buffer for all sockets managed by event loop
	SocketHandler()
	{
		this.recvBuffer = new byte[BUFFER_SIZE];
		this.readBuffer = ByteBuffer.wrap(recvBuffer);
	}

	// append incoming header bytes to persistent request buffer and preserve
	// previously received bytes, return first pos after headers or -1 if incomplete
	private int appendRequest(Client client, int size)
	{
		byte[]	buffer;
		int		capacity;
		int		i;

		i = 0;
		while (i < size && client.requestSize < Client.MAX_REQUEST_SIZE)
		{
			if (client.requestSize == client.requestBuffer.length)
			{
				capacity = client.requestBuffer.length * 2; // double capacity to room more header bytes
				if (capacity > Client.MAX_REQUEST_SIZE)
					capacity = Client.MAX_REQUEST_SIZE; // limit buffer growth to max header size
				buffer = new byte[capacity];
				System.arraycopy(client.requestBuffer, 0, buffer, 0, client.requestSize);
				client.requestBuffer = buffer;
			}
			client.requestBuffer[client.requestSize] = recvBuffer[i]; // append next header byte to buffer
			client.requestSize++;
			i++;
			if (ByteUtils.headersComplete(client.requestBuffer, client.requestSize))
				return (i); // return first pos after complete headers
		}
		return (-1);
	}

	// copy incoming body bytes into request body and preserve previously received bytes
	// never copy more bytes than declared content length
	private void appendBody(Client client, int i, int size)
	{
		int count;
		int remaining;

		count = size - i;
		remaining = client.request.contentLength - client.bodySize;
		if (count > remaining)
			count = remaining;
		if (count > 0)
		{
			System.arraycopy(recvBuffer, i, client.request.body, client.bodySize, count);
			client.bodySize += count;
		}
	}

	// parse request line and headers before processing message body
	// allocate body only after all request metadata has been validated
	private int prepareRequest(Client client)
	{
		HttpRequest	request;
		int			status;

		request = new HttpRequest();
		status = HttpParser.parseRequest(request, client.requestBuffer, client.requestSize);
		client.headRequest = "HEAD".equals(request.method);
		client.requestBuffer = null; // header bytes are no longer required
		if (status != 0)
			return (status);
		client.request = request;
		request.body = new byte[request.contentLength];
		if (Logger.DEBUG)
		{
			System.out.println("[HTTP] >> Method: " + request.method);
			System.out.println("[HTTP] >> Path: " + request.path);
			System.out.println("[HTTP] >> Version: " + request.version);
			System.out.println("[HTTP] >> Content-Length: " + request.contentLength);
		}
		return (0);
	}

	// store generated response, initialize response timeout and enable socket write events
	// release any request still owned by event loop and preserve head request semantics
	static void sendMessage(Client client, SelectionKey key, byte[] response)
	{
		int i;

		client.request = null;
		client.requestBuffer = null;
		client.processing = false;
		client.processingStartedAt = 0;
		client.sendBuffer = response;
		client.pendingBytes = response.length;
		client.sendOffset = 0;
		client.responseStartedAt = System.nanoTime();
		if (client.headRequest)
		{
			i = 4;
			while (i < response.length && !ByteUtils.headersComplete(response, i))
				i++;
			client.pendingBytes = i;
		}
		key.interestOps(SelectionKey.OP_WRITE);
	}

	// receive fragmented requests and wait for all expected body bytes
	// forward expensive operations to task manager and process lightweight requests directly
	private boolean readClient(TaskManager tasks, Client client, SelectionKey key) throws IOException
	{
		int		bytesRead;
		int		status;
		int		i;
		byte[]	response;
		long	startedAt;

		readBuffer.clear();
		bytesRead = client.socket.read(readBuffer);
		if (bytesRead == -1) // client closed connection
		{
			if (client.requestSize == 0)
				return (false); // no request bytes received -> inform server that connection can be closed
			sendMessage(client, key, HttpResponse.errorResponse(400)); // send bad request response before closing connection
			return (true); // keep socket open to attempt sending error response
		}
		if (bytesRead == 0)
			return (true); // has no available data -> continue monitoring incoming socket events
		client.updateActivity();
		if (client.requestSize == 0)
			client.requestStartedAt = client.lastActivity; // first request bytes received -> store timestamp for timeout checks
		i = 0;
		if (client.request == null)
		{
			i = appendRequest(client, bytesRead); // append incoming header bytes and preserve previously received bytes
			if (i == -1) // header incomplete (header terminator not found)
			{
				if (client.requestSize == Client.MAX_REQUEST_SIZE)
					sendMessage(client, key, HttpResponse.errorResponse(431)); // reject headers exceeding max size limit
				else if (Logger.DEBUG)
					System.out.println("[HTTP] >> Waiting for remaining headers.");
				return (true); // keep socket open to receive remaining header bytes
			}
			status = prepareRequest(client); // parse appended request line and headers, validate version and content length
			if (status != 0)
			{
				sendMessage(client, key, HttpResponse.errorResponse(status));
				return (true);
			}
		}
		appendBody(client, i, bytesRead); // append body bytes received after complete headers and preserve previously received bytes
		if (client.bodySize < client.request.contentLength)
		{
			if (Logger.DEBUG)
				System.out.println("[HTTP] >> Waiting for remaining body.");
			return (true);
		}
		if (HttpRouter.isAsync(client.request)) // forward expensive operations to worker threads and avoid blocking event loop
		{
			startedAt = System.nanoTime();
			if (!tasks.submit(client.request, client.socket, startedAt))
				sendMessage(client, key, HttpResponse.errorResponse(503));
			else
			{
				client.request = null; // transfer request ownership to worker
				client.processing = true;
				client.processingStartedAt = startedAt;
				key.interestOps(0);
			}
			return (true);
		}
		response = HttpRouter.route(client.request);
		sendMessage(client, key, response);
		return (true);
	}

	// send pending response bytes through client socket and update connection activity
	// preserve unsent bytes using offset instead of moving data inside send buffer
	private boolean writeClient(Client client) throws IOException
	{
		int bytesSent;

		if (client.pendingBytes == 0)
			return (false); // there are no response bytes remaining -> connection can be closed
		bytesSent = client.socket.write(ByteBuffer.wrap(client.sendBuffer, client.sendOffset, client.pendingBytes)); // send only remaining response bytes
		if (bytesSent == 0)
			return (true); // socket cannot accept more bytes -> continue monitoring write events and attempt sending remaining bytes later
		client.updateActivity();
		client.pendingBytes -= bytesSent; // subtract sent bytes from total waiting to be sent
		client.sendOffset += bytesSent; // advance to first unsent byte for next write attempt
		if (Logger.DEBUG)
			System.out.println("[SERVER] >> Sent " + bytesSent + " bytes to " + client.address);
		return (client.pendingBytes > 0); // there are still response bytes remaining -> keep socket open to attempt sending remaining bytes
	}

	// get client associated with current event and process socket readiness
	// disconnect client after complete response or unexpected communication error
	void handleClient(ClientManager clients, TaskManager tasks, SelectionKey key)
	{
		SocketChannel	socket;
		Client			client;

		socket = (SocketChannel)key.channel();
		client = clients.get(socket);
		try
		{
			if (client == null)
			{
				socket.close();
				return;
			}
			if (key.isReadable() && !client.processing && client.sendBuffer == null
				&& !readClient(tasks, client, key))
			{
				clients.disconnect(socket);
				return;
			}
			if (key.isValid() && key.isWritable() && client.sendBuffer != null
				&& !writeClient(client))
				clients.disconnect(socket);
		}
		catch (IOException | RuntimeException e)
		{
			System.err.println("[CLIENT ERROR] >> " + e.getMessage());
			clients.disconnect(socket);
		}
	}
}
