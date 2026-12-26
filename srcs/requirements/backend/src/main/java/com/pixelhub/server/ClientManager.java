package com.pixelhub.server;

import com.pixelhub.http.HttpResponse;
import com.pixelhub.multithreading.TaskManager;
import com.pixelhub.multithreading.TaskResult;
import com.pixelhub.utils.Logger;
import java.io.IOException;
import java.nio.channels.SelectionKey;
import java.nio.channels.Selector;
import java.nio.channels.ServerSocketChannel;
import java.nio.channels.SocketChannel;
import java.util.HashMap;
import java.util.Iterator;
import java.util.concurrent.TimeUnit;

// manage connected clients, connection limits and client timeouts
// all operations on client map take place inside network event loop
final class ClientManager implements AutoCloseable
{
	private static final int	MAX_CLIENTS = 1024; // max nbr of simultaneous connections
	private static final int	ACCEPT_LIMIT = 32; // max connections accepted per selector event
	private static final long	IDLE_TIMEOUT = TimeUnit.SECONDS.toNanos(30); // max wait for initial request bytes
	private static final long	REQUEST_TIMEOUT = TimeUnit.SECONDS.toNanos(15); // max time to receive complete request
	static final long			PROCESSING_TIMEOUT = TimeUnit.SECONDS.toNanos(15); // max time for queueing and worker execution
	private static final long	RESPONSE_TIMEOUT = TimeUnit.SECONDS.toNanos(15); // max time to send complete response
	private final Selector		selector; // selector used to register client sockets
	private final HashMap<SocketChannel, Client>	clients; // store clients using sockets as keys

	// initialize client map and retain reference to network event monitor
	ClientManager(Selector selector)
	{
		this.selector = selector;
		this.clients = new HashMap<>();
	}

	// get client associated with given socket
	Client get(SocketChannel socket)
	{
		return (clients.get(socket));
	}

	// accept a limited pending connections and register client sockets
	// reject connections above configured limit before allocating client resources
	void accept(ServerSocketChannel serverSocket) throws IOException
	{
		SocketChannel	socket;
		Client			client;
		int				i;

		i = 0;
		while (i < ACCEPT_LIMIT)
		{
			socket = serverSocket.accept();
			if (socket == null)
				return;
			i++;
			try
			{
				if (clients.size() >= MAX_CLIENTS)
				{
					socket.close();
					if (Logger.DEBUG)
						System.err.println("[SERVER] >> Maximum client connections reached.");
					continue;
				}
				socket.configureBlocking(false);
				client = new Client(socket);
				socket.register(selector, SelectionKey.OP_READ);
				clients.put(socket, client);
				if (Logger.DEBUG)
				{
					System.out.println("[SERVER] >> New client connected: " + client.address);
					System.out.println("[SERVER] >> Connected clients: " + clients.size());
				}
			}
			catch (IOException | RuntimeException e)
			{
				System.err.println("[CLIENT ERROR] >> " + e.getMessage());
				clients.remove(socket);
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
	}

	// consume completed asynchronous results inside event loop
	// discard responses belonging to disconnected or expired clients
	void processResults(TaskManager tasks)
	{
		TaskResult		result;
		Client			client;
		SelectionKey	key;

		result = tasks.poll();
		while (result != null)
		{
			client = clients.get(result.socket);
			if (client != null && client.processing)
			{
				try
				{
					key = client.socket.keyFor(selector);
					if (key == null || !key.isValid())
						disconnect(result.socket);
					else if (System.nanoTime() - client.processingStartedAt >= PROCESSING_TIMEOUT)
						SocketHandler.sendMessage(client, key, HttpResponse.errorResponse(503));
					else
						SocketHandler.sendMessage(client, key, result.response);
				}
				catch (RuntimeException e)
				{
					System.err.println("[CLIENT ERROR] >> Result processing error: " + e.getMessage());
					disconnect(result.socket);
				}
			}
			result = tasks.poll();
		}
	}

	// inspect connected clients and detect expired idle, request, processing and response timeouts
	// send an error response when possible or remove connection using current iterator
	void checkTimeouts()
	{
		Iterator<Client>	it;
		Client				client;
		SelectionKey		key;
		long				now;
		boolean				disconnect;

		now = System.nanoTime();
		it = clients.values().iterator();
		while (it.hasNext())
		{
			client = it.next();
			disconnect = false;
			try
			{
				key = client.socket.keyFor(selector);
				if (key == null || !key.isValid())
					disconnect = true;
				else if (client.sendBuffer != null)
				{
					if (now - client.responseStartedAt >= RESPONSE_TIMEOUT)
					{
						if (Logger.DEBUG)
							System.out.println("[TIMEOUT] >> Response timeout: " + client.address);
						disconnect = true;
					}
				}
				else if (client.processing)
				{
					if (now - client.processingStartedAt >= PROCESSING_TIMEOUT)
					{
						if (Logger.DEBUG)
							System.out.println("[TIMEOUT] >> Processing timeout: " + client.address);
						SocketHandler.sendMessage(client, key, HttpResponse.errorResponse(503));
					}
				}
				else if (client.requestSize > 0)
				{
					if (now - client.requestStartedAt >= REQUEST_TIMEOUT)
					{
						if (Logger.DEBUG)
							System.out.println("[TIMEOUT] >> Request timeout: " + client.address);
						SocketHandler.sendMessage(client, key, HttpResponse.errorResponse(408));
					}
				}
				else if (now - client.lastActivity >= IDLE_TIMEOUT)
				{
					if (Logger.DEBUG)
						System.out.println("[TIMEOUT] >> Idle client: " + client.address);
					disconnect = true;
				}
			}
			catch (RuntimeException e)
			{
				System.err.println("[CLIENT ERROR] >> Timeout processing error: " + e.getMessage());
				disconnect = true;
			}
			if (disconnect)
			{
				it.remove(); // remove current entry without invalidating iterator
				client.close();
				if (Logger.DEBUG)
					System.out.println("[SERVER] >> Client disconnected: " + client.address);
			}
		}
	}

	// remove disconnected client from map and close its socket
	// closing socket also cancels its registered selector events
	void disconnect(SocketChannel socket)
	{
		Client client;

		client = clients.remove(socket);
		if (client == null)
			return;
		client.close();
		if (Logger.DEBUG)
		{
			System.out.println("[SERVER] >> Client disconnected: " + client.address);
			System.out.println("[SERVER] >> Connected clients: " + clients.size());
		}
	}

	// close all connected client sockets and release client map entries
	@Override
	public void close()
	{
		Iterator<Client>	it;
		Client				client;

		it = clients.values().iterator();
		while (it.hasNext())
		{
			client = it.next();
			client.close();
		}
		clients.clear();
	}
}
