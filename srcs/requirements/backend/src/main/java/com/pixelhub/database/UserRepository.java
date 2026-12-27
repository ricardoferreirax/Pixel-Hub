package com.pixelhub.database;

import com.pixelhub.models.User;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;

// manage database operations associated with registered user accounts
public final class UserRepository
{
	private static final int		QUERY_TIMEOUT = 3; // max query execution time in seconds
	private static final String	SELECT_USER = "SELECT id, username, email, password_hash, created_at, updated_at FROM public.users"; // base query used to get user attributes

	private UserRepository()
	{
	}

	// execute user query using connection borrowed from database pool
	// convert retrieved database row into user object and return null if no match exists
	// release connection after operation and discard it if query fails
	private static User findUser(String query, Object value) throws SQLException
	{
		Connection			connection;
		PreparedStatement	statement;
		ResultSet			result;
		User				user;
		boolean				reusable;

		connection = null;
		user = null;
		reusable = false;
		try
		{
			connection = Database.acquireConnection();
			statement = connection.prepareStatement(query);
			try (statement)
			{
				statement.setQueryTimeout(QUERY_TIMEOUT);
				statement.setObject(1, value);
				result = statement.executeQuery();
				if (result.next())
				{
					user = new User(
						result.getLong("id"),
						result.getString("username"),
						result.getString("email"),
						result.getString("password_hash"),
						result.getObject("created_at", OffsetDateTime.class),
						result.getObject("updated_at", OffsetDateTime.class)
					);
				}
			}
			reusable = true;
			return (user);
		}
		finally
		{
			Database.releaseConnection(connection, reusable);
		}
	}

	// search for registered user using its unique database identifier
	public static User findById(long id) throws SQLException
	{
		if (id <= 0)
			return (null);
		return (findUser(SELECT_USER + " WHERE id = ?", id));
	}

	// search for registered user by username regardless of letter case
	public static User findByUsername(String username) throws SQLException
	{
		if (username == null || username.isEmpty())
			return (null);
		return (findUser(SELECT_USER + " WHERE lower(username) = lower(?)", username));
	}

	// search for registered user by email regardless of letter case
	public static User findByEmail(String email) throws SQLException
	{
		if (email == null || email.isEmpty())
			return (null);
		return (findUser(SELECT_USER + " WHERE lower(email) = lower(?)", email));
	}
}
