package com.pixelhub.server;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.nio.channels.SelectionKey; // socket address (ip + port)
import java.nio.channels.Selector; // network event registration key
import java.nio.channels.ServerSocketChannel; // network event monitor
import java.nio.channels.SocketChannel; // main server socket
import java.util.Iterator;	// client socket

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

	// remove client registration and release its socket
	private void disconnectClient(SelectionKey key)
	{
		Client client;

		client = (Client) key.attachment(); // retrieve client associated with selection key
		key.cancel(); // cancel network event registration
		key.attach(null); // remove reference to client object
		try
		{
			client.close();
			System.out.println("[SERVER] >> Client disconnected: " + client.getAddress());
		}
		catch (IOException e)
		{
			System.err.println("[CLIENT ERROR] >> " + e.getMessage());
		}
	}

	// release all client and server resources
	@Override
	public void close() throws IOException
	{
		SelectionKey[] keys;
		int 		   i;

		running = false;
		System.out.println("[SERVER] >> Closing server resources...");
		if (selector != null && selector.isOpen()) // disconnect all registered clients
		{
			keys = selector.keys().toArray(new SelectionKey[0]);
			i = 0;
			while (i < keys.length)
			{
				if (keys[i].attachment() instanceof Client)
					disconnectClient(keys[i]);
				i++;
			}
		}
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

		while (running && !Thread.currentThread().isInterrupted())
		{
			readyEvents = selector.select(); // wait for available network events
			if (readyEvents == 0)
				continue;
			it = selector.selectedKeys().iterator(); // retrieve selected network events
			while (it.hasNext())
			{
				key = it.next();
				it.remove();
				if (!key.isValid())
					continue;
				if (key.isAcceptable())
				{
					acceptClient(); // handle incoming connections
					continue; // skip to next event
				}
				try
				{
					if (key.isReadable())
						readClient(key); // handle incoming client data
				}
				catch (IOException e)
				{
					System.err.println("[CLIENT ERROR] >> " + e.getMessage());
					disconnectClient(key);
				}
			}
		}
	}

	// accept a new incoming TCP connection
	private void acceptClient() throws IOException
	{
		SocketChannel clientSocket;
		Client 		  client;

		clientSocket = serverSocket.accept(); // retrieve pending client connection
		if (clientSocket == null)
			return;
		try
		{
			clientSocket.configureBlocking(false);
			client = new Client(clientSocket); // create client instance and initialize its resources
			clientSocket.register(selector, SelectionKey.OP_READ, client); // register socket for incoming data and attach to its selection key
			System.out.println("[SERVER] >> New client connected: " + client.getAddress());
		}
		catch (IOException e)
		{
			// release socket if client initialization fails
			try
			{
				clientSocket.close();
			}
			catch (IOException closeError)
			{
				e.addSuppressed(closeError);
			}
			System.err.println("[CLIENT ERROR] >> " + e.getMessage());
		}
	}

	// receive data from a connected client
	private void readClient(SelectionKey key) throws IOException
	{
		SocketChannel socket;
		ByteBuffer 	  buffer;
		Client 		  client;
		int 		  bytesRead;
	
		client = (Client) key.attachment(); // retrieve client associated with the current event
		socket = client.getSocket(); // retrieve client socket and input buffer
		buffer = client.getReadBuffer();
		bytesRead = socket.read(buffer); // read available bytes from client socket
		if (bytesRead == -1)
		{
			disconnectClient(key); // client closed its connection
			return;
		}
		if (bytesRead == 0)
			return; // no data available at the moment
		buffer.flip(); // prepare buffer for reading received bytes
		System.out.println("[SERVER] >> Received " + bytesRead + " bytes from " + client.getAddress());
		buffer.clear();
	}
}
