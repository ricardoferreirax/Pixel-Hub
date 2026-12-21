package com.pixelhub.server;

import com.pixelhub.http.HttpRequest;
import java.io.IOException;
import java.nio.channels.SocketChannel;

public class Client implements AutoCloseable
{
	private static final int BUFFER_SIZE = 4096;
	private static final int REQUEST_SIZE = 16384;
	final SocketChannel		 socket;
	final String			 address;
	final byte[]			 recvBuffer;
	final byte[]			 sendBuffer;
	final byte[]			 requestBuffer;
	HttpRequest				 request;
	int						 pendingBytes;
	int						 requestSize;
	int						 bodySize;

	// initialize client connection and allocate communication buffers
	// initialize counters used to track incoming and outgoing data
	public Client(SocketChannel socket) throws IOException
	{
		this.socket = socket;
		this.address = socket.getRemoteAddress().toString();
		this.recvBuffer = new byte[BUFFER_SIZE];
		this.sendBuffer = new byte[BUFFER_SIZE];
		this.requestBuffer = new byte[REQUEST_SIZE];
		this.request = null; // no http request has been parsed yet
		this.pendingBytes = 0; // bytes waiting to be sent
		this.requestSize = 0; // accumulated header bytes
		this.bodySize = 0; // accumulated body bytes
	}

	// close client socket and release network resources
	// handle individual socket errors without interrupting server cleanup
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
