#!/bin/bash

echo "Resetting PreSeen PoC Environment..."
docker-compose down -v
docker-compose up -d postgres zookeeper kafka

echo "Waiting for services to be ready..."
sleep 10

docker-compose exec kafka kafka-topics --create --topic preseen-tasks --bootstrap-server localhost:29092 --partitions 1 --replication-factor 1 --if-not-exists
docker-compose exec kafka kafka-topics --create --topic preseen-task-results --bootstrap-server localhost:29092 --partitions 1 --replication-factor 1 --if-not-exists

echo "PoC environment reset successfully!"
