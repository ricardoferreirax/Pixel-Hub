package com.pixelhub.database;

import java.io.IOException;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

// manage database config and establish connections to PostgreSQL
public final class Database
{
	private static final int	QUERY_TIMEOUT = 3; // max time in seconds allowed for health query
	private static DatabaseConfig	config; // database settings initialized before starting worker threads

	private Database()
	{
	}

	// initialize database configuration once before starting application
	// return false when required settings or password cannot be loaded
	public static boolean initialize()
	{
		try
		{
			config = new DatabaseConfig();
		}
		catch (IOException | IllegalArgumentException e)
		{
			System.err.println("[DATABASE ERROR] >> " + e.getMessage());
			return (false);
		}
		System.out.println("[DATABASE] >> Database configuration loaded.");
		return (true);
	}

	// establish authenticated connection using previously loaded jdbc settings
	// caller is responsible for closing connection after database operations
	public static Connection connect() throws SQLException
	{
		if (config == null)
			throw new SQLException("Database configuration not initialized.");
		return (DriverManager.getConnection(config.url, config.user, config.password));
	}

	// establish database connection, execute test query and validate
	// returned result to verify that PostgreSQL is available
	public static boolean checkConnection()
	{
		PreparedStatement	statement;
		ResultSet			result;
		String				query;

		query = "SELECT 1";
		try (Connection connection = connect())
		{
			statement = connection.prepareStatement(query);
			statement.setQueryTimeout(QUERY_TIMEOUT);
			result = statement.executeQuery();
			if (!result.next())
				return (false);
			if (result.getInt(1) != 1)
				return (false);
			return (true);
		}
		catch (SQLException e)
		{
			System.err.println("[DATABASE ERROR] >> " + e.getMessage());
			return (false);
		}
	}
}
