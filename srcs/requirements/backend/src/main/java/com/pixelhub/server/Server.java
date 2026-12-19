package com.pixelhub.server;

import java.io.IOException; // network I/O exceptions
import java.net.InetSocketAddress; // tcp socket address (IP + port)
import java.nio.channels.SelectionKey; // network event registration key
import java.nio.channels.Selector; // network event (selector is like epoll)
import java.nio.channels.ServerSocketChannel; // main TCP server socket channel

// tcp server -> manages network resources
public class Server implements AutoCloseable 
{
	private final int port; // port where server listens for incoming connections
	private ServerSocketChannel serverSocket; // socket for accepting new client connections
	private Selector selector; // monitors registered channels for network events

	// init server with tcp port
	public Server(int port) 
	{
		this.port = port;
	}

	// init server socket and event selector
	public void start() throws IOException 
	{
		selector = Selector.open(); // create selector to monitor network events
		serverSocket = ServerSocketChannel.open(); // create tcp server socket
		serverSocket.configureBlocking(false); // prevent socket operations from blocking
		serverSocket.bind(new InetSocketAddress(port)); // bind server socket to the port
		serverSocket.register(selector, SelectionKey.OP_ACCEPT); // register socket to monitor incoming connections
		System.out.println("[SERVER] >> Listening on port " + port);
	}

    // release network resources when the server is closed
	@Override
	public void close() throws IOException 
	{
		System.out.println("[SERVER] >> Closing server resources...");
		try 
		{
			if (serverSocket != null) 
				serverSocket.close(); // close listening socket if it was created
		} 
		finally
		{
			if (selector != null)
				selector.close(); // close selector even if closing socket fails
		}
		System.out.println("[SERVER] >> Server closed successfully.");
	}
}
