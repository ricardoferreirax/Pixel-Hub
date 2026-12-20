package com.pixelhub.server;

import java.io.IOException;
import java.nio.channels.SocketChannel;

// represents single client and stores its connection
public class Client implements AutoCloseable
{
	private static final int BUFFER_SIZE = 4096;
	private static final int REQUEST_SIZE = 16384;
	final SocketChannel		 socket;
	final String			 address;
	final byte[]			 recvBuffer;
	final byte[]			 sendBuffer;
	final byte[]			 requestBuffer;
	int						 pendingBytes;
	int						 requestSize;

	// init a new connected client, store socket and address and allocate independent
	// buffers for receiving, sending and accumulating http data
	public Client(SocketChannel socket) throws IOException
	{
		this.socket = socket;
		this.address = socket.getRemoteAddress().toString();
		this.recvBuffer = new byte[BUFFER_SIZE]; // allocate buffer for incoming data
		this.sendBuffer = new byte[BUFFER_SIZE]; // allocate buffer for outgoing data
		this.requestBuffer = new byte[REQUEST_SIZE]; // allocate buffer to accumulate fragmented http requests
		this.pendingBytes = 0;
		this.requestSize = 0;
	}

	// close client socket and release network resources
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
