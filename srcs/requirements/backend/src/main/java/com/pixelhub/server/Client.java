package com.pixelhub.server;

import com.pixelhub.http.HttpRequest;
import java.io.IOException;
import java.nio.channels.SocketChannel;

// represents a connected client and its current http communication state
// client attributes are managed exclusively by network event loop
public final class Client implements AutoCloseable
{
	private static final int	INITIAL_REQUEST_SIZE = 1024; // initial header buffer capacity
	static final int			MAX_REQUEST_SIZE = 16384; // max appended http header size
	final SocketChannel			socket; // non blocking socket associated with client
	final String				address; // remote client address used for logging
	final long					connectedAt; // moment when connection was established
	long						lastActivity; // last successful socket read or write
	long						requestStartedAt; // moment when first request bytes arrived
	long						processingStartedAt; // moment when asynchronous processing was submitted
	long						responseStartedAt; // moment when response became pending
	boolean						processing; // whether client is waiting for asynchronous result
	boolean						headRequest; // whether response must exclude message body
	byte[]						requestBuffer; // buffer used to append fragmented headers
	byte[]						sendBuffer; // complete response waiting for sending
	HttpRequest					request; // request owned by event loop until task submission
	int							requestSize; // total nbr of appended header bytes
	int							bodySize; // total nbr of received body bytes
	int							pendingBytes; // nbr of response bytes remaining to be sent
	int							sendOffset; // pos of first unsent response byte

	// initialize connection state and allocate initial header buffer
	public Client(SocketChannel socket) throws IOException
	{
		this.socket = socket;
		this.address = socket.getRemoteAddress().toString();
		this.connectedAt = System.nanoTime();
		this.lastActivity = connectedAt;
		this.requestStartedAt = 0;
		this.processingStartedAt = 0;
		this.responseStartedAt = 0;
		this.processing = false;
		this.headRequest = false;
		this.requestBuffer = new byte[INITIAL_REQUEST_SIZE];
		this.sendBuffer = null;
		this.request = null;
		this.requestSize = 0;
		this.bodySize = 0;
		this.pendingBytes = 0;
		this.sendOffset = 0;
	}

	// update client activity after successful socket communication
	void updateActivity()
	{
		lastActivity = System.nanoTime();
	}

	// close client socket and cancel its associated selector registrations
	@Override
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
