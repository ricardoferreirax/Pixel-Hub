package com.pixelhub.server;

import com.pixelhub.http.HttpRequest;
import com.pixelhub.http.HttpResponse;
import com.pixelhub.http.HttpRouter;
import com.pixelhub.multithreading.TaskResult;
import com.pixelhub.multithreading.ThreadPool;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.channels.SelectionKey;
import java.nio.channels.Selector;
import java.nio.channels.ServerSocketChannel;
import java.nio.channels.SocketChannel;
import java.util.HashMap;
import java.util.Iterator;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.TimeUnit;

// manages connections, network events, client timeouts and server resources
// dispatch expensive operations to worker threads and process completed results
public class Server implements AutoCloseable
{
	private static final int	BACKLOG = 128; // max nbr of pending connections in listening socket
	private static final int	MAX_CLIENTS = 1024; // max nbr of simultaneously connected clients
	private static final int	MAX_PENDING_TASKS = 260; // max nbr of accepted tasks whose results have not been consumed
	private static final long	TIMEOUT_CHECK_INTERVAL = TimeUnit.SECONDS.toNanos(1); // interval between client timeout inspections
	private static final long	IDLE_TIMEOUT = TimeUnit.SECONDS.toNanos(30); // max time waiting for initial request bytes
	private static final long	REQUEST_TIMEOUT = TimeUnit.SECONDS.toNanos(15); // max time to receive complete request
	private static final long	PROCESSING_TIMEOUT = TimeUnit.SECONDS.toNanos(15); // max time for asynchronous queueing and processing
	private static final long	RESPONSE_TIMEOUT = TimeUnit.SECONDS.toNanos(15); // max time to send complete response

	private final int			port; // network port used by listening socket
	private ServerSocketChannel	serverSocket; // listening socket managed by event loop
	private Selector			selector; // monitors network events and receives wakeup notifications
	private ThreadPool			threadPool; // manages reusable worker threads and asynchronous tasks
	private volatile boolean	running; // controls event loop execution
	private long				lastTimeoutCheck; // moment of last client timeout inspection
	private int					pendingTasks; // nbr of accepted tasks whose results have not been consumed
	private final HashMap<SocketChannel, Client> clients; // connected clients managed by event loop
	private final ConcurrentLinkedQueue<TaskResult> results; // thread safe queue shared between workers and event loop
	private final Object		resultLock; // synchronizes result publication with server cleanup
	private boolean				acceptingResults; // indicates if workers can publish results

	public Server(int port)
	{
		this.port = port;
		this.running = false;
		this.serverSocket = null;
		this.selector = null;
		this.threadPool = null;
		this.lastTimeoutCheck = 0;
		this.pendingTasks = 0;
		this.clients = new HashMap<>();
		this.results = new ConcurrentLinkedQueue<>();
		this.resultLock = new Object(); // create independent monitor for result publication
		this.acceptingResults = false; // prevent result publication before server initialization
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
		synchronized (resultLock) // protect access to shared result publication state
		{
			acceptingResults = true; // allow workers to publish completed responses
		}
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
			selector.select(getSelectTimeout()); // wait for network events, worker results or timeout
			if (!running || Thread.currentThread().isInterrupted())
				break; // stop processing network events after termination request
			now = System.nanoTime();
			if (now - lastTimeoutCheck >= TIMEOUT_CHECK_INTERVAL)
			{
				lastTimeoutCheck = now; // store moment of current timeout inspection
				checkTimeouts(); // inspect connected clients before processing events
			}
			if (running)
				processResults(); // process responses generated by worker threads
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
			if (key.isReadable() && !client.processing && client.sendBuffer == null
				&& !SocketHandler.readClient(this, client, key))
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
		catch (IOException | RuntimeException e)
		{
			System.err.println("[CLIENT ERROR] >> " + e.getMessage());
			clients.remove(socket); // remove partially initialized client if necessary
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

	// submit complete http request to thread pool without blocking event loop
	// transfer request ownership to worker and suspend client network events
	boolean submitTask(Client client, SelectionKey key)
	{
		HttpRequest		request;
		SocketChannel	socket;
		Runnable		task;

		if (!running || pendingTasks >= MAX_PENDING_TASKS)
			return (false); // prevent excessive accumulation of tasks and completed results
		request = client.request; // capture complete request independently from client object
		socket = client.socket; // capture connection identity without accessing client inside worker
		task = new Runnable() // create asynchronous task executed exclusively by a worker thread
		{
			public void run()
			{
				byte[] response;

				try
				{
					response = HttpRouter.route(request); // execute requested operation inside worker thread
				}
				catch (RuntimeException e)
				{
					System.err.println("[WORKER ERROR] >> " + e.getMessage());
					response = HttpResponse.errorResponse(500); // convert unexpected task error into http response
				}
				request.body = null; // worker no longer needs request body after processing
				synchronized (resultLock) // prevent concurrent result publication and server cleanup
				{
					if (!acceptingResults)
						return; // discard result when server is shutting down
					results.add(new TaskResult(socket, response)); // publish completed response into thread result queue
					selector.wakeup(); // notify event loop that a new response is available
				}
			}
		};
		if (!threadPool.submit(task))
		{
			System.err.println("[THREAD POOL] >> Task rejected.");
			return (false); // executor queue is full or thread pool is shutting down -> reject task and keep connection open for additional requests
		}
		pendingTasks++; // register accepted task until its result is consumed
		client.processing = true; // client is now waiting for asynchronous processing
		client.processingStartedAt = System.nanoTime(); // start asynchronous processing timeout
		client.request = null; // transfer exclusive request ownership to worker thread
		key.interestOps(0); // suspend socket read and write events while task is pending
		return (true); // task accepted and client is now waiting for asynchronous result
	}

	// consume completed asynchronous results inside network event loop
	// discard responses belonging to disconnected or expired clients
	private void processResults()
	{
		TaskResult		result;
		Client			client;
		SelectionKey	key;

		result = results.poll(); // get and remove first available result without waiting
		while (result != null)
		{
			pendingTasks--; // task is no longer pending even if its client has disconnected
			client = clients.get(result.socket); // find connection associated with completed task
			if (client != null && client.processing)
			{
				try
				{
					key = client.socket.keyFor(selector); // get client's event registration
					if (key == null || !key.isValid())
						disconnectClient(result.socket); // remove invalid connection
					else if (System.nanoTime() - client.processingStartedAt >= PROCESSING_TIMEOUT)
						SocketHandler.sendMessage(client, key, HttpResponse.errorResponse(503)); // discard expired result
					else
						SocketHandler.sendMessage(client, key, result.response); // prepare completed response for socket transmission
				}
				catch (RuntimeException e)
				{
					System.err.println("[CLIENT ERROR] >> Result processing error: " + e.getMessage());
					disconnectClient(result.socket); // isolate result processing errors from event loop
				}
			}
			result = results.poll(); // continue processing available results until queue is empty
		}
	}

	// inspect connected clients and detect expired idle, request and response timeouts
	// check client timeouts and disconnect inactive or invalid connections
	// also detect asynchronous tasks exceeding their processing deadline
	private void checkTimeouts()
	{
		Iterator<Client>	it;
		Client				client;
		SelectionKey		key;
		long				now;
		boolean				disconnect;

		now = System.nanoTime(); // use a clock to measure elapsed time
		it = clients.values().iterator();
		while (it.hasNext())
		{
			client = it.next();
			disconnect = false; // determine if current client must be disconnected
			try
			{
				key = client.socket.keyFor(selector);
				if (key == null || !key.isValid())
					disconnect = true; // mark invalid connection for cleanup
				else if (client.sendBuffer != null) // client has a pending response
				{
					if (now - client.responseStartedAt >= RESPONSE_TIMEOUT)
					{
						System.out.println("[TIMEOUT] >> Response timeout: " + client.address);
						disconnect = true;
					}
				}
				else if (client.processing) // client is waiting for asynchronous task completion
				{
					if (now - client.processingStartedAt >= PROCESSING_TIMEOUT)
					{
						System.out.println("[TIMEOUT] >> Processing timeout: " + client.address);
						SocketHandler.sendMessage(client, key, HttpResponse.errorResponse(503)); // stop waiting for expired task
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
					disconnect = true;
				}
			}
			catch (RuntimeException e)
			{
				System.err.println("[CLIENT ERROR] >> Timeout processing error: " + e.getMessage());
				disconnect = true; // isolate unexpected timeout processing errors
			}
			if (disconnect)
			{
				key = client.socket.keyFor(selector); // get client's event registration
				if (key != null)
					key.cancel(); // cancel socket registration
				it.remove(); // remove current client without invalidating iteration
				client.close(); // close disconnected client socket
				System.out.println("[SERVER] >> Client disconnected: " + client.address);
				System.out.println("[SERVER] >> Connected clients: " + clients.size());
			}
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
	// can be called by shutdown thread while event loop is waiting for events
	public void stop()
	{
		running = false; // notify event loop that server must terminate
		if (selector != null)
			selector.wakeup(); // unblock selector waiting for network events
	}

	// close all connected client sockets and release server resources
	// stop worker threads before releasing the selector used to publish results
	@Override
	public void close() throws IOException
	{
		Iterator<Client>	it;
		Client				client;

		running = false;
		System.out.println("[SERVER] >> Closing server resources...");
		synchronized (resultLock) // prevent workers from publishing results during resource cleanup
		{
			acceptingResults = false; // disable further result publication
			results.clear(); // discard responses that will no longer be sent
		}
		if (threadPool != null)
			threadPool.close(); // stop worker threads without holding resultLock
		pendingTasks = 0; // reset asynchronous task accounting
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
