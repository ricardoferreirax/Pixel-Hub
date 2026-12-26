NAME = pixel-hub.jar

# define Java compiler, runtime launcher and archive tool
JAVAC = javac
JAVA = java
JAR = jar

# define Java compilation flags
JFLAGS = -Xlint:all -Werror --release 21 -encoding UTF-8

SRC_DIR = src/main/java/com/pixelhub/
BUILD_DIR = build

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

# default rule used to compile and package application
all: $(NAME)

# compile Java source files and generate executable JAR
$(NAME): $(SRCS) Makefile
	mkdir -p $(BUILD_DIR)
	$(JAVAC) $(JFLAGS) -d $(BUILD_DIR) $(SRCS)
	$(JAR) --create --file $(NAME) --main-class $(MAIN) -C $(BUILD_DIR) .

# compile and execute application
run: all
	$(JAVA) -jar $(NAME)

# remove compiled Java classes
clean:
	rm -rf $(BUILD_DIR)

fclean: clean
	rm -f $(NAME)

re: fclean all

.PHONY: all run clean fclean re
