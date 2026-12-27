package com.pixelhub.database;

import java.io.IOException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

// initialize database connection pool and execute database health check
public final class Database
{
	private static final int		QUERY_TIMEOUT = 3; // max time in seconds allowed for health query
	private static ConnectionPool	pool; // shared pool initialized before worker threads start

	private Database()
	{
	}

	// load database configuration and initialize connection pool
	// physical connections are established only when requested by workers
	public static boolean initialize()
	{
		DatabaseConfig config;

		try
		{
			config = new DatabaseConfig();
			pool = new ConnectionPool(config);
		}
		catch (IOException | IllegalArgumentException e)
		{
			System.err.println("[DATABASE ERROR] >> " + e.getMessage());
			return (false);
		}
		System.out.println("[DATABASE] >> Database configuration loaded.");
		return (true);
	}

	// acquire database connection and execute test query
	// return connection to pool after success or discard it after failure
	public static boolean checkConnection()
	{
		Connection			connection;
		PreparedStatement	statement;
		ResultSet			result;
		String				query;
		boolean				valid;

		connection = null;
		valid = false;
		query = "SELECT 1";
		try
		{
			if (pool == null)
				throw new SQLException("Connection pool not initialized.");
			connection = pool.acquire();
			statement = connection.prepareStatement(query);
			statement.setQueryTimeout(QUERY_TIMEOUT);
			result = statement.executeQuery();
			if (!result.next())
				return (false);
			if (result.getInt(1) != 1)
				return (false);
			statement.close();
			valid = true;
			return (true);
		}
		catch (SQLException e)
		{
			System.err.println("[DATABASE ERROR] >> " + e.getMessage());
			return (false);
		}
		finally
		{
			if (connection != null)
				pool.release(connection, valid);
		}
	}

	// close pool after worker threads have finished or server shutdown is requested
	public static void close()
	{
		if (pool != null)
			pool.close();
	}
}
