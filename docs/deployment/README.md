# PreSeen PoC Deployment Guide

## Overview

This guide provides comprehensive instructions for deploying the PreSeen PoC system in various environments, from local development to production-ready setups.

## Table of Contents

1. [Local Development Setup](#local-development-setup)
2. [Docker Deployment](#docker-deployment)
3. [Production Deployment](#production-deployment)
4. [Cloud Deployment](#cloud-deployment)
5. [Configuration Management](#configuration-management)
6. [Monitoring and Logging](#monitoring-and-logging)
7. [Backup and Recovery](#backup-and-recovery)
8. [Troubleshooting](#troubleshooting)

## Local Development Setup

### Prerequisites

- **Java 17+**: Required for Spring Boot applications
- **Node.js 18+**: Required for React frontend
- **Docker & Docker Compose**: Required for infrastructure services
- **Maven 3.6+**: For building Java applications (or use included wrapper)
- **Git**: For version control

### Quick Start

1. **Clone Repository**
```bash
git clone https://github.com/callzhang/PS-PoC.git
cd PS-PoC
```

2. **Start Infrastructure Services**
```bash
./start-poc.sh
```

3. **Start Backend Services**
```bash
# Terminal 1 - Master Service
cd omni-main-service
./mvnw spring-boot:run

# Terminal 2 - Slave Service  
cd omni-action-service
./mvnw spring-boot:run
```

4. **Start Frontend**
```bash
# Terminal 3 - Frontend
cd frontend/preseen-poc-frontend
npm install
npm run dev
```

5. **Access Application**
- Frontend: http://localhost:5173
- Master API: http://localhost:8082
- Slave Service: http://localhost:8081

### Development Workflow

#### Making Changes
```bash
# Backend changes - automatic reload enabled
# Just save files, Spring Boot DevTools will restart

# Frontend changes - automatic reload enabled  
# Just save files, Vite will hot reload

# Infrastructure changes
./reset-poc.sh  # Reset and restart infrastructure
./start-poc.sh
```

#### Running Tests
```bash
# Backend tests
cd omni-main-service && ./mvnw test
cd omni-action-service && ./mvnw test

# Frontend tests
cd frontend/preseen-poc-frontend && npm test
```

## Docker Deployment

### Full Stack Docker Setup

Create a complete Docker Compose setup for all services:

```yaml
# docker-compose.full.yml
version: '3.8'

services:
  postgres:
    image: postgres:15
    environment:
      POSTGRES_DB: preseen_poc
      POSTGRES_USER: preseen
      POSTGRES_PASSWORD: preseen123
    ports:
      - "5432:5432"
    volumes:
      - postgres_data:/var/lib/postgresql/data
      - ./infrastructure/init.sql:/docker-entrypoint-initdb.d/init.sql

  zookeeper:
    image: confluentinc/cp-zookeeper:7.4.0
    environment:
      ZOOKEEPER_CLIENT_PORT: 2181
      ZOOKEEPER_TICK_TIME: 2000

  kafka:
    image: confluentinc/cp-kafka:7.4.0
    depends_on:
      - zookeeper
    ports:
      - "9092:9092"
    environment:
      KAFKA_BROKER_ID: 1
      KAFKA_ZOOKEEPER_CONNECT: zookeeper:2181
      KAFKA_ADVERTISED_LISTENERS: PLAINTEXT://localhost:9092
      KAFKA_OFFSETS_TOPIC_REPLICATION_FACTOR: 1

  omni-main-service:
    build:
      context: ./omni-main-service
      dockerfile: Dockerfile
    depends_on:
      - postgres
      - kafka
    ports:
      - "8082:8082"
    environment:
      SPRING_DATASOURCE_URL: jdbc:postgresql://postgres:5432/preseen_poc
      SPRING_KAFKA_BOOTSTRAP_SERVERS: kafka:9092

  omni-action-service:
    build:
      context: ./omni-action-service  
      dockerfile: Dockerfile
    depends_on:
      - postgres
      - kafka
    ports:
      - "8081:8081"
    environment:
      SPRING_DATASOURCE_URL: jdbc:postgresql://postgres:5432/preseen_poc
      SPRING_KAFKA_BOOTSTRAP_SERVERS: kafka:9092

  frontend:
    build:
      context: ./frontend/preseen-poc-frontend
      dockerfile: Dockerfile
    ports:
      - "5173:80"
    depends_on:
      - omni-main-service

volumes:
  postgres_data:
```

### Service Dockerfiles

#### Master Service Dockerfile
```dockerfile
# omni-main-service/Dockerfile
FROM openjdk:17-jdk-slim

WORKDIR /app

COPY pom.xml .
COPY .mvn .mvn
COPY mvnw .

RUN ./mvnw dependency:go-offline

COPY src src

RUN ./mvnw package -DskipTests

EXPOSE 8082

CMD ["java", "-jar", "target/omni-main-service-0.0.1-SNAPSHOT.jar"]
```

#### Slave Service Dockerfile
```dockerfile
# omni-action-service/Dockerfile  
FROM openjdk:17-jdk-slim

WORKDIR /app

COPY pom.xml .
COPY .mvn .mvn
COPY mvnw .

RUN ./mvnw dependency:go-offline

COPY src src

RUN ./mvnw package -DskipTests

EXPOSE 8081

CMD ["java", "-jar", "target/omni-action-service-0.0.1-SNAPSHOT.jar"]
```

#### Frontend Dockerfile
```dockerfile
# frontend/preseen-poc-frontend/Dockerfile
FROM node:18-alpine as build

WORKDIR /app

COPY package*.json ./
RUN npm ci

COPY . .
RUN npm run build

FROM nginx:alpine
COPY --from=build /app/dist /usr/share/nginx/html
COPY nginx.conf /etc/nginx/nginx.conf

EXPOSE 80

CMD ["nginx", "-g", "daemon off;"]
```

#### Frontend Nginx Configuration
```nginx
# frontend/preseen-poc-frontend/nginx.conf
events {
    worker_connections 1024;
}

http {
    include /etc/nginx/mime.types;
    default_type application/octet-stream;

    server {
        listen 80;
        server_name localhost;
        root /usr/share/nginx/html;
        index index.html;

        location / {
            try_files $uri $uri/ /index.html;
        }

        location /api/ {
            proxy_pass http://omni-main-service:8082/;
            proxy_set_header Host $host;
            proxy_set_header X-Real-IP $remote_addr;
        }

        location /ws {
            proxy_pass http://omni-main-service:8082/ws;
            proxy_http_version 1.1;
            proxy_set_header Upgrade $http_upgrade;
            proxy_set_header Connection "upgrade";
            proxy_set_header Host $host;
        }
    }
}
```

### Docker Deployment Commands

```bash
# Build and start all services
docker-compose -f docker-compose.full.yml up --build

# Start in background
docker-compose -f docker-compose.full.yml up -d --build

# View logs
docker-compose -f docker-compose.full.yml logs -f

# Stop services
docker-compose -f docker-compose.full.yml down

# Clean up volumes
docker-compose -f docker-compose.full.yml down -v
```

## Production Deployment

### Environment Configuration

#### Production Application Properties

**Master Service (application-prod.yml)**
```yaml
spring:
  profiles:
    active: prod
  datasource:
    url: ${DATABASE_URL}
    username: ${DATABASE_USERNAME}
    password: ${DATABASE_PASSWORD}
    hikari:
      maximum-pool-size: 20
      minimum-idle: 5
  kafka:
    bootstrap-servers: ${KAFKA_BOOTSTRAP_SERVERS}
    producer:
      retries: 3
      acks: all
    consumer:
      enable-auto-commit: false
      auto-offset-reset: earliest

server:
  port: 8082

logging:
  level:
    com.preseen: INFO
    org.springframework.kafka: WARN
  file:
    name: /var/log/preseen/omni-main-service.log

management:
  endpoints:
    web:
      exposure:
        include: health,info,metrics,prometheus
  endpoint:
    health:
      show-details: always
```

**Slave Service (application-prod.yml)**
```yaml
spring:
  profiles:
    active: prod
  datasource:
    url: ${DATABASE_URL}
    username: ${DATABASE_USERNAME}  
    password: ${DATABASE_PASSWORD}
    hikari:
      maximum-pool-size: 15
      minimum-idle: 3
  kafka:
    bootstrap-servers: ${KAFKA_BOOTSTRAP_SERVERS}
    consumer:
      group-id: omni-action-service-prod
      enable-auto-commit: false
      max-poll-records: 10

server:
  port: 8081

logging:
  level:
    com.preseen: INFO
  file:
    name: /var/log/preseen/omni-action-service.log
```

### Security Configuration

#### Database Security
```bash
# Create dedicated database user
CREATE USER preseen_prod WITH PASSWORD 'secure_password_here';
GRANT CONNECT ON DATABASE preseen_poc TO preseen_prod;
GRANT USAGE ON SCHEMA public TO preseen_prod;
GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO preseen_prod;
```

#### Kafka Security (SASL/SSL)
```yaml
spring:
  kafka:
    bootstrap-servers: ${KAFKA_BOOTSTRAP_SERVERS}
    security:
      protocol: SASL_SSL
    sasl:
      mechanism: PLAIN
      jaas:
        config: org.apache.kafka.common.security.plain.PlainLoginModule required username="${KAFKA_USERNAME}" password="${KAFKA_PASSWORD}";
    ssl:
      trust-store-location: ${KAFKA_TRUSTSTORE_LOCATION}
      trust-store-password: ${KAFKA_TRUSTSTORE_PASSWORD}
```

### Load Balancing

#### Nginx Load Balancer Configuration
```nginx
upstream omni_main_backend {
    server omni-main-1:8082;
    server omni-main-2:8082;
    server omni-main-3:8082;
}

upstream omni_action_backend {
    server omni-action-1:8081;
    server omni-action-2:8081;
    server omni-action-3:8081;
}

server {
    listen 80;
    server_name preseen-poc.example.com;

    location /api/ {
        proxy_pass http://omni_main_backend/;
        proxy_set_header Host $host;
        proxy_set_header X-Real-IP $remote_addr;
        proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
    }

    location /ws {
        proxy_pass http://omni_main_backend/ws;
        proxy_http_version 1.1;
        proxy_set_header Upgrade $http_upgrade;
        proxy_set_header Connection "upgrade";
        proxy_set_header Host $host;
    }
}
```

## Cloud Deployment

### AWS Deployment

#### ECS Task Definition
```json
{
  "family": "preseen-poc",
  "networkMode": "awsvpc",
  "requiresCompatibilities": ["FARGATE"],
  "cpu": "1024",
  "memory": "2048",
  "executionRoleArn": "arn:aws:iam::account:role/ecsTaskExecutionRole",
  "containerDefinitions": [
    {
      "name": "omni-main-service",
      "image": "your-registry/omni-main-service:latest",
      "portMappings": [
        {
          "containerPort": 8082,
          "protocol": "tcp"
        }
      ],
      "environment": [
        {
          "name": "SPRING_PROFILES_ACTIVE",
          "value": "prod"
        },
        {
          "name": "DATABASE_URL",
          "value": "jdbc:postgresql://rds-endpoint:5432/preseen_poc"
        }
      ],
      "secrets": [
        {
          "name": "DATABASE_PASSWORD",
          "valueFrom": "arn:aws:secretsmanager:region:account:secret:preseen-db-password"
        }
      ],
      "logConfiguration": {
        "logDriver": "awslogs",
        "options": {
          "awslogs-group": "/ecs/preseen-poc",
          "awslogs-region": "us-west-2",
          "awslogs-stream-prefix": "omni-main"
        }
      }
    }
  ]
}
```

#### Terraform Infrastructure
```hcl
# main.tf
provider "aws" {
  region = "us-west-2"
}

# VPC and Networking
resource "aws_vpc" "preseen_vpc" {
  cidr_block           = "10.0.0.0/16"
  enable_dns_hostnames = true
  enable_dns_support   = true

  tags = {
    Name = "preseen-poc-vpc"
  }
}

# RDS PostgreSQL
resource "aws_db_instance" "preseen_db" {
  identifier     = "preseen-poc-db"
  engine         = "postgres"
  engine_version = "15.3"
  instance_class = "db.t3.micro"
  
  allocated_storage     = 20
  max_allocated_storage = 100
  storage_encrypted     = true
  
  db_name  = "preseen_poc"
  username = "preseen"
  password = var.db_password
  
  vpc_security_group_ids = [aws_security_group.rds.id]
  db_subnet_group_name   = aws_db_subnet_group.preseen.name
  
  backup_retention_period = 7
  backup_window          = "03:00-04:00"
  maintenance_window     = "sun:04:00-sun:05:00"
  
  skip_final_snapshot = true
  
  tags = {
    Name = "preseen-poc-db"
  }
}

# MSK Kafka Cluster
resource "aws_msk_cluster" "preseen_kafka" {
  cluster_name           = "preseen-poc-kafka"
  kafka_version          = "2.8.1"
  number_of_broker_nodes = 3

  broker_node_group_info {
    instance_type   = "kafka.t3.small"
    ebs_volume_size = 20
    client_subnets  = aws_subnet.private[*].id
    security_groups = [aws_security_group.msk.id]
  }

  encryption_info {
    encryption_in_transit {
      client_broker = "TLS"
      in_cluster    = true
    }
  }

  tags = {
    Name = "preseen-poc-kafka"
  }
}

# ECS Cluster
resource "aws_ecs_cluster" "preseen_cluster" {
  name = "preseen-poc"

  setting {
    name  = "containerInsights"
    value = "enabled"
  }

  tags = {
    Name = "preseen-poc-cluster"
  }
}
```

### Kubernetes Deployment

#### Namespace and ConfigMap
```yaml
# k8s/namespace.yaml
apiVersion: v1
kind: Namespace
metadata:
  name: preseen-poc

---
# k8s/configmap.yaml
apiVersion: v1
kind: ConfigMap
metadata:
  name: preseen-config
  namespace: preseen-poc
data:
  DATABASE_URL: "jdbc:postgresql://postgres-service:5432/preseen_poc"
  KAFKA_BOOTSTRAP_SERVERS: "kafka-service:9092"
  SPRING_PROFILES_ACTIVE: "prod"
```

#### Master Service Deployment
```yaml
# k8s/omni-main-service.yaml
apiVersion: apps/v1
kind: Deployment
metadata:
  name: omni-main-service
  namespace: preseen-poc
spec:
  replicas: 3
  selector:
    matchLabels:
      app: omni-main-service
  template:
    metadata:
      labels:
        app: omni-main-service
    spec:
      containers:
      - name: omni-main-service
        image: your-registry/omni-main-service:latest
        ports:
        - containerPort: 8082
        envFrom:
        - configMapRef:
            name: preseen-config
        - secretRef:
            name: preseen-secrets
        resources:
          requests:
            memory: "512Mi"
            cpu: "250m"
          limits:
            memory: "1Gi"
            cpu: "500m"
        livenessProbe:
          httpGet:
            path: /actuator/health
            port: 8082
          initialDelaySeconds: 60
          periodSeconds: 30
        readinessProbe:
          httpGet:
            path: /actuator/health
            port: 8082
          initialDelaySeconds: 30
          periodSeconds: 10

---
apiVersion: v1
kind: Service
metadata:
  name: omni-main-service
  namespace: preseen-poc
spec:
  selector:
    app: omni-main-service
  ports:
  - port: 8082
    targetPort: 8082
  type: ClusterIP
```

#### Ingress Configuration
```yaml
# k8s/ingress.yaml
apiVersion: networking.k8s.io/v1
kind: Ingress
metadata:
  name: preseen-ingress
  namespace: preseen-poc
  annotations:
    kubernetes.io/ingress.class: nginx
    cert-manager.io/cluster-issuer: letsencrypt-prod
    nginx.ingress.kubernetes.io/websocket-services: omni-main-service
spec:
  tls:
  - hosts:
    - preseen-poc.example.com
    secretName: preseen-tls
  rules:
  - host: preseen-poc.example.com
    http:
      paths:
      - path: /
        pathType: Prefix
        backend:
          service:
            name: frontend-service
            port:
              number: 80
      - path: /api
        pathType: Prefix
        backend:
          service:
            name: omni-main-service
            port:
              number: 8082
      - path: /ws
        pathType: Prefix
        backend:
          service:
            name: omni-main-service
            port:
              number: 8082
```

## Configuration Management

### Environment Variables

#### Required Environment Variables
```bash
# Database Configuration
DATABASE_URL=jdbc:postgresql://localhost:5432/preseen_poc
DATABASE_USERNAME=preseen
DATABASE_PASSWORD=secure_password

# Kafka Configuration  
KAFKA_BOOTSTRAP_SERVERS=localhost:9092
KAFKA_USERNAME=kafka_user
KAFKA_PASSWORD=kafka_password

# Application Configuration
SPRING_PROFILES_ACTIVE=prod
SERVER_PORT=8082

# Logging Configuration
LOG_LEVEL=INFO
LOG_FILE=/var/log/preseen/application.log

# Security Configuration
JWT_SECRET=your_jwt_secret_here
CORS_ALLOWED_ORIGINS=https://preseen-poc.example.com
```

#### Configuration Templates

**Docker Environment File (.env)**
```bash
# .env
POSTGRES_DB=preseen_poc
POSTGRES_USER=preseen
POSTGRES_PASSWORD=preseen123

KAFKA_BROKER_ID=1
KAFKA_ZOOKEEPER_CONNECT=zookeeper:2181
KAFKA_ADVERTISED_LISTENERS=PLAINTEXT://kafka:9092

SPRING_PROFILES_ACTIVE=docker
DATABASE_URL=jdbc:postgresql://postgres:5432/preseen_poc
KAFKA_BOOTSTRAP_SERVERS=kafka:9092
```

**Kubernetes Secret**
```yaml
apiVersion: v1
kind: Secret
metadata:
  name: preseen-secrets
  namespace: preseen-poc
type: Opaque
data:
  DATABASE_PASSWORD: <base64-encoded-password>
  KAFKA_PASSWORD: <base64-encoded-password>
  JWT_SECRET: <base64-encoded-secret>
```

### Configuration Validation

#### Startup Health Checks
```bash
#!/bin/bash
# scripts/health-check.sh

echo "Checking PreSeen PoC system health..."

# Check database connectivity
if ! docker exec preseen-postgres pg_isready -U preseen; then
    echo "❌ Database not ready"
    exit 1
fi

# Check Kafka connectivity
if ! docker exec preseen-kafka kafka-topics.sh --bootstrap-server localhost:9092 --list > /dev/null 2>&1; then
    echo "❌ Kafka not ready"
    exit 1
fi

# Check Master service
if ! curl -f http://localhost:8082/actuator/health > /dev/null 2>&1; then
    echo "❌ Master service not ready"
    exit 1
fi

# Check Slave service
if ! curl -f http://localhost:8081/actuator/health > /dev/null 2>&1; then
    echo "❌ Slave service not ready"
    exit 1
fi

# Check Frontend
if ! curl -f http://localhost:5173 > /dev/null 2>&1; then
    echo "❌ Frontend not ready"
    exit 1
fi

echo "✅ All services are healthy"
```

## Monitoring and Logging

### Prometheus Metrics

#### Application Metrics Configuration
```yaml
# prometheus.yml
global:
  scrape_interval: 15s

scrape_configs:
  - job_name: 'omni-main-service'
    static_configs:
      - targets: ['localhost:8082']
    metrics_path: '/actuator/prometheus'
    
  - job_name: 'omni-action-service'
    static_configs:
      - targets: ['localhost:8081']
    metrics_path: '/actuator/prometheus'
```

#### Custom Metrics
```java
// Custom metrics in Spring Boot services
@Component
public class WorkflowMetrics {
    
    private final Counter workflowsStarted = Counter.builder("workflows_started_total")
        .description("Total number of workflows started")
        .register(Metrics.globalRegistry);
        
    private final Counter workflowsCompleted = Counter.builder("workflows_completed_total")
        .description("Total number of workflows completed")
        .tag("status", "success")
        .register(Metrics.globalRegistry);
        
    private final Timer workflowDuration = Timer.builder("workflow_duration_seconds")
        .description("Workflow execution duration")
        .register(Metrics.globalRegistry);
        
    public void recordWorkflowStart() {
        workflowsStarted.increment();
    }
    
    public void recordWorkflowCompletion(String status, Duration duration) {
        workflowsCompleted.increment(Tags.of("status", status));
        workflowDuration.record(duration);
    }
}
```

### Centralized Logging

#### ELK Stack Configuration
```yaml
# docker-compose.logging.yml
version: '3.8'

services:
  elasticsearch:
    image: docker.elastic.co/elasticsearch/elasticsearch:8.8.0
    environment:
      - discovery.type=single-node
      - xpack.security.enabled=false
    ports:
      - "9200:9200"
    volumes:
      - elasticsearch_data:/usr/share/elasticsearch/data

  logstash:
    image: docker.elastic.co/logstash/logstash:8.8.0
    ports:
      - "5044:5044"
    volumes:
      - ./logstash/pipeline:/usr/share/logstash/pipeline
      - ./logstash/config:/usr/share/logstash/config
    depends_on:
      - elasticsearch

  kibana:
    image: docker.elastic.co/kibana/kibana:8.8.0
    ports:
      - "5601:5601"
    environment:
      - ELASTICSEARCH_HOSTS=http://elasticsearch:9200
    depends_on:
      - elasticsearch

volumes:
  elasticsearch_data:
```

#### Logstash Pipeline Configuration
```ruby
# logstash/pipeline/preseen.conf
input {
  beats {
    port => 5044
  }
}

filter {
  if [fields][service] == "omni-main-service" {
    grok {
      match => { "message" => "%{TIMESTAMP_ISO8601:timestamp} %{LOGLEVEL:level} %{NUMBER:pid} --- \[%{DATA:thread}\] %{DATA:logger} : %{GREEDYDATA:log_message}" }
    }
  }
  
  if [fields][service] == "omni-action-service" {
    grok {
      match => { "message" => "%{TIMESTAMP_ISO8601:timestamp} %{LOGLEVEL:level} %{NUMBER:pid} --- \[%{DATA:thread}\] %{DATA:logger} : %{GREEDYDATA:log_message}" }
    }
  }
  
  date {
    match => [ "timestamp", "yyyy-MM-dd HH:mm:ss.SSS" ]
  }
}

output {
  elasticsearch {
    hosts => ["elasticsearch:9200"]
    index => "preseen-poc-%{+YYYY.MM.dd}"
  }
}
```

## Backup and Recovery

### Database Backup Strategy

#### Automated Backup Script
```bash
#!/bin/bash
# scripts/backup-database.sh

BACKUP_DIR="/var/backups/preseen"
TIMESTAMP=$(date +%Y%m%d_%H%M%S)
BACKUP_FILE="preseen_poc_backup_${TIMESTAMP}.sql"

# Create backup directory
mkdir -p $BACKUP_DIR

# Create database backup
docker exec preseen-postgres pg_dump -U preseen -d preseen_poc > "$BACKUP_DIR/$BACKUP_FILE"

# Compress backup
gzip "$BACKUP_DIR/$BACKUP_FILE"

# Remove backups older than 7 days
find $BACKUP_DIR -name "*.sql.gz" -mtime +7 -delete

echo "Backup completed: $BACKUP_DIR/${BACKUP_FILE}.gz"
```

#### Database Recovery
```bash
#!/bin/bash
# scripts/restore-database.sh

BACKUP_FILE=$1

if [ -z "$BACKUP_FILE" ]; then
    echo "Usage: $0 <backup_file.sql.gz>"
    exit 1
fi

# Stop services
docker-compose down

# Start only database
docker-compose up -d postgres

# Wait for database to be ready
sleep 10

# Restore database
gunzip -c "$BACKUP_FILE" | docker exec -i preseen-postgres psql -U preseen -d preseen_poc

echo "Database restored from $BACKUP_FILE"
```

### Kafka Topic Backup

#### Topic Export Script
```bash
#!/bin/bash
# scripts/backup-kafka-topics.sh

BACKUP_DIR="/var/backups/kafka"
TIMESTAMP=$(date +%Y%m%d_%H%M%S)

mkdir -p $BACKUP_DIR

# Export topic configurations
docker exec preseen-kafka kafka-topics.sh \
    --bootstrap-server localhost:9092 \
    --describe > "$BACKUP_DIR/topics_config_${TIMESTAMP}.txt"

# Export consumer group offsets
docker exec preseen-kafka kafka-consumer-groups.sh \
    --bootstrap-server localhost:9092 \
    --describe --all-groups > "$BACKUP_DIR/consumer_groups_${TIMESTAMP}.txt"

echo "Kafka configuration backed up to $BACKUP_DIR"
```

## Troubleshooting

### Common Deployment Issues

#### Service Startup Failures

**Problem**: Service fails to start with database connection error
```
Caused by: org.postgresql.util.PSQLException: Connection to localhost:5432 refused
```

**Solution**:
```bash
# Check if PostgreSQL is running
docker ps | grep postgres

# Check PostgreSQL logs
docker logs preseen-postgres

# Restart infrastructure
./reset-poc.sh && ./start-poc.sh
```

**Problem**: Kafka connection timeout
```
org.apache.kafka.common.errors.TimeoutException: Topic preseen-tasks not present in metadata after 60000 ms
```

**Solution**:
```bash
# Check Kafka status
docker exec preseen-kafka kafka-topics.sh --bootstrap-server localhost:9092 --list

# Recreate topics
docker exec preseen-kafka kafka-topics.sh --bootstrap-server localhost:9092 --create --topic preseen-tasks --partitions 1 --replication-factor 1
```

#### Performance Issues

**Problem**: High memory usage
```bash
# Monitor memory usage
docker stats

# Adjust JVM heap size
export JAVA_OPTS="-Xmx512m -Xms256m"
./mvnw spring-boot:run
```

**Problem**: Slow database queries
```sql
-- Enable query logging in PostgreSQL
ALTER SYSTEM SET log_statement = 'all';
SELECT pg_reload_conf();

-- Check slow queries
SELECT query, mean_exec_time, calls 
FROM pg_stat_statements 
ORDER BY mean_exec_time DESC 
LIMIT 10;
```

#### Network Issues

**Problem**: WebSocket connection fails
```javascript
// Check CORS configuration
// Add to application.yml:
spring:
  web:
    cors:
      allowed-origins: "*"
      allowed-methods: "*"
      allowed-headers: "*"
```

**Problem**: Service discovery issues in Docker
```yaml
# Use service names instead of localhost
spring:
  datasource:
    url: jdbc:postgresql://postgres:5432/preseen_poc
  kafka:
    bootstrap-servers: kafka:9092
```

### Diagnostic Commands

#### System Health Check
```bash
#!/bin/bash
# scripts/diagnose.sh

echo "=== PreSeen PoC System Diagnostics ==="

echo "1. Docker Containers:"
docker ps --format "table {{.Names}}\t{{.Status}}\t{{.Ports}}"

echo -e "\n2. Service Health:"
curl -s http://localhost:8082/actuator/health | jq '.'
curl -s http://localhost:8081/actuator/health | jq '.'

echo -e "\n3. Database Status:"
docker exec preseen-postgres pg_isready -U preseen

echo -e "\n4. Kafka Topics:"
docker exec preseen-kafka kafka-topics.sh --bootstrap-server localhost:9092 --list

echo -e "\n5. System Resources:"
docker stats --no-stream

echo -e "\n6. Recent Logs:"
docker logs --tail 10 preseen-postgres
docker logs --tail 10 preseen-kafka
```

#### Log Analysis
```bash
# Search for errors in logs
docker logs preseen-postgres 2>&1 | grep -i error
docker logs preseen-kafka 2>&1 | grep -i error

# Monitor real-time logs
docker logs -f preseen-postgres &
docker logs -f preseen-kafka &

# Application logs (if running locally)
tail -f omni-main-service/logs/application.log
tail -f omni-action-service/logs/application.log
```

---

This deployment guide provides comprehensive coverage for deploying the PreSeen PoC system across different environments, from local development to production-ready cloud deployments.
