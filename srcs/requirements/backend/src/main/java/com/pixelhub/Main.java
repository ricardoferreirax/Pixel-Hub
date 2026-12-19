package com.pixelhub;

import com.pixelhub.server.Server;
import com.pixelhub.utils.Parser;
import java.io.IOException;

// application entry point
public class Main
{
	public static void main(String[] args)
	{
		Server server;
		String portValue;
		int    port;

		try
		{
			portValue = System.getenv("BACKEND_PORT");
			port = Parser.parsePort(portValue);
			server = new Server(port);
			try (server)
			{
				server.start();
				server.monitorEvents();
			}
		}
		catch (IllegalArgumentException e)
		{
			System.err.println("[PARSER ERROR] >> " + e.getMessage());
			System.exit(1);
		}
		catch (IOException e)
		{
			System.err.println("[SERVER ERROR] >> " + e.getMessage());
			System.exit(1);
		}
	}
}
