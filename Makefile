NAME = pixel-hub

COMPOSE = docker compose -p $(NAME) -f srcs/docker-compose.yml

BACKEND_EXEC = pixel-hub

DATA_DIR = $(HOME)/data/$(NAME)
POSTGRES_DIR = $(DATA_DIR)/postgresql
PORTAINER_DIR = $(DATA_DIR)/portainer
PROMETHEUS_DIR = $(DATA_DIR)/prometheus
GRAFANA_DIR = $(DATA_DIR)/grafana

DIRS = $(POSTGRES_DIR) $(PORTAINER_DIR) $(PROMETHEUS_DIR) $(GRAFANA_DIR)

all: up $(BACKEND_EXEC)

$(DIRS):
	mkdir -p "$@"

build:
	$(COMPOSE) build

# create an exec to run backend through docker compose
$(BACKEND_EXEC): Makefile
	@echo '#!/bin/bash' > $@
	@echo 'exec docker logs -f backend' >> $@
	@chmod +x $@

up: $(DIRS)
	$(COMPOSE) up -d --build --remove-orphans

# establish a connection using configured backend port
connect:
	@docker exec nginx bash -c 'exec 3<>/dev/tcp/backend/$$BACKEND_PORT'

restart:
	$(COMPOSE) restart

clean:
	$(COMPOSE) down --remove-orphans
	docker network prune -f
	docker image prune -f

fclean:
	$(COMPOSE) down -v --rmi all --remove-orphans
	docker network prune -f
	docker image prune -f
	rm -f $(BACKEND_EXEC)
	sudo rm -rf "$(DATA_DIR)"

re: fclean all

.PHONY: all build up connect restart clean fclean re
