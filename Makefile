NAME = pixel-hub

COMPOSE = docker compose -p $(NAME) -f srcs/docker-compose.yml

DATA_DIR = $(HOME)/data/$(NAME)
POSTGRES_DIR = $(DATA_DIR)/postgresql
PORTAINER_DIR = $(DATA_DIR)/portainer
PROMETHEUS_DIR = $(DATA_DIR)/prometheus
GRAFANA_DIR = $(DATA_DIR)/grafana

BACKEND_DIR = srcs/requirements/backend
BACKEND_IMG = ph-backend

DIRS = $(POSTGRES_DIR) $(PORTAINER_DIR) $(PROMETHEUS_DIR) $(GRAFANA_DIR)

all: up

# create each persistent dir if it doesnt exist $@ represents name of current target
$(DIRS):
	mkdir -p "$@"

# build all service images defined in docker compose file
build:
	$(COMPOSE) build

# build backend image independently from docker compose
backend-build:
	docker build -t $(BACKEND_IMG) $(BACKEND_DIR)

# compile and execute Java application inside a temp container
backend-run: backend-build
	docker run --rm $(BACKEND_IMG) make run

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
	docker network prune -f
	docker image prune -f
	sudo rm -rf "$(DATA_DIR)"

re: fclean all

.PHONY: all build backend-build backend-run up stop start restart clean fclean re
