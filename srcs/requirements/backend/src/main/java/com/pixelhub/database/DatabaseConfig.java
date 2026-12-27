package com.pixelhub.database;

import com.pixelhub.utils.Parser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

// load and validate database config before starting server
// store connection settings shared by subsequent database connections
final class DatabaseConfig
{
	private static final String	PASSWORD_FILE = "/run/secrets/db_pass"; // path to database password secret
	private static final int	CONNECT_TIMEOUT = 3; // max time in seconds to establish socket connection
	private static final int	LOGIN_TIMEOUT = 5; // max time in seconds to establish database connection
	private static final int	SOCKET_TIMEOUT = 5; // max time in seconds waiting for socket read
	final String				url; // jdbc address used to connect to PostgreSQL
	final String				user; // application user registered in database
	final String				password; // password obtained from Docker secret

	// read database environment variables and password stored in secret file
	// construct jdbc connection url using validated configuration
	DatabaseConfig() throws IOException
	{
		String	host;
		String	database;
		String	portValue;
		String	username;
		String	secret;
		int		port;
		int		end;

		host = System.getenv("DB_HOST");
		database = System.getenv("DATABASE");
		portValue = System.getenv("DB_PORT");
		username = System.getenv("DB_USER");
		if (host == null || host.isEmpty() || database == null || database.isEmpty()
			|| portValue == null || portValue.isEmpty() || username == null || username.isEmpty())
			throw new IllegalArgumentException("Missing database configuration.");
		port = Parser.parsePort(portValue);
		secret = Files.readString(Path.of(PASSWORD_FILE), StandardCharsets.UTF_8);
		end = secret.length();
		while (end > 0 && secret.charAt(end - 1) == '\n')
			end--;
		if (end == 0)
			throw new IllegalArgumentException("Database password is empty.");
		this.url = "jdbc:postgresql://" + host + ":" + port + "/" + database + "?connectTimeout=" + CONNECT_TIMEOUT
			+ "&loginTimeout=" + LOGIN_TIMEOUT + "&socketTimeout=" + SOCKET_TIMEOUT;
		this.user = username;
		this.password = secret.substring(0, end);
	}
}

// JDBC ADDRESS: jdbc:postgresql://postgresql:5432/ph?connectTimeout=3&loginTimeout=5&socketTimeout=5
