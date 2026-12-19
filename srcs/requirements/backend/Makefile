NAME = pixel-hub.jar

# define Java compiler, runtime launcher and archive tool
JAVAC = javac
JAVA = java
JAR = jar

# enable compiler warnings and target Java 21
JFLAGS = -Xlint:all -Werror --release 21 -encoding UTF-8

SRC_DIR = src/main/java/com/pixelhub
BUILD_DIR = build

# define application entry point
MAIN = com.pixelhub.PixelHubApplication

SRCS = $(SRC_DIR)/PixelHubApplication.java

all: $(NAME)

# create build dir, compile Java source files and package compiled classes into an executable JAR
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
