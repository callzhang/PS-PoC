#!/bin/bash

echo "Starting PreSeen PoC Environment..."

docker-compose up -d postgres zookeeper kafka

echo "Waiting for services to be ready..."
sleep 10

docker-compose exec kafka kafka-topics --create --topic preseen-tasks --bootstrap-server localhost:29092 --partitions 1 --replication-factor 1 --if-not-exists
docker-compose exec kafka kafka-topics --create --topic preseen-task-results --bootstrap-server localhost:29092 --partitions 1 --replication-factor 1 --if-not-exists

echo "Infrastructure services started successfully!"
echo "PostgreSQL: localhost:5432 (user: preseen, password: preseen123, db: preseen_poc)"
echo "Kafka: localhost:9092"
echo ""
echo "To start the application services:"
echo "1. cd omni-main-service && ./mvnw spring-boot:run"
echo "2. cd omni-action-service && ./mvnw spring-boot:run"
echo "3. cd frontend && npm run dev"
