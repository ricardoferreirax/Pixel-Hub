package com.pixelhub.server;

import java.io.IOException;
import java.nio.ByteBuffer; // byte buffer for reading data from socket
import java.nio.channels.SocketChannel; // client socket channel

// represents a connected client
public class Client implements AutoCloseable
{
	private static final int 	BUFFER_SIZE = 4096;
	private final ByteBuffer 	readBuffer;
	private final SocketChannel socket;
	private final String 		address;

	// initialize client socket, address and input buffer
	public Client(SocketChannel socket) throws IOException
	{
		this.socket = socket;
		this.address = socket.getRemoteAddress().toString();
		this.readBuffer = ByteBuffer.allocate(BUFFER_SIZE);
	}

	// return client socket
	public SocketChannel getSocket()
	{
		return (socket);
	}

	// return client input buffer
	public ByteBuffer getReadBuffer()
	{
		return (readBuffer);
	}

	// return client remote address
	public String getAddress()
	{
		return (address);
	}

	// close client socket and release network resources
	@Override
	public void close() throws IOException
	{
		if (socket.isOpen())
			socket.close();
	}
}
