package com.pixelhub.server;

import com.pixelhub.multithreading.ThreadPool;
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
	private static final int	MAX_CLIENTS = 1024;
	private static final long	TIMEOUT_CHECK_INTERVAL = TimeUnit.SECONDS.toNanos(1);
	private static final long	IDLE_TIMEOUT = TimeUnit.SECONDS.toNanos(30);
	private static final long	REQUEST_TIMEOUT = TimeUnit.SECONDS.toNanos(15);
	private static final long	RESPONSE_TIMEOUT = TimeUnit.SECONDS.toNanos(15);
	private final int			port;
	private ServerSocketChannel	serverSocket;
	private Selector			selector;
	private ThreadPool			threadPool;
	private volatile boolean	running;
	private long				lastTimeoutCheck;
	private final HashMap<SocketChannel, Client> clients;

	public Server(int port)
	{
		this.port = port;
		this.running = false;
		this.serverSocket = null;
		this.selector = null;
		this.threadPool = null;
		this.lastTimeoutCheck = 0;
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
		threadPool = new ThreadPool(); // initialize reusable worker threads
		lastTimeoutCheck = System.nanoTime(); // initialize periodic timeout inspection
		running = true;
		System.out.println("[SERVER] >> Listening on port " + port);
	}

	// determine how long selector can wait before next timeout inspection
	// convert remaining nanoseconds into milliseconds without returning zero
	private long getSelectTimeout()
	{
		long	elapsed;
		long	remaining;
		long	timeout;

		elapsed = System.nanoTime() - lastTimeoutCheck; // calculate elapsed time since last timeout inspection
		remaining = TIMEOUT_CHECK_INTERVAL - elapsed; // calculate time remaining until next inspection
		if (remaining <= 0)
			return (1); // selector.select(0) would wait indefinitely
		timeout = remaining / 1000000; // convert nanoseconds into milliseconds
		if (timeout == 0)
			return (1); // preserve a positive selector timeout
		return (timeout);
	}

	// wait for network activity, process available events and check connected clients
	// for expired timeouts
	public void monitorEvents() throws IOException
	{
		Iterator<SelectionKey>	it;
		SelectionKey			key;
		long					now;

		while (running && !Thread.currentThread().isInterrupted())
		{
			selector.select(getSelectTimeout()); // wait for events or timeout
			now = System.nanoTime();
			if (running && now - lastTimeoutCheck >= TIMEOUT_CHECK_INTERVAL)
			{
				lastTimeoutCheck = now; // store moment of current timeout inspection
				checkTimeouts(); // inspect connected clients before processing events
			}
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
			if (key.isReadable() && client.sendBuffer == null
				&& !SocketHandler.readClient(client, key))
			{
				disconnectClient(socket);
				return;
			}
			if (key.isValid() && key.isWritable() && client.sendBuffer != null
				&& !SocketHandler.writeClient(client))
				disconnectClient(socket); // disconnect after sending complete http response
		}
		catch (IOException e)
		{
			System.err.println("[CLIENT ERROR] >> " + e.getMessage());
			disconnectClient(socket);
		}
		catch (RuntimeException e)
		{
			System.err.println("[CLIENT ERROR] >> Unexpected client processing error: " + e.getMessage());
			disconnectClient(socket); // isolate unexpected client errors from event loop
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
			if (clients.size() >= MAX_CLIENTS)
			{
				System.err.println("[SERVER] >> Maximum client connections reached.");
				socket.close(); // reject connection before allocating client resources
				return;
			}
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
			try
			{
				socket.close();
			}
			catch (IOException closeError)
			{
				System.err.println("[CLIENT ERROR] >> " + closeError.getMessage());
			}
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
		socketsToClose = new ArrayList<>(); // defer disconnections until iteration is complete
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
					if (client.request != null)
						client.request.body = null; // release incomplete request body before sending timeout response
					SocketHandler.sendTimeout(client, key); // queue HTTP 408 before closing
				}
			}
			else if (now - client.lastActivity >= IDLE_TIMEOUT)
			{
				System.out.println("[TIMEOUT] >> Idle client: " + client.address);
				socketsToClose.add(client.socket);
			}
		}
		// disconnect marked clients without modifying the map during iteration
		i = 0;
		while (i < socketsToClose.size())
		{
			disconnectClient(socketsToClose.get(i));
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
		if (threadPool != null)
			threadPool.close(); // stop worker threads and release thread pool resources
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
