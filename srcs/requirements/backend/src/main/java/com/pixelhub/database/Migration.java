package com.pixelhub.database;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

// apply versioned sql scripts and record successfully applied migrations
// execute each migration and its history entry inside same database transaction
public final class Migration
{
	private static final String		RESOURCE_DIR = "/migrations/"; // directory containing sql files inside application jar
	private static final long		MIGRATION_LOCK = 420001L; // unique database lock identifier reserved for migrations
	private static final int		QUERY_TIMEOUT = 5; // max execution time in seconds for each migration statement
	private static final String[]	MIGRATIONS = { "V001__create_users.sql" }; // ordered list of migration files to be applied

	private Migration()
	{
	}

	// read sql file from application jar and return its complete contents
	// report missing migration files instead of silently skipping them
	private static String readSql(String filename) throws IOException
	{
		try (InputStream input = Migration.class.getResourceAsStream(RESOURCE_DIR + filename))
		{
			if (input == null)
				throw new IOException("Migration file not found: " + filename);
			return (new String(input.readAllBytes(), StandardCharsets.UTF_8));
		}
	}

	// acquire database lock before modifying database schema
	// prevent other migration processes from modifying schema during current transaction
	private static void lock(Connection connection) throws SQLException
	{
		String		query;
		ResultSet	result;

		query = "SELECT pg_try_advisory_xact_lock(?)";
		try (PreparedStatement statement = connection.prepareStatement(query))
		{
			statement.setQueryTimeout(QUERY_TIMEOUT);
			statement.setLong(1, MIGRATION_LOCK);
			result = statement.executeQuery();
			if (!result.next())
				throw new SQLException("Migration lock result not found.");
			if (!result.getBoolean(1))
				throw new SQLException("Another migration is being executed.");
		}
	}

	// execute sql script containing database schema commands
	// close statement without closing connection borrowed from pool
	private static void executeSql(Connection connection, String sql) throws SQLException
	{
		try (Statement statement = connection.createStatement())
		{
			statement.setQueryTimeout(QUERY_TIMEOUT);
			statement.execute(sql);
		}
	}

	// extract migration version and description from filename
	// check migration history before executing script and register successful migration
	private static void applyMigration(Connection connection, String filename) throws IOException, SQLException
	{
		int			separator;
		int			version;
		String		description;
		String		query;
		String		sql;
		ResultSet	result;
		boolean		applied;

		separator = filename.indexOf("__");
		version = Integer.parseInt(filename.substring(1, separator));
		description = filename.substring(separator + 2, filename.length() - 4);
		sql = readSql(filename);
		lock(connection);
		applied = false;
		query = "SELECT description FROM public.schema_migrations WHERE version = ?";
		try (PreparedStatement statement = connection.prepareStatement(query))
		{
			statement.setQueryTimeout(QUERY_TIMEOUT);
			statement.setInt(1, version);
			result = statement.executeQuery();
			if (result.next())
			{
				if (!description.equals(result.getString(1)))
					throw new SQLException("Migration version already has another description.");
				applied = true;
			}
		}
		if (applied)
		{
			connection.commit();
			System.out.println("[MIGRATION] >> Already applied: " + filename);
			return;
		}
		executeSql(connection, sql);
		query = "INSERT INTO public.schema_migrations (version, description) VALUES (?, ?)";
		try (PreparedStatement statement = connection.prepareStatement(query))
		{
			statement.setQueryTimeout(QUERY_TIMEOUT);
			statement.setInt(1, version);
			statement.setString(2, description);
			if (statement.executeUpdate() != 1)
				throw new SQLException("Failed to record migration.");
		}
		connection.commit();
		System.out.println("[MIGRATION] >> Applied: " + filename);
	}

	// initialize database and execute pending migrations in version order
	// rollback current transaction on failure and release all database resources
	public static boolean run()
	{
		Connection	connection;
		boolean		success;
		int			i;

		if (!Database.initialize())
			return (false);
		connection = null;
		success = false;
		try
		{
			connection = Database.acquireConnection();
			connection.setAutoCommit(false);
			lock(connection);
			executeSql(connection, readSql("bootstrap.sql"));
			connection.commit();
			i = 0;
			while (i < MIGRATIONS.length)
			{
				applyMigration(connection, MIGRATIONS[i]);
				i++;
			}
			success = true;
			System.out.println("[MIGRATION] >> Database schema is up to date.");
			return (true);
		}
		catch (IOException | SQLException | RuntimeException e)
		{
			System.err.println("[MIGRATION ERROR] >> " + e.getMessage());
			if (connection != null)
			{
				try
				{
					if (!connection.getAutoCommit())
						connection.rollback();
				}
				catch (SQLException rollbackError)
				{
					System.err.println("[MIGRATION ERROR] >> " + rollbackError.getMessage());
				}
			}
			return (false);
		}
		finally
		{
			Database.releaseConnection(connection, success);
			Database.close();
		}
	}
}
