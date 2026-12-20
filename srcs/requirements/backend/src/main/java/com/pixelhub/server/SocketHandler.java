package com.pixelhub.server;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.SelectionKey;
import java.nio.channels.SocketChannel;

// handles non-blocking socket communication
public final class SocketHandler
{
	// prevent instantiation of utility class
	private SocketHandler()
	{
	}

	private static void sendMessage(Client client, SelectionKey key, ByteBuffer message)
	{
		ByteBuffer	buffer;

		buffer = client.getWriteBuffer(); // get client pending buffer
		buffer.put(message); // copy all remaining bytes into pending buffer
		buffer.flip(); // allow socket to read only stored bytes
		key.interestOps(SelectionKey.OP_WRITE); // suspend reading until pending data has been transmitted
	}

	// receive incoming data from a connected client
	public static boolean readClient(Client client, SelectionKey key) throws IOException
	{
		SocketChannel	socket;
		ByteBuffer		buffer;
		int				bytesRead;

		socket = client.getSocket();
		buffer = client.getReadBuffer();
		bytesRead = socket.read(buffer); // read available bytes into client input buffer
		if (bytesRead == -1)
			return (false); // client reached end of stream
		if (bytesRead == 0)
			return (true); // no incoming data is currently available
		System.out.println("[SERVER] >> Received " + bytesRead + " bytes from " + client.getAddress());
		buffer.flip(); // switch buffer from writing to reading mode
		sendMessage(client, key, buffer);
		buffer.clear();
		return (true);
	}

	// send pending data to a connected client
	public static void writeClient(Client client, SelectionKey key) throws IOException
	{
		SocketChannel	socket;
		ByteBuffer		buffer;
		int				bytesWritten;

		socket = client.getSocket();
		buffer = client.getWriteBuffer();
		bytesWritten = socket.write(buffer); // send pending bytes through client socket
		if (bytesWritten == 0) // socket cannot currently accept more data
			return;
		System.out.println("[SERVER] >> Sent " + bytesWritten + " bytes to " + client.getAddress());
		if (buffer.hasRemaining())
			return; // preserve remaining bytes if part of the buffer was sent
		buffer.clear();
		key.interestOps(SelectionKey.OP_READ); // disable write events and resume incoming data monitoring
	}
}
