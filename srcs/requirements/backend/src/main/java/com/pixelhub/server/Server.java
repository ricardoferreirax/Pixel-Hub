package com.pixelhub.server;

import com.pixelhub.multithreading.TaskManager;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.channels.SelectionKey;
import java.nio.channels.Selector;
import java.nio.channels.ServerSocketChannel;
import java.util.Iterator;
import java.util.concurrent.TimeUnit;

// initialize network resources, monitor events and coordinate server shutdown
public class Server implements AutoCloseable
{
	private static final int	BACKLOG = 128; // requested size of pending connection queue
	private static final long	TIMEOUT_CHECK_INTERVAL = TimeUnit.SECONDS.toNanos(1); // interval between timeout inspections
	private final int			port; // port used by listening socket
	private final SocketHandler	socketHandler; // handles non blocking client communication
	private ServerSocketChannel	serverSocket; // main listening socket
	private Selector			selector; // monitors network events and worker notifications
	private ClientManager		clients; // manages connected clients and timeouts
	private TaskManager			tasks; // manages asynchronous tasks and their results
	private volatile boolean	running; // controls event loop execution across threads
	private long				lastTimeoutCheck; // moment of last client timeout inspection

	// initialize server configuration before allocating network resources
	public Server(int port)
	{
		this.port = port;
		this.socketHandler = new SocketHandler();
		this.serverSocket = null;
		this.selector = null;
		this.clients = null;
		this.tasks = null;
		this.running = false;
		this.lastTimeoutCheck = 0;
	}

	// create listening socket and network event monitor
	// configure non blocking mode, register incoming connections and initialize managers
	public void start() throws IOException
	{
		InetSocketAddress address;

		address = new InetSocketAddress(port);
		selector = Selector.open();
		serverSocket = ServerSocketChannel.open();
		serverSocket.configureBlocking(false);
		serverSocket.bind(address, BACKLOG);
		serverSocket.register(selector, SelectionKey.OP_ACCEPT);
		clients = new ClientManager(selector);
		tasks = new TaskManager(selector, ClientManager.PROCESSING_TIMEOUT);
		lastTimeoutCheck = System.nanoTime();
		running = true;
		System.out.println("[SERVER] >> Listening on port " + port);
	}

	// determine how long selector can wait before next timeout inspection
	// return a positive nbr of milliseconds because select(0) waits indefinitely
	private long getSelectTimeout()
	{
		long remaining;

		remaining = TIMEOUT_CHECK_INTERVAL - (System.nanoTime() - lastTimeoutCheck);
		if (remaining <= 0)
			return (1);
		return ((remaining + 999999) / 1000000);
	}

	// wait for network activity, consume worker results and check client timeouts
	// forward incoming connections and client events to corresponding managers
	public void monitorEvents() throws IOException
	{
		Iterator<SelectionKey>	it;
		SelectionKey			key;
		long					now;

		while (running && !Thread.currentThread().isInterrupted())
		{
			selector.select(getSelectTimeout());
			if (!running || Thread.currentThread().isInterrupted())
				break;
			now = System.nanoTime();
			if (now - lastTimeoutCheck >= TIMEOUT_CHECK_INTERVAL)
			{
				lastTimeoutCheck = now;
				clients.checkTimeouts();
			}
			clients.processResults(tasks);
			it = selector.selectedKeys().iterator();
			while (running && it.hasNext())
			{
				key = it.next();
				it.remove();
				if (!key.isValid())
					continue;
				if (key.isAcceptable())
					clients.accept(serverSocket);
				else
					socketHandler.handleClient(clients, tasks, key);
			}
		}
	}

	// request termination of server event loop
	// can be called by shutdown thread while selector is waiting for events
	public void stop()
	{
		running = false;
		if (selector != null)
			selector.wakeup();
	}

	// stop worker threads and close client sockets before releasing network event monitor
	// check initialized resources so partial startup failures can also be cleaned up
	@Override
	public void close() throws IOException
	{
		running = false;
		System.out.println("[SERVER] >> Closing server resources...");
		try
		{
			if (tasks != null)
				tasks.close();
		}
		finally
		{
			if (clients != null)
				clients.close();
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
		}
		System.out.println("[SERVER] >> Server closed successfully.");
	}
}
