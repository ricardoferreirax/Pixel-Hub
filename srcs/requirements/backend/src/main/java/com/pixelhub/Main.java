package com.pixelhub;

import com.pixelhub.server.Server;
import com.pixelhub.server.ShutdownHandler;
import com.pixelhub.utils.Parser;
import java.io.IOException;

public class Main
{
	// validate backend config, init server and start monitoring incoming connections
	public static void main(String[] args) throws IOException
	{
		String			portValue;
		int				port;
		Server			server;
		ShutdownHandler	shutdown;

		portValue = System.getenv("BACKEND_PORT");
		port = Parser.parsePort(portValue);
		server = new Server(port);
		shutdown = new ShutdownHandler(server);

		// hold server monitor until resource cleanup is finished
		// shutdown thread must wait for this monitor before completing
		synchronized (server)
		{
			try (server)
			{
				server.start();
				Runtime.getRuntime().addShutdownHook(shutdown); // register shutdown thread after server initialization
				server.monitorEvents(); // main thread becomes the network event loop
			} // automatically call server.close() before releasing server monitor
		}
	}
}
