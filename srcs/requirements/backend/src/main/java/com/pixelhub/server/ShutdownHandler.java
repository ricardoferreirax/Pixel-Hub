package com.pixelhub.server;

// handles server shutdown when jvm receives sigint or sigterm
public class ShutdownHandler extends Thread
{
	// server instance whose event loop and resources must be terminated
	private final Server	server;

	public ShutdownHandler(Server server)
	{
		this.server = server; // store reference of running server
	}

	// request server termination and wait until server releases all resources before jvm shutdown
	@Override
	public void run()
	{
		System.out.println();
		server.stop(); // stop event loop before waiting for server monitor and unblock selector
		synchronized (server) // wait until server cleanup has finished, main thread releases this monitor after server.close()
		{
			System.out.println("[SERVER] >> Shutdown completed.");
		}
	}
}
