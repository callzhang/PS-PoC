# PreSeen PoC - Workflow Orchestration System

## Overview

PreSeen PoC is a database-centric, event-driven Master-Slave workflow orchestration system with state recovery capabilities. This Proof of Concept demonstrates fault-tolerant workflow execution using Spring Boot microservices, PostgreSQL for state persistence, and Kafka for asynchronous communication.

## Architecture

The system implements a hardcoded Node A → Node B workflow with the following components:

### Core Services
- **OmniMainService (Master)**: Orchestrates workflows, manages state, handles recovery
- **OmniActionService (Slave)**: Processes individual tasks, ensures idempotency

### Infrastructure
- **PostgreSQL**: Persistent state storage for workflow execution data
- **Kafka**: Message broker for asynchronous communication between services
- **Zookeeper**: Kafka coordination service

### Frontend
- **React Application**: Web interface for triggering workflows and viewing real-time logs

## System Components

```
┌─────────────────┐    ┌──────────────────┐    ┌─────────────────┐
│   Frontend      │    │  Master Service  │    │  Slave Service  │
│  React + WS     │◄──►│ OmniMainService  │◄──►│OmniActionService│
│   Port 5173     │    │    Port 8082     │    │   Port 8081     │
└─────────────────┘    └──────────────────┘    └─────────────────┘
                                │                        │
                                ▼                        ▼
                       ┌─────────────────┐    ┌─────────────────┐
                       │   PostgreSQL    │    │     Kafka       │
                       │   Port 5432     │    │   Port 9092     │
                       └─────────────────┘    └─────────────────┘
```

## Database Schema

### omni_executions
- `execution_id` (VARCHAR, PRIMARY KEY): Unique workflow execution identifier
- `status` (VARCHAR): Workflow status (RUNNING, SUCCESS, FAILED)
- `created_at` (TIMESTAMP): Workflow creation time
- `updated_at` (TIMESTAMP): Last update time

### omni_execution_data
- `execution_data_id` (VARCHAR, PRIMARY KEY): Unique task identifier
- `execution_id` (VARCHAR): Reference to workflow execution
- `node_id` (VARCHAR): Node identifier (NODE_A, NODE_B)
- `status` (VARCHAR): Task status (PENDING, COMPLETED, FAILED)
- `result_data` (TEXT): Task execution results
- `created_at` (TIMESTAMP): Task creation time
- `updated_at` (TIMESTAMP): Last update time

### task_executions
- `id` (BIGSERIAL, PRIMARY KEY): Auto-increment ID
- `execution_data_id` (VARCHAR, UNIQUE): Task identifier for idempotency
- `status` (VARCHAR): Processing status (PROCESSING, COMPLETED, FAILED)

## Kafka Topics

- **preseen-tasks**: Master → Slave task dispatch
- **preseen-task-results**: Slave → Master result reporting

## Quick Start

### Prerequisites
- Docker and Docker Compose
- Java 17+
- Node.js 18+
- Maven (or use included Maven wrapper)

### 1. Start Infrastructure Services
```bash
cd preseen-poc
./start-poc.sh
```

This starts PostgreSQL, Kafka, and Zookeeper containers.

### 2. Start Master Service
```bash
cd omni-main-service
./mvnw spring-boot:run
```

### 3. Start Slave Service
```bash
cd omni-action-service
./mvnw spring-boot:run
```

### 4. Start Frontend
```bash
cd frontend/preseen-poc-frontend
npm install
npm run dev
```

### 5. Access the System
Open your browser to `http://localhost:5173`

## Usage

### Normal Workflow Execution
1. Click "Start PoC Workflow" button
2. Watch real-time logs as Node A processes (5 seconds)
3. Observe automatic Node B dispatch and processing (5 seconds)
4. Verify workflow completion in logs

### Chaos Testing Scenarios

#### Slave Crash Recovery
1. Start a workflow
2. When Node A begins processing, kill the Slave service
3. Restart the Slave service
4. Observe idempotent task recovery and completion

#### Master Crash Recovery
1. Start a workflow
2. After Node A completes, kill the Master service
3. Restart the Master service
4. Click "Recover Workflows" to resume from Node B

## API Endpoints

### Master Service (Port 8082)

#### POST /poc/execute
Triggers a new workflow execution.

**Response:**
```json
{
  "executionId": "uuid-string",
  "status": "RUNNING"
}
```

#### POST /poc/recover
Recovers and re-dispatches pending tasks after system restart.

**Response:**
```json
{
  "recoveredTasks": 5,
  "message": "Recovered 5 pending tasks"
}
```

#### WebSocket /ws
Real-time log streaming endpoint for frontend updates.

## Configuration

### Master Service (application.yml)
```yaml
spring:
  datasource:
    url: jdbc:postgresql://localhost:5432/preseen_poc
    username: preseen
    password: preseen123
  kafka:
    bootstrap-servers: localhost:9092
    producer:
      value-serializer: org.springframework.kafka.support.serializer.JsonSerializer
    consumer:
      value-deserializer: org.springframework.kafka.support.serializer.JsonDeserializer

server:
  port: 8082
```

### Slave Service (application.yml)
```yaml
spring:
  datasource:
    url: jdbc:postgresql://localhost:5432/preseen_poc
    username: preseen
    password: preseen123
  kafka:
    bootstrap-servers: localhost:9092
    consumer:
      group-id: omni-action-service
      properties:
        spring.json.trusted.packages: "com.preseen.omniaction.dto,com.preseen.omnimain.dto"

server:
  port: 8081
```

## Key Features

### State Persistence
- All workflow states stored in PostgreSQL
- Atomic database transactions ensure consistency
- Recovery possible from any point of failure

### Event-Driven Architecture
- Kafka enables asynchronous, decoupled communication
- JSON serialization for cross-service message passing
- Consumer groups ensure scalable message processing

### Fault Tolerance
- Idempotency checks prevent duplicate task execution
- Master crash recovery re-dispatches pending tasks
- Slave crash recovery continues from last known state

### Real-time Monitoring
- WebSocket connection provides live execution logs
- Frontend displays workflow progress and system status
- Comprehensive logging at all system levels

## Development

### Project Structure
```
preseen-poc/
├── infrastructure/          # Docker Compose setup
│   ├── docker-compose.yml
│   └── init.sql
├── omni-main-service/       # Master service (Spring Boot)
│   ├── src/main/java/com/preseen/omnimain/
│   └── pom.xml
├── omni-action-service/     # Slave service (Spring Boot)
│   ├── src/main/java/com/preseen/omniaction/
│   └── pom.xml
├── frontend/                # React frontend
│   └── preseen-poc-frontend/
├── start-poc.sh            # Start infrastructure
├── stop-poc.sh             # Stop all services
└── reset-poc.sh            # Reset and clean environment
```

### Management Scripts

#### Start Infrastructure
```bash
./start-poc.sh
```

#### Stop All Services
```bash
./stop-poc.sh
```

#### Reset Environment
```bash
./reset-poc.sh
```

## Testing

### Unit Testing
```bash
# Master Service
cd omni-main-service
./mvnw test

# Slave Service
cd omni-action-service
./mvnw test
```

### Integration Testing
1. Start all services
2. Execute workflow via frontend
3. Verify database state changes
4. Test crash recovery scenarios

### Chaos Testing Checklist
- [ ] Normal workflow execution (Node A → Node B)
- [ ] Slave crash during Node A processing
- [ ] Master crash after Node A completion
- [ ] Recovery mechanism after crashes
- [ ] Idempotency verification
- [ ] Database consistency checks

## Troubleshooting

### Common Issues

#### Kafka Connection Errors
- Ensure Kafka container is running: `docker ps`
- Check Kafka logs: `docker logs preseen-kafka`
- Restart infrastructure: `./reset-poc.sh && ./start-poc.sh`

#### Database Connection Errors
- Verify PostgreSQL container: `docker ps`
- Check database credentials in application.yml
- Ensure database initialization completed

#### Port Conflicts
- Check for processes using ports 5432, 8081, 8082, 9092, 5173
- Kill conflicting processes or change port configurations

#### WebSocket Connection Issues
- Verify Master service is running on port 8082
- Check browser console for connection errors
- Ensure CORS configuration allows frontend origin

### Logs and Debugging

#### View Service Logs
```bash
# Infrastructure logs
docker logs preseen-postgres
docker logs preseen-kafka
docker logs preseen-zookeeper

# Application logs are displayed in terminal where services were started
```

#### Database Inspection
```bash
# Connect to PostgreSQL
docker exec -it preseen-postgres psql -U preseen -d preseen_poc

# Check workflow states
SELECT * FROM omni_executions;
SELECT * FROM omni_execution_data;
SELECT * FROM task_executions;
```

## Performance Considerations

### Scalability
- Slave services can be horizontally scaled using Kafka consumer groups
- Database connection pooling configured for concurrent access
- Kafka partitioning enables parallel task processing

### Resource Requirements
- **Memory**: 2GB minimum for all services
- **CPU**: 2 cores recommended for optimal performance
- **Storage**: 1GB for database and logs

## Security Notes

### Development Environment
- Default credentials are used for simplicity
- No authentication/authorization implemented
- Suitable for PoC and development only

### Production Considerations
- Implement proper authentication and authorization
- Use secure database credentials and connection encryption
- Configure Kafka security (SASL/SSL)
- Add input validation and sanitization
- Implement proper logging and monitoring

## Future Enhancements

### Planned Features
- Complex workflow support (branching, loops, conditions)
- Dynamic node configuration and deployment
- Advanced monitoring and metrics
- Multi-tenant support
- REST API for workflow management
- Workflow versioning and rollback capabilities

### Technical Improvements
- Circuit breaker pattern for external service calls
- Distributed tracing for request correlation
- Advanced retry mechanisms with exponential backoff
- Workflow scheduling and cron-based execution
- Performance optimization and caching strategies

## Contributing

### Development Workflow
1. Create feature branch from main
2. Implement changes with tests
3. Verify all chaos testing scenarios pass
4. Submit pull request with comprehensive description

### Code Standards
- Follow Spring Boot best practices
- Maintain comprehensive logging
- Ensure idempotency for all operations
- Write unit and integration tests
- Document API changes

## License

This is a Proof of Concept implementation for PreSeen architecture validation.

---

**PreSeen PoC Team**  
*Building the future of AI workflow orchestration*
