package com.pixelhub.server;

import java.io.IOException;
import java.nio.channels.SocketChannel;

// represents single client and stores its connection
public class Client implements AutoCloseable
{
	private static final int BUFFER_SIZE = 4096;
	final SocketChannel		 socket;
	final String			 address;
	final byte[]			 recvBuffer;
	final byte[]			 sendBuffer;
	int						 pendingBytes;

	// init a new connected client, store socket and address and allocate independent 
	// buffers for receiving and sending data
	public Client(SocketChannel socket) throws IOException
	{
		this.socket = socket;
		this.address = socket.getRemoteAddress().toString();
		this.recvBuffer = new byte[BUFFER_SIZE];
		this.sendBuffer = new byte[BUFFER_SIZE];
		this.pendingBytes = 0;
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
