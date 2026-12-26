package com.pixelhub;

import com.pixelhub.server.Server;
import com.pixelhub.server.ShutdownHandler;
import com.pixelhub.utils.Parser;
import java.io.IOException;

public class Main
{
	// validate backend config, init server and start monitoring incoming connections
	// keep server monitor until resource cleanup is finished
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
		synchronized (server)
		{
			try (server)
			{
				server.start();
				Runtime.getRuntime().addShutdownHook(shutdown);
				server.monitorEvents();
			}
		}
	}
}
