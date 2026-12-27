package com.pixelhub.database;

import java.io.IOException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

// initialize database connection pool and manage database connectivity
public final class Database
{
	private static final int		QUERY_TIMEOUT = 3; // max time in seconds allowed for health query
	private static ConnectionPool	pool; // shared pool responsible for managing database connections

	private Database()
	{
	}

	// load database configuration and initialize connection pool
	// physical connections are established only when requested
	public static boolean initialize()
	{
		DatabaseConfig	config;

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

	// acquire database connection from shared pool
	// caller must release connection after completing its database operation
	static Connection acquireConnection() throws SQLException
	{
		if (pool == null)
			throw new SQLException("Connection pool not initialized.");
		return (pool.acquire());
	}

	// return connection to pool or discard it when database operation failed
	static void releaseConnection(Connection connection, boolean reusable)
	{
		if (connection != null)
			pool.release(connection, reusable);
	}

	// execute a simple sql query to verify communication with PostgreSQL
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
			connection = acquireConnection();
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
			releaseConnection(connection, valid);
		}
	}

	// close connection pool after worker threads have finished
	public static void close()
	{
		if (pool != null)
			pool.close();
	}
}
