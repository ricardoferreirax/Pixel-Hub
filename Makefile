NAME = pixel-hub

COMPOSE = docker compose -p $(NAME) -f srcs/docker-compose.yml

DATA_DIR = $(HOME)/data/$(NAME)

POSTGRES_DIR = $(DATA_DIR)/postgresql
PORTAINER_DIR = $(DATA_DIR)/portainer
PROMETHEUS_DIR = $(DATA_DIR)/prometheus
GRAFANA_DIR = $(DATA_DIR)/grafana

DIRS = $(POSTGRES_DIR) $(PORTAINER_DIR) $(PROMETHEUS_DIR) $(GRAFANA_DIR)

all: up

$(DIRS):
	mkdir -p $@

build:
	$(COMPOSE) build

up: $(DIRS)
	$(COMPOSE) up -d --build

stop:
	$(COMPOSE) stop

start:
	$(COMPOSE) start

restart:
	$(COMPOSE) restart

clean:
	$(COMPOSE) down

fclean: clean
	$(COMPOSE) down -v
	sudo rm -rf "$(DATA_DIR)"

re: fclean
	$(MAKE) all

.PHONY: all build up stop start restart clean fclean re
