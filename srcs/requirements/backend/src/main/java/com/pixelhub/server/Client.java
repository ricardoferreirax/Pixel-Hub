package com.pixelhub.server;

import com.pixelhub.http.HttpRequest;
import java.io.IOException;
import java.nio.channels.SocketChannel;

// represents a connected client and its current http communication state
// client attributes are managed exclusively by the network event loop
public final class Client
{
	private static final int	BUFFER_SIZE = 4096; // max bytes received during a single socket read
	private static final int	REQUEST_SIZE = 16384; // max accumulated http header size
	public final SocketChannel	socket; // non blocking socket associated with client
	public final String			address; // remote client address used for identification and logging
	public final byte[]			recvBuffer; // temporary buffer used to receive incoming socket bytes
	public final byte[]			requestBuffer; // persistent buffer used to fragment fragmented http headers
	public final long			connectedAt; // moment when client connection was established
	public long					lastActivity; // moment when bytes were last received or sent
	public long					requestStartedAt; // moment when first request bytes were received
	public long					processingStartedAt; // moment when asynchronous task was accepted
	public long					responseStartedAt; // moment when response transmission became pending
	public boolean				processing; // indicates if client is waiting for an asynchronous result
	public boolean				headRequest; // indicates if response must exclude message body
	public byte[]				sendBuffer; // complete response waiting for socket transmission
	public HttpRequest			request; // current request owned by event loop until task submission
	public int					requestSize; // total nbr of appended http header bytes
	public int					bodySize; // total nbr of received http body bytes
	public int					pendingBytes; // nbr of response bytes remaining to be sent
	public int					sendOffset; // pos of first unsent byte inside response buffer

	public Client(SocketChannel socket) throws IOException
	{
		this.socket = socket;
		this.address = socket.getRemoteAddress().toString();
		this.recvBuffer = new byte[BUFFER_SIZE];
		this.requestBuffer = new byte[REQUEST_SIZE];
		this.connectedAt = System.nanoTime();
		this.lastActivity = connectedAt;
		this.requestStartedAt = 0;
		this.processingStartedAt = 0; // moment when asynchronous processing started
		this.responseStartedAt = 0;
		this.processing = false; // no asynchronous task is currently pending
		this.headRequest = false; // request method has not been determined yet
		this.sendBuffer = null; // no response is pending
		this.request = null; // no request is currently owned by event loop
		this.requestSize = 0;
		this.bodySize = 0;
		this.pendingBytes = 0;
		this.sendOffset = 0;
	}

	// update client activity after successful socket communication
	public void updateActivity()
	{
		lastActivity = System.nanoTime();
	}

	// close client socket and release associated network resources
	public void close()
	{
		try
		{
			socket.close();
		}
		catch (IOException e)
		{
			System.err.println("[CLIENT ERROR] >> " + e.getMessage());
		}
	}
}
