package com.pixelhub.server;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.channels.SelectionKey;
import java.nio.channels.Selector;
import java.nio.channels.ServerSocketChannel;
import java.nio.channels.SocketChannel;
import java.util.HashMap;
import java.util.Iterator;

// manages connections, network events and server resources
public class Server implements AutoCloseable
{
	private final HashMap<SocketChannel, Client> clients;
	private static final int 					 BACKLOG = 128;
	private final int							 port;
	private ServerSocketChannel					 serverSocket;
	private Selector							 selector;
	private volatile boolean					 running;

	public Server(int port)
	{
		this.port = port;
		this.running = false;
		this.serverSocket = null;
		this.selector = null;
		this.clients = new HashMap<>();
	}

	// create listening socket and network event monitor.
	// configure non-blocking mode, bind socket to the port and monitor incoming connections
	public void start() throws IOException
	{
		InetSocketAddress	address;

		address = new InetSocketAddress(port); // create listening address using port
		selector = Selector.open(); // initialize event monitor
		serverSocket = ServerSocketChannel.open(); // create main server socket
		serverSocket.configureBlocking(false);
		serverSocket.bind(address, BACKLOG);
		serverSocket.register(selector, SelectionKey.OP_ACCEPT); // register socket to monitor incoming connections
		running = true;
		System.out.println("[SERVER] >> Listening on port " + port);
	}

	// wait for network activity and process available events.
	// accept new connections through listening socket and delegate client operations to handleClient().
	public void monitorEvents() throws IOException
	{
		Iterator<SelectionKey>	it;
		SelectionKey			key;

		while (running && !Thread.currentThread().isInterrupted()) // keep monitoring events until shutdown is requested
		{
			selector.select(); // wait until registered sockets become ready
			it = selector.selectedKeys().iterator(); // get iterator over selected network events
			while (running && it.hasNext())
			{
				key = it.next(); // get current event and advance iterator
				it.remove(); // remove current event from selected set
				if (!key.isValid())
					continue; // ignore invalid or cancelled registrations
				if (key.isAcceptable())
					acceptClient();
				else
					handleClient(key);
			}
		}
	}

/*
 * Retrieve client associated with current network event.
 * Process incoming HTTP requests and outgoing responses.
 * Disconnect clients when communication ends or an error occurs.
 */
	private void handleClient(SelectionKey key)
	{
		SocketChannel	socket;
		Client			client;

		socket = (SocketChannel)key.channel(); // get socket associated with current event
		client = clients.get(socket); // search for client
		try
		{
			if (client == null)
			{
				socket.close(); // close sockets without an associated client
				return;
			}
			if (key.isReadable() && !SocketHandler.readClient(client, key)) // receive incoming data and detect client disconnections
			{
				disconnectClient(socket);
				return;
			}
			if (key.isWritable() && !SocketHandler.writeClient(client))
				disconnectClient(socket); // disconnect client after sending complete http response
		}
		catch (IOException e)
		{
			System.err.println("[CLIENT ERROR] >> " + e.getMessage());
			disconnectClient(socket);
		}
	}

	// accept pending connection and initialize a new client
	// configure accepted socket, register it with selector and store it inside client map
	private void acceptClient() throws IOException
	{
		SocketChannel	socket;
		Client			client;

		socket = serverSocket.accept();
		if (socket == null)
			return; // no pending connection is currently available
		try
		{
			socket.configureBlocking(false);
			client = new Client(socket); // create client
			socket.register(selector, SelectionKey.OP_READ); // register client socket to monitor incoming data
			clients.put(socket, client); // insert client into map
			System.out.println("[SERVER] >> New client connected: " + client.address);
			System.out.println("[SERVER] >> Connected clients: " + clients.size());
		}
		catch (IOException e)
		{
			System.err.println("[CLIENT ERROR] >> " + e.getMessage());
			socket.close();
		}
	}

	// remove disconnected client from client map and close its socket
	private void disconnectClient(SocketChannel socket)
	{
		Client	client;

		client = clients.remove(socket);
		if (client == null) // client may already have been removed
			return;
		client.close();
		System.out.println("[SERVER] >> Client disconnected: " + client.address);
		System.out.println("[SERVER] >> Connected clients: " + clients.size());
	}

	// request termination of server event loop.
	public void stop()
	{
		running = false;
		selector.wakeup(); // unblock selector waiting for network events
	}

	// close all connected client sockets and release server resources.
	@Override
	public void close() throws IOException
	{
		Iterator<Client>	it;
		Client				client;

		running = false;
		System.out.println("[SERVER] >> Closing server resources...");
		it = clients.values().iterator();
		while (it.hasNext())
		{
			client = it.next();
			client.close(); // iterate and close all connected clients
		}
		clients.clear();
		try
		{
			if (serverSocket != null)
				serverSocket.close(); // close main listening socket
		}
		finally
		{
			if (selector != null)
				selector.close(); // release network event monitor
		}
		System.out.println("[SERVER] >> Server closed successfully.");
	}
}
