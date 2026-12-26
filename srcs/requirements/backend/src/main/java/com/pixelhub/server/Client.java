package com.pixelhub.server;

import com.pixelhub.http.HttpRequest;
import java.io.IOException;
import java.nio.channels.SocketChannel;

// represents a connected client and stores its socket, buffers,
// parsed http request and connection timestamps
public class Client implements AutoCloseable
{
	private static final int	BUFFER_SIZE = 4096;
	private static final int	REQUEST_SIZE = 16384;
	final SocketChannel			socket;
	final String				address;
	final byte[]				recvBuffer;
	final byte[]				requestBuffer;
	final long					connectedAt;
	long						lastActivity;
	long						requestStartedAt;
	long						processingStartedAt;
	long						responseStartedAt;
	boolean						processing;
	boolean						headRequest;
	byte[]						sendBuffer;
	HttpRequest					request;
	int							requestSize;
	int							bodySize;
	int							pendingBytes;
	int							sendOffset;

	// init a connected client, allocate buffers and initialize
	// timestamps used to monitor connection activity
	public Client(SocketChannel socket) throws IOException
	{
		this.socket = socket;
		this.address = socket.getRemoteAddress().toString(); // store client address
		this.recvBuffer = new byte[BUFFER_SIZE]; // store incoming socket data
		this.requestBuffer = new byte[REQUEST_SIZE]; // accumulate http headers
		this.connectedAt = System.nanoTime(); // moment when client connected to server
		this.lastActivity = this.connectedAt; // last moment when client sent or received data
		this.requestStartedAt = 0; // moment when first bytes of request were received
		this.processingStartedAt = 0; // moment when asynchronous processing started
		this.responseStartedAt = 0; // moment when response was ready to be sent
		this.processing = false; // no asynchronous task is currently pending
		this.headRequest = false; // request method has not been determined yet
		this.sendBuffer = null;
		this.request = null; // no http request has been parsed yet
		this.requestSize = 0; // accumulated header bytes
		this.bodySize = 0; // received http body bytes
		this.pendingBytes = 0; // bytes waiting to be sent
		this.sendOffset = 0; // pos of first unsent byte inside response buffer
	}

	// update timestamp when bytes are successfully received or sent through client socket
	void updateActivity()
	{
		lastActivity = System.nanoTime();
	}

	// close client socket and release associated network resources when client
	// disconnects or server shuts down
	@Override
	public void close()
	{
		try
		{
			socket.close(); // close connection
		}
		catch (IOException e)
		{
			System.err.println("[CLIENT ERROR] >> " + e.getMessage());
		}
	}
}
