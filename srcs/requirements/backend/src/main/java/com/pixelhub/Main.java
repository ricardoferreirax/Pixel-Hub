package com.pixelhub;

import com.pixelhub.server.Server; // import server class from server package
import java.io.IOException; // network I/O exceptions

// application entry point
public class Main 
{
    public static void main(String[] args) 
	{
		System.out.println("[BACKEND] >> Welcome to Pixel Hub!");
        try (Server server = new Server(8080)) 
		{
            server.start();
        } 
		catch (IOException e) 
		{
            System.err.println("[ERROR] >> " + e.getMessage());
            System.exit(1);
        }
    }
}
