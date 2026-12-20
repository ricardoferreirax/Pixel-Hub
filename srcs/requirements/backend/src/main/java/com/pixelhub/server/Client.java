package com.pixelhub.server;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.SocketChannel;

// represents an individual client connection
public class Client implements AutoCloseable
{
	private static final int BUFFER_SIZE = 4096;

	private final SocketChannel	socket;
	private final String		address;
	private final ByteBuffer	readBuffer;
	private final ByteBuffer	writeBuffer;

	// initialize client socket, address and communication buffers
	public Client(SocketChannel socket) throws IOException
	{
		this.socket = socket;
		this.address = socket.getRemoteAddress().toString();
		this.readBuffer = ByteBuffer.allocate(BUFFER_SIZE);
		this.writeBuffer = ByteBuffer.allocate(BUFFER_SIZE);
	}

	// return client socket
	public SocketChannel getSocket()
	{
		return (socket);
	}

	// return client remote address
	public String getAddress()
	{
		return (address);
	}

	// return buffer used to receive incoming data
	public ByteBuffer getReadBuffer()
	{
		return (readBuffer);
	}

	// return buffer used to store outgoing data
	public ByteBuffer getWriteBuffer()
	{
		return (writeBuffer);
	}

	// release client socket resources
	@Override
	public void close() throws IOException
	{
		if (socket.isOpen())
			socket.close();
	}
}
