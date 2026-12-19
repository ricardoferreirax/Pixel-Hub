package com.pixelhub.server;

import java.io.IOException;
import java.net.InetSocketAddress; // socket address (ip + port)
import java.nio.channels.SelectionKey; // network event registration key
import java.nio.channels.Selector; // network event monitor
import java.nio.channels.ServerSocketChannel; // main server socket
import java.nio.channels.SocketChannel;	// client socket
import java.util.Iterator; // iterate over selected events

// server responsible for socket and network event management
public class Server implements AutoCloseable
{
	private ServerSocketChannel serverSocket;
	private static final int    BACKLOG = 128; // max pending connections requested
	private final int 			port;
	private boolean 			running;
	private Selector 			selector;

	public Server(int port)
	{
		this.port = port;
		this.running = false;
		this.serverSocket = null;
		this.selector = null;
	}

	// start socket and network event monitor
	public void start() throws IOException
	{
		InetSocketAddress address;

		address = new InetSocketAddress(port); // create listening address
		selector = Selector.open(); // create network event monitor
		serverSocket = ServerSocketChannel.open(); // create socket
		serverSocket.configureBlocking(false); // configure socket in non-blocking mode
		serverSocket.bind(address, BACKLOG); // bind socket to port
		serverSocket.register(selector, SelectionKey.OP_ACCEPT); // register server socket to monitor incoming connections
		running = true;
		System.out.println("[SERVER] >> Listening on port " + port);
	}

	// monitor network events and process client operations
	public void monitorEvents() throws IOException
	{
		Iterator<SelectionKey> it;
		SelectionKey 		   key;
		int 				   readyEvents;

		System.out.println("[SERVER] >> Waiting for connections...");
		while (running && !Thread.currentThread().isInterrupted())
		{
			readyEvents = selector.select(); // wait for available network events
			if (readyEvents == 0)
				continue;
			// retrieve iterator over selected network events
			it = selector.selectedKeys().iterator();
			while (it.hasNext())
			{
				key = it.next(); // retrieve current event and advance iterator
				it.remove(); // remove current event from selected set
				if (!key.isValid())
					continue; // skip invalid or cancelled registrations
				if (key.isAcceptable())
					acceptClient(); // handle incoming client connections
			}
		}
	}

	// accept a new incoming connection
	private void acceptClient() throws IOException
	{
		SocketChannel clientSocket;

		clientSocket = serverSocket.accept();
		if (clientSocket == null)
			return; // no connection is currently available
		try
		{
			clientSocket.configureBlocking(false); // configure accepted socket in non-blocking mode
			System.out.println("[SERVER] >> New client connected: " + clientSocket.getRemoteAddress());
		}
		finally
		{
			clientSocket.close();
		}
	}

	// release all server resources
	@Override
	public void close() throws IOException
	{
		running = false;
		System.out.println("[SERVER] >> Closing server resources...");
		try
		{
			if (serverSocket != null)
				serverSocket.close();
		}
		finally
		{
			if (selector != null)
				selector.close();
		}
		System.out.println("[SERVER] >> Server closed successfully.");
	}
}
