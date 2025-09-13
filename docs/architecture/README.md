# PreSeen PoC Architecture Documentation

## Overview

The PreSeen PoC implements a database-centric, event-driven Master-Slave workflow orchestration system designed to demonstrate fault-tolerant workflow execution with state recovery capabilities. This document provides comprehensive architectural details, design decisions, and implementation patterns.

## System Architecture

### High-Level Architecture

```
┌─────────────────────────────────────────────────────────────────┐
│                        PreSeen PoC System                      │
├─────────────────────────────────────────────────────────────────┤
│                                                                 │
│  ┌─────────────┐    ┌──────────────────┐    ┌─────────────────┐ │
│  │   Frontend  │    │  Master Service  │    │  Slave Service  │ │
│  │             │◄──►│                  │◄──►│                 │ │
│  │ React + WS  │    │ OmniMainService  │    │OmniActionService│ │
│  │ Port 5173   │    │    Port 8082     │    │   Port 8081     │ │
│  └─────────────┘    └──────────────────┘    └─────────────────┘ │
│         │                       │                        │      │
│         │                       ▼                        ▼      │
│         │            ┌─────────────────┐    ┌─────────────────┐ │
│         │            │   PostgreSQL    │    │     Kafka       │ │
│         │            │   Port 5432     │    │   Port 9092     │ │
│         │            │                 │    │                 │ │
│         │            │ State Storage   │    │ Message Broker  │ │
│         │            └─────────────────┘    └─────────────────┘ │
│         │                       ▲                        ▲      │
│         └───────────────────────┼────────────────────────┘      │
│                                 │                               │
│                    ┌─────────────────┐                          │
│                    │   Zookeeper     │                          │
│                    │   Port 2181     │                          │
│                    │                 │                          │
│                    │ Kafka Coord.    │                          │
│                    └─────────────────┘                          │
└─────────────────────────────────────────────────────────────────┘
```

## Component Design

### Master Service (OmniMainService)

**Responsibilities:**
- Workflow orchestration and state management
- Task dispatch to Slave services via Kafka
- Result processing and workflow progression
- Recovery of interrupted workflows
- Real-time communication with frontend

**Key Components:**
- WorkflowOrchestrationService: Core orchestration logic
- WorkflowController: REST API endpoints
- WebSocketService: Real-time frontend communication

### Slave Service (OmniActionService)

**Responsibilities:**
- Task consumption from Kafka
- Task execution with idempotency guarantees
- Result reporting back to Master
- Fault-tolerant processing

**Key Components:**
- TaskProcessingService: Task execution and result reporting
- TaskExecutionRepository: Idempotency tracking

### Database Design

**Tables:**
- `omni_executions`: Overall workflow state tracking
- `omni_execution_data`: Individual node execution state
- `task_executions`: Idempotency enforcement for Slave service

### Message Flow

**Kafka Topics:**
- `preseen-tasks`: Master → Slave task dispatch
- `preseen-task-results`: Slave → Master result reporting

## Fault Tolerance

### Master Service Recovery
- Detects incomplete workflows on restart
- Re-dispatches PENDING tasks via recovery API
- Maintains workflow state consistency

### Slave Service Recovery
- Idempotency checks prevent duplicate processing
- Kafka message retention ensures no task loss
- Automatic reconnection and processing resumption

### Infrastructure Resilience
- Database connection pooling with reconnection
- Kafka producer retries and consumer group rebalancing
- Circuit breaker patterns for external dependencies

## Design Patterns

### Architectural Patterns
- **Event-Driven Architecture**: Kafka-based messaging for loose coupling
- **Database-Centric Architecture**: PostgreSQL as single source of truth
- **Master-Slave Pattern**: Clear separation between orchestration and execution

### Implementation Patterns
- **Transactional Outbox Pattern**: Atomic state updates with message dispatch
- **Idempotent Consumer Pattern**: Duplicate message handling
- **Observer Pattern**: WebSocket real-time updates

## Performance Characteristics

### Throughput
- Single workflow: ~10 seconds (5s per node)
- Concurrent workflows: Limited by database connections
- Message processing: 10,000+ messages/second via Kafka

### Resource Usage
- Master Service: 256MB-512MB memory, low CPU
- Slave Service: 128MB-256MB memory per instance
- Database: 512MB-2GB memory depending on load
- Kafka: 512MB-1GB memory for message buffering

## Security Considerations

### Current State (PoC)
- No authentication implemented
- Open access suitable for development/demo only

### Production Requirements
- JWT-based authentication
- Database access controls and encryption
- Kafka SASL/SSL security
- Network security and TLS encryption

## Scalability

### Horizontal Scaling
- **Slave Services**: Naturally scalable via Kafka consumer groups
- **Master Services**: Requires distributed coordination for multiple instances
- **Database**: Read replicas and connection pooling
- **Kafka**: Partition scaling for increased throughput

### Vertical Scaling
- Resource allocation based on workload characteristics
- Memory scaling for concurrent workflow support
- CPU scaling for processing-intensive tasks

## Future Architecture

### Planned Enhancements
- Complex workflow support (branching, loops, conditions)
- Multi-tenant architecture with tenant isolation
- Microservices decomposition for better scalability
- Event sourcing for complete audit trails
- CQRS for optimized read/write operations

### Technology Evolution
- Container orchestration with Kubernetes
- Service mesh for advanced networking
- Observability stack (tracing, metrics, logging)
- API evolution with GraphQL support

---

This architecture provides a solid foundation for building scalable, fault-tolerant workflow orchestration systems while maintaining simplicity and demonstrating core concepts effectively.
