NAME = pixel-hub

COMPOSE = docker compose -p $(NAME) -f srcs/docker-compose.yml

DATA_DIR = $(HOME)/data/$(NAME)
POSTGRES_DIR = $(DATA_DIR)/postgresql
PORTAINER_DIR = $(DATA_DIR)/portainer
PROMETHEUS_DIR = $(DATA_DIR)/prometheus
GRAFANA_DIR = $(DATA_DIR)/grafana

BACKEND_DIR = srcs/requirements/backend
BACKEND_IMG = ph-backend
BACKEND_EXEC = pixel-hub

DIRS = $(POSTGRES_DIR) $(PORTAINER_DIR) $(PROMETHEUS_DIR) $(GRAFANA_DIR)

all: up $(BACKEND_EXEC)

# create each persistent dir if it doesnt exist $@ represents name of current target
$(DIRS):
	mkdir -p "$@"

# build all service images defined in docker compose file
build:
	$(COMPOSE) build

# build backend image and compile Java application
backend-build:
	docker build -t $(BACKEND_IMG) $(BACKEND_DIR)

# create executable shell script to launch backend container
$(BACKEND_EXEC): backend-build
	@echo '#!/bin/bash' > $@
	@echo 'exec docker run --rm $(BACKEND_IMG)' >> $@
	@chmod +x $@

# create required dirs before starting containers
up: $(DIRS)
	$(COMPOSE) up -d --build --remove-orphans

stop:
	$(COMPOSE) stop

start:
	$(COMPOSE) start

restart:
	$(COMPOSE) restart

clean:
	$(COMPOSE) down --remove-orphans
	docker network prune -f
	docker image prune -f

fclean:
	$(COMPOSE) down -v --rmi all --remove-orphans
	rm -f $(BACKEND_EXEC)
	docker network prune -f
	docker image prune -f
	sudo rm -rf "$(DATA_DIR)"

re: fclean all

.PHONY: all build backend-build backend-run up stop start restart clean fclean re
