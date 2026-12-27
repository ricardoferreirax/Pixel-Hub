package com.pixelhub.database;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

// manage reusable database connections shared between worker threads
// limit concurrent acquisitions and replace invalid connections when necessary
final class ConnectionPool implements AutoCloseable
{
	private static final int		MAX_CONNECTIONS = 4; // max nbr of physical connections managed by pool
	private static final int		ACQUIRE_TIMEOUT = 2; // max time in seconds waiting for available connection slot
	private static final int		VALIDATION_TIMEOUT = 2; // timeout in seconds used to validate reused connection
	private final DatabaseConfig	config; // settings used to establish database connections
	private final Semaphore			connectionSlots; // controls nbr of connections that workers can acquire
	private final Object			poolLock; // monitor used to synchronize access to connection collections
	private final ArrayDeque<Connection>	available; // idle connections ready to be reused
	private final HashSet<Connection>		inUse; // connections currently assigned to workers
	private volatile boolean		closed; // prevent new acquisitions during shutdown

	// initialize empty pool, synchronization monitor and available connection slots
	// physical connections are established only when requested by workers
	ConnectionPool(DatabaseConfig config)
	{
		this.config = config;
		this.connectionSlots = new Semaphore(MAX_CONNECTIONS, true);
		this.poolLock = new Object();
		this.available = new ArrayDeque<>();
		this.inUse = new HashSet<>();
		this.closed = false;
		System.out.println("[DATABASE] >> Connection pool capacity: " + MAX_CONNECTIONS);
	}

	// check whether connection can still communicate with PostgreSQL
	// return false when previous connection has become invalid
	private boolean isValid(Connection connection)
	{
		try
		{
			return (connection.isValid(VALIDATION_TIMEOUT));
		}
		catch (SQLException e)
		{
			return (false);
		}
	}

	// close physical database connection when it cannot be reused
	private void closeConnection(Connection connection)
	{
		if (connection == null)
			return;
		try
		{
			connection.close();
		}
		catch (SQLException | RuntimeException e)
		{
			System.err.println("[DATABASE ERROR] >> " + e.getMessage());
		}
	}

	// wait for available connection slot and acquire exclusive ownership of connection
	// reuse valid idle connection or establish new one without holding pool lock
	Connection acquire() throws SQLException
	{
		Connection	connection;
		boolean		acquired;

		if (closed)
			throw new SQLException("Connection pool is closed.");
		try
		{
			if (!connectionSlots.tryAcquire(ACQUIRE_TIMEOUT, TimeUnit.SECONDS))
				throw new SQLException("No available database connection.");
		}
		catch (InterruptedException e)
		{
			Thread.currentThread().interrupt();
			throw new SQLException("Interrupted while waiting for database connection.", e);
		}
		connection = null;
		acquired = false;
		try
		{
			synchronized (poolLock)
			{
				if (closed)
					throw new SQLException("Connection pool is closed.");
				connection = available.pollFirst();
			}
			if (connection != null && !isValid(connection))
			{
				closeConnection(connection);
				connection = null;
			}
			if (connection == null)
				connection = DriverManager.getConnection(config.url, config.user, config.password);
			synchronized (poolLock)
			{
				if (closed)
					throw new SQLException("Connection pool is closed.");
				inUse.add(connection);
				acquired = true;
			}
			return (connection);
		}
		finally
		{
			if (!acquired)
			{
				closeConnection(connection);
				connectionSlots.release();
			}
		}
	}

	// restore basic connection state before returning it to pool
	// rollback unfinished transaction instead of accidentally committing it
	private boolean resetConnection(Connection connection)
	{
		try
		{
			if (connection.isClosed())
				return (false);
			if (!connection.getAutoCommit())
			{
				connection.rollback();
				connection.setAutoCommit(true);
			}
			if (connection.isReadOnly())
				connection.setReadOnly(false);
			connection.clearWarnings();
			return (true);
		}
		catch (SQLException e)
		{
			System.err.println("[DATABASE ERROR] >> " + e.getMessage());
			return (false);
		}
	}

	// return connection after worker has finished its database operation
	// discard failed connections and make corresponding connection slot available again
	void release(Connection connection, boolean reusable)
	{
		boolean returned;

		synchronized (poolLock)
		{
			if (!inUse.remove(connection))
			{
				System.err.println("[DATABASE ERROR] >> Connection does not belong to active acquisitions.");
				return;
			}
		}
		returned = false;
		try
		{
			if (reusable && !closed && resetConnection(connection))
			{
				synchronized (poolLock)
				{
					if (!closed)
					{
						available.addLast(connection);
						returned = true;
					}
				}
			}
		}
		finally
		{
			if (!returned)
				closeConnection(connection);
			connectionSlots.release();
		}
	}

	// prevent new acquisitions and close idle connections
	// connections still owned by workers will be closed when released
	@Override
	public void close()
	{
		ArrayDeque<Connection>	connections;
		Connection				connection;

		synchronized (poolLock)
		{
			if (closed)
				return;
			closed = true;
			connections = new ArrayDeque<>(available);
			available.clear();
		}
		while (!connections.isEmpty())
		{
			connection = connections.pollFirst();
			closeConnection(connection);
		}
		System.out.println("[DATABASE] >> Connection pool closed.");
	}
}
