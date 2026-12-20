package com.pixelhub.server;

// handles server shutdown when jvm receives sigint or sigterm
public class ShutdownHandler extends Thread
{
	private final Server	server;

	public ShutdownHandler(Server server)
	{
		this.server = server; // store reference of running server
	}

	// request server termination and wait until the server releases all resources before jvm shutdown
	@Override
	public void run()
	{
		System.out.println();
		server.stop(); // stop event loop and unblock selector
		synchronized (server) // wait until server cleanup has finished
		{
			System.out.println("[SERVER] >> Shutdown completed.");
		}
	}
}
