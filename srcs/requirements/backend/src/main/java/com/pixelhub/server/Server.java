package com.pixelhub.server;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.channels.SelectionKey;
import java.nio.channels.Selector;
import java.nio.channels.ServerSocketChannel;
import java.nio.channels.SocketChannel;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.concurrent.TimeUnit;

// manages connections, network events, client timeouts and server resources
public class Server implements AutoCloseable
{
	private static final int	BACKLOG = 128;
	private static final long	SELECT_TIMEOUT = 1000;
	private static final long	IDLE_TIMEOUT = TimeUnit.SECONDS.toNanos(30);
	private static final long	REQUEST_TIMEOUT = TimeUnit.SECONDS.toNanos(15);
	private static final long	RESPONSE_TIMEOUT = TimeUnit.SECONDS.toNanos(15);
	private final int			port;
	private ServerSocketChannel	serverSocket;
	private Selector			selector;
	private volatile boolean	running;
	private final HashMap<SocketChannel, Client> clients;

	public Server(int port)
	{
		this.port = port;
		this.running = false;
		this.serverSocket = null;
		this.selector = null;
		this.clients = new HashMap<>();
	}

	// create listening socket and network event monitor
	// configure non blocking mode, bind socket to port and monitor incoming connections
	public void start() throws IOException
	{
		InetSocketAddress	address;

		address = new InetSocketAddress(port); // create listening address using port
		selector = Selector.open(); // initialize event monitor
		serverSocket = ServerSocketChannel.open(); // create main server socket
		serverSocket.configureBlocking(false);
		serverSocket.bind(address, BACKLOG);
		serverSocket.register(selector, SelectionKey.OP_ACCEPT); // monitor incoming connections
		running = true;
		System.out.println("[SERVER] >> Listening on port " + port);
	}

	// wait for network activity, process available events and check connected clients 
	// for expired timeouts
	public void monitorEvents() throws IOException
	{
		Iterator<SelectionKey>	it;
		SelectionKey			key;

		while (running && !Thread.currentThread().isInterrupted())
		{
			selector.select(SELECT_TIMEOUT); // wait for events or timeout
			it = selector.selectedKeys().iterator();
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
			if (running)
				checkTimeouts(); // inspect connected clients after processing events
		}
	}

	// get client associated with current event and process incoming http requests
	// and outgoing responses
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
			if (key.isReadable() && !SocketHandler.readClient(client, key))
			{
				disconnectClient(socket);
				return;
			}
			if (key.isValid() && key.isWritable() && !SocketHandler.writeClient(client))
				disconnectClient(socket); // disconnect after sending complete http response
		}
		catch (IOException e)
		{
			System.err.println("[CLIENT ERROR] >> " + e.getMessage());
			disconnectClient(socket);
		}
	}

	// accept pending connection and initialize a new client.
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
			socket.register(selector, SelectionKey.OP_READ);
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

	// inspect connected clients and detect expired idle, request and response timeouts
	// check client timeouts and disconnect inactive or invalid connections
	private void checkTimeouts()
	{
		Iterator<Client>			it;
		ArrayList<SocketChannel>	socketsToClose;
		Client						client;
		SelectionKey				key;
		long						now;
		int							i;

		now = System.nanoTime(); // use a monotonic clock to measure elapsed time
		socketsToClose = new ArrayList<>(); // store sockets to disconnect
		it = clients.values().iterator();
		while (it.hasNext())
		{
			client = it.next();
			key = client.socket.keyFor(selector);
			if (key == null || !key.isValid())
			{
				socketsToClose.add(client.socket); // mark invalid connection for cleanup
				continue;
			}
			if (client.sendBuffer != null) // client has a pending response
			{
				if (now - client.responseStartedAt >= RESPONSE_TIMEOUT)
				{
					System.out.println("[TIMEOUT] >> Response timeout: " + client.address);
					socketsToClose.add(client.socket);
				}
			}
			else if (client.requestSize > 0) // client has an incomplete request
			{
				if (now - client.requestStartedAt >= REQUEST_TIMEOUT)
				{
					System.out.println("[TIMEOUT] >> Request timeout: " + client.address);
					SocketHandler.sendTimeout(client, key); // queue HTTP 408 before closing
				}
			}
			else if (now - client.lastActivity >= IDLE_TIMEOUT)
			{
				System.out.println("[TIMEOUT] >> Idle client: " + client.address);
				socketsToClose.add(client.socket);
			}
		}
		i = 0;
		while (i < socketsToClose.size())
		{
			disconnectClient(socketsToClose.get(i)); // iterate through stored sockets and disconnect them
			i++;
		}
	}

	// remove disconnected client from client map, cancel its registered
	// network events and close its socket
	private void disconnectClient(SocketChannel socket)
	{
		Client			client;
		SelectionKey	key;

		client = clients.remove(socket);
		if (client == null)
			return; // client may already have been removed
		key = socket.keyFor(selector);
		if (key != null)
			key.cancel(); // cancel socket registration
		client.close();
		System.out.println("[SERVER] >> Client disconnected: " + client.address);
		System.out.println("[SERVER] >> Connected clients: " + clients.size());
	}

	// request termination of server event loop
	public void stop()
	{
		running = false;
		if (selector != null)
			selector.wakeup(); // unblock selector waiting for network events
	}

	// close all connected client sockets and release server resources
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
			client.close(); // close all connected clients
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
