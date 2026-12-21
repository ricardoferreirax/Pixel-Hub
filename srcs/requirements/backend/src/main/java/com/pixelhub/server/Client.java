package com.pixelhub.server;

import com.pixelhub.http.HttpRequest;
import java.io.IOException;
import java.nio.channels.SocketChannel;

// represents a connected client and stores its socket, buffers and parsed http request
public class Client implements AutoCloseable
{
	private static final int	BUFFER_SIZE = 4096;
	private static final int	REQUEST_SIZE = 16384;
	final SocketChannel			socket;
	final String				address;
	final byte[]				recvBuffer;
	final byte[]				requestBuffer;
	byte[]						sendBuffer;
	HttpRequest					request;
	int							requestSize;
	int							bodySize;
	int							pendingBytes;

	// init a connected client and allocate buffers to receive socket data and 
	// accumulate fragmented http headers
	public Client(SocketChannel socket) throws IOException
	{
		this.socket = socket;
		this.address = socket.getRemoteAddress().toString();
		this.recvBuffer = new byte[BUFFER_SIZE]; // store incoming socket data
		this.requestBuffer = new byte[REQUEST_SIZE]; // accumulate http headers
		this.sendBuffer = null; // outgoing data when response is ready
		this.request = null; // no http request has been parsed yet
		this.requestSize = 0; // accumulated header bytes
		this.bodySize = 0; // received http body bytes
		this.pendingBytes = 0; // bytes waiting to be sent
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
