NAME = pixel-hub.jar

# define Java compiler, runtime launcher and archive tool
JAVAC = javac
JAVA = java
JAR = jar

# define Java compilation flags
JFLAGS = -Xlint:all -Werror --release 21 -encoding UTF-8

# define source, build and resource directories
SRC_DIR = src/main/java/com/pixelhub/
BUILD_DIR = build
RESOURCE_DIR = src/main/resources

# PostgreSQL JDBC driver
JDBC_JAR = /usr/share/java/postgresql.jar

# define application entry point
MAIN = com.pixelhub.Main

SRCS = $(SRC_DIR)Main.java \
	   $(SRC_DIR)utils/Parser.java \
	   $(SRC_DIR)utils/CharUtils.java \
	   $(SRC_DIR)utils/ByteUtils.java \
	   $(SRC_DIR)utils/Logger.java \
	   $(SRC_DIR)server/Server.java \
	   $(SRC_DIR)server/Client.java \
	   $(SRC_DIR)server/ClientManager.java \
	   $(SRC_DIR)server/SocketHandler.java \
	   $(SRC_DIR)server/ShutdownHandler.java \
	   $(SRC_DIR)http/HttpRequest.java \
	   $(SRC_DIR)http/HttpResponse.java \
	   $(SRC_DIR)http/HttpParser.java \
	   $(SRC_DIR)http/HttpValidator.java \
	   $(SRC_DIR)http/HttpRouter.java \
	   $(SRC_DIR)multithreading/ThreadPool.java \
	   $(SRC_DIR)multithreading/TaskResult.java \
	   $(SRC_DIR)multithreading/TaskManager.java \
	   $(SRC_DIR)database/DatabaseConfig.java \
	   $(SRC_DIR)database/ConnectionPool.java \
	   $(SRC_DIR)database/Database.java \
	   $(SRC_DIR)database/Migration.java \
	   $(SRC_DIR)database/UserRepository.java \
	   $(SRC_DIR)models/User.java

# define sql migration files included in application jar
RESOURCES = $(RESOURCE_DIR)/migrations/bootstrap.sql \
			$(RESOURCE_DIR)/migrations/V001__create_users.sql

# default rule used to compile and package application
all: $(NAME)

# compile Java source files and package compiled classes and resources
$(NAME): $(SRCS) $(RESOURCES) $(JDBC_JAR) Makefile
	mkdir -p $(BUILD_DIR)
	$(JAVAC) $(JFLAGS) -cp "$(JDBC_JAR)" -d $(BUILD_DIR) $(SRCS)
	$(JAR) --create --file $(NAME) --main-class $(MAIN) -C $(BUILD_DIR) . -C $(RESOURCE_DIR) .

# compile and execute application
run: all
	$(JAVA) -cp "$(NAME):$(JDBC_JAR)" $(MAIN)

# execute pending database migrations
migrate: all
	$(JAVA) -cp "$(NAME):$(JDBC_JAR)" $(MAIN) migrate

# remove compiled Java classes
clean:
	rm -rf $(BUILD_DIR)

# remove compiled classes and executable JAR
fclean: clean
	rm -f $(NAME)

# remove previous compilation and rebuild application
re: fclean all

.PHONY: all run migrate clean fclean re
