package com.pixelhub.server;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.channels.SelectionKey;
import java.nio.channels.Selector;
import java.nio.channels.ServerSocketChannel;
import java.nio.channels.SocketChannel;
import java.util.HashMap;
import java.util.Iterator;

// server responsible for socket management and network event monitoring
public class Server implements AutoCloseable
{
	private final HashMap<SocketChannel, Client> clients;
	private static final int					 BACKLOG = 128;
	private final int							 port;
	private ServerSocketChannel					 serverSocket;
	private Selector							 selector;
	private boolean								 running;

	public Server(int port)
	{
		this.port = port;
		this.running = false;
		this.serverSocket = null;
		this.selector = null;
		this.clients = new HashMap<>();
	}

	// initialize server socket and network event monitor
	public void start() throws IOException
	{
		InetSocketAddress	address;

		address = new InetSocketAddress(port); // create listening address using port
		selector = Selector.open(); // create network event monitor
		serverSocket = ServerSocketChannel.open(); // create server socket
		serverSocket.configureBlocking(false); // prevent socket from blocking
		serverSocket.bind(address, BACKLOG); // bind socket and configure pending connection queue
		serverSocket.register(selector, SelectionKey.OP_ACCEPT); // monitor incoming connections
		running = true;
		System.out.println("[SERVER] >> Listening on port " + port);
	}

	// monitor network events and process client operations
	public void monitorEvents() throws IOException
	{
		Iterator<SelectionKey>	it;
		SelectionKey			key;
		SocketChannel			socket;
		Client					client;
		int						readyEvents;
		boolean					connected;

		while (running && !Thread.currentThread().isInterrupted())
		{
			readyEvents = selector.select(); // wait until registered sockets become ready
			if (readyEvents == 0)
				continue;
			it = selector.selectedKeys().iterator(); // get iterator over selected network events
			while (it.hasNext())
			{
				key = it.next(); // get current event and advance iterator
				it.remove(); // remove processed event from selected set
				if (!key.isValid())
					continue; // ignore invalid or cancelled registrations
				if (key.isAcceptable())
				{
					acceptClient(); // handle incoming connections on server socket
					continue; 
				}
				socket = (SocketChannel)key.channel(); // get socket associated with current event
				client = clients.get(socket); // search for client using socket as map key
				if (client == null)
				{
					key.cancel();
					socket.close(); // close sockets without an associated client
					continue;
				}
				try
				{
					if (key.isReadable())
					{
						connected = SocketHandler.readClient(client, key); // process incoming client data
						if (!connected)
						{
							disconnectClient(key);
							continue;
						}
					}
					if (key.isValid() && key.isWritable())
						SocketHandler.writeClient(client, key); // process pending outgoing data
				}
				catch (IOException e)
				{
					System.err.println("[CLIENT ERROR] >> " + e.getMessage());
					disconnectClient(key);
				}
			}
		}
	}

	// accept and register a new TCP client
	private void acceptClient() throws IOException
	{
		SocketChannel	clientSocket;
		Client			client;

		clientSocket = serverSocket.accept(); // accept pending connection
		if (clientSocket == null)
			return; // no connection is currently available
		try
		{
			clientSocket.configureBlocking(false);
			client = new Client(clientSocket); // create client and initialize communication buffers
			clientSocket.register(selector, SelectionKey.OP_READ); // register socket to monitor incoming data
			clients.put(clientSocket, client); // insert client into map using socket as unique key
			System.out.println("[SERVER] >> New client connected: " + client.getAddress());
			System.out.println("[SERVER] >> Connected clients: " + clients.size());
		}
		catch (IOException e)
		{
			clientSocket.close();
			System.err.println("[CLIENT ERROR] >> " + e.getMessage());
		}
	}

	// unregister client socket and release associated resources
	private void disconnectClient(SelectionKey key)
	{
		SocketChannel	socket;
		Client			client;

		socket = (SocketChannel)key.channel(); // get socket associated with current registration
		key.cancel(); // cancel socket registration from network event monitor
		client = clients.remove(socket); // remove client from map and retrieve removed object
		try
		{
			if (client == null) // client was already removed or never existed
			{
				socket.close();
				return;
			}
			client.close(); // release client socket resources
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
		Iterator<Client>	it;
		Client				client;

		running = false;
		System.out.println("[SERVER] >> Closing server resources...");
		it = clients.values().iterator(); // get iterator over all connected clients
		while (it.hasNext())
		{
			client = it.next();
			try
			{
				client.close(); // close individual client socket
			}
			catch (IOException e)
			{
				System.err.println("[CLIENT ERROR] >> " + e.getMessage());
			}
			it.remove();
		}
		try
		{
			if (serverSocket != null)
				serverSocket.close(); // close main listening socket
		}
		finally
		{
			if (selector != null)
				selector.close(); // release network event monitor resources
		}
		System.out.println("[SERVER] >> Server closed successfully.");
	}
}
