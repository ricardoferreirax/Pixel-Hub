package com.pixelhub;

import com.pixelhub.database.Database;
import com.pixelhub.database.Migration;
import com.pixelhub.server.Server;
import com.pixelhub.server.ShutdownHandler;
import com.pixelhub.utils.Parser;
import java.io.IOException;

public class Main
{
	// validate application arguments and determine execution mode
	// initialize database connection pool and start monitoring network events
	public static void main(String[] args) throws IOException
	{
		String			portValue;
		int				port;
		Server			server;
		ShutdownHandler	shutdown;

		if (args.length == 1 && "migrate".equals(args[0]))
		{
			if (!Migration.run())
				System.exit(1);
			return;
		}
		if (args.length != 0)
		{
			System.err.println("[ERROR] >> Usage: pixel-hub [migrate]");
			System.exit(1);
			return;
		}
		portValue = System.getenv("BACKEND_PORT");
		port = Parser.parsePort(portValue);
		if (!Database.initialize())
		{
			System.exit(1);
			return;
		}
		server = new Server(port);
		shutdown = new ShutdownHandler(server);

		// hold server monitor until resource cleanup is finished
		// shutdown thread must wait for this monitor before completing
		synchronized (server)
		{
			try (server)
			{
				server.start();
				Runtime.getRuntime().addShutdownHook(shutdown);
				server.monitorEvents();
			}
			finally
			{
				Database.close();
			}
		}
	}
}
