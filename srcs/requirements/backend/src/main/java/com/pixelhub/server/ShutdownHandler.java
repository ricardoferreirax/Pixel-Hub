package com.pixelhub.server;

// handles server shutdown when jvm receives sigint or sigterm
public class ShutdownHandler extends Thread
{
	private final Server	server; // server instance whose event loop and resources must be terminated

	// retain reference to server for shutdown notification
	public ShutdownHandler(Server server)
	{
		this.server = server;
	}

	// request server termination and wait until main thread releases all resources
	@Override
	public void run()
	{
		System.out.println();
		server.stop();
		synchronized (server) // main thread releases monitor after server.close()
		{
			System.out.println("[SERVER] >> Shutdown completed.");
		}
	}
}
