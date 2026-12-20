package com.pixelhub.server;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.SelectionKey;

// handles non-blocking socket communication between server and clients
public final class SocketHandler
{
	// prevent instantiation of utility class
	private SocketHandler()
	{
	}

	// prepare received bytes for sending, enable write events until all pending bytes are sent
	private static void sendMessage(Client client, SelectionKey key, int size)
	{
		int	i;

		i = 0;
		while (i < size)
		{
			client.sendBuffer[i] = client.recvBuffer[i]; // copy received bytes into send buffer
			i++;
		}
		client.pendingBytes = size; // store bytes waiting to be sent
		key.interestOps(SelectionKey.OP_WRITE); // temp suspend reading and enable writing
	}

	// receive available bytes from a connected client.
	public static boolean readClient(Client client, SelectionKey key) throws IOException
	{
		int	bytesRead;

		bytesRead = client.socket.read(ByteBuffer.wrap(client.recvBuffer)); // read available bytes into client receive buffer
		if (bytesRead == -1) // client reached end of stream
			return (false);
		if (bytesRead == 0) // no incoming data is currently available
			return (true);
		System.out.println("[SERVER] >> Received " + bytesRead + " bytes from " + client.address);
		sendMessage(client, key, bytesRead); // prepare received bytes for sending
		return (true);
	}

	// send pending bytes through a non-blocking client socket.
	// move unsent bytes to beginning of send buffer when part of data has been successfully sent
	public static void writeClient(Client client, SelectionKey key) throws IOException
	{
		int	bytesSent;
		int	i;

		bytesSent = client.socket.write(ByteBuffer.wrap(client.sendBuffer, 0, client.pendingBytes)); // send valid bytes stored in send buffer
		if (bytesSent == 0) // socket cannot currently accept additional data
			return;
		System.out.println("[SERVER] >> Sent " + bytesSent + " bytes to " + client.address);
		client.pendingBytes -= bytesSent; // subtract successfully sent bytes
		i = 0;
		while (i < client.pendingBytes)
		{
			client.sendBuffer[i] = client.sendBuffer[i + bytesSent]; // move remaining bytes to beginning of send buffer
			i++;
		}
		if (client.pendingBytes > 0) // keep monitoring write events while data is pending
			return;
		key.interestOps(SelectionKey.OP_READ); // resume reading after all pending bytes have been sent
	}
}
