# PreSeen PoC Testing Guide

## Overview

This comprehensive testing guide covers all aspects of testing the PreSeen PoC system, including unit tests, integration tests, chaos testing, performance testing, and end-to-end validation scenarios.

## Table of Contents

1. [Testing Strategy](#testing-strategy)
2. [Unit Testing](#unit-testing)
3. [Integration Testing](#integration-testing)
4. [Chaos Testing](#chaos-testing)
5. [Performance Testing](#performance-testing)
6. [End-to-End Testing](#end-to-end-testing)
7. [Test Automation](#test-automation)
8. [Test Data Management](#test-data-management)
9. [Continuous Testing](#continuous-testing)

## Testing Strategy

### Testing Pyramid

```
    /\
   /  \     E2E Tests (Few)
  /____\    - Complete workflow scenarios
 /      \   - User acceptance testing
/________\  Integration Tests (Some)
           - Service-to-service communication
           - Database integration
           - Kafka message flow
___________
           Unit Tests (Many)
           - Business logic
           - Service methods
           - Utility functions
```

### Test Categories

#### Functional Testing
- **Unit Tests**: Individual component testing
- **Integration Tests**: Service interaction testing
- **System Tests**: Complete workflow testing
- **Acceptance Tests**: User story validation

#### Non-Functional Testing
- **Performance Tests**: Load and stress testing
- **Reliability Tests**: Fault tolerance and recovery
- **Security Tests**: Authentication and authorization
- **Usability Tests**: User interface validation

#### Specialized Testing
- **Chaos Testing**: Failure scenario simulation
- **Contract Testing**: API contract validation
- **Database Testing**: Data integrity and consistency
- **Message Testing**: Kafka message flow validation

## Unit Testing

### Master Service Unit Tests

#### WorkflowOrchestrationService Tests
```java
// omni-main-service/src/test/java/com/preseen/omnimain/service/WorkflowOrchestrationServiceTest.java
@ExtendWith(MockitoExtension.class)
class WorkflowOrchestrationServiceTest {

    @Mock
    private OmniExecutionRepository executionRepository;
    
    @Mock
    private OmniExecutionDataRepository executionDataRepository;
    
    @Mock
    private KafkaTemplate<String, Object> kafkaTemplate;
    
    @Mock
    private WebSocketService webSocketService;
    
    @InjectMocks
    private WorkflowOrchestrationService workflowService;

    @Test
    void startWorkflow_ShouldCreateExecutionAndDispatchTask() {
        // Given
        String executionId = "test-execution-id";
        
        // When
        String result = workflowService.startWorkflow();
        
        // Then
        assertThat(result).isNotNull();
        verify(executionRepository).save(any(OmniExecution.class));
        verify(executionDataRepository).save(any(OmniExecutionData.class));
        verify(kafkaTemplate).send(eq("preseen-tasks"), any(TaskMessage.class));
        verify(webSocketService, times(3)).sendLog(anyString());
    }

    @Test
    void handleTaskResult_NodeACompletion_ShouldDispatchNodeB() {
        // Given
        TaskResultMessage nodeAResult = new TaskResultMessage(
            "execution-id", "data-id", "NODE_A", "COMPLETED", "result"
        );
        OmniExecutionData nodeAData = new OmniExecutionData();
        nodeAData.setExecutionDataId("data-id");
        
        when(executionDataRepository.findByExecutionDataId("data-id"))
            .thenReturn(nodeAData);
        
        // When
        workflowService.handleTaskResult(objectMapper.writeValueAsString(nodeAResult));
        
        // Then
        verify(executionDataRepository).save(argThat(data -> 
            "COMPLETED".equals(data.getStatus())
        ));
        verify(executionDataRepository).save(argThat(data -> 
            "NODE_B".equals(data.getNodeId()) && "PENDING".equals(data.getStatus())
        ));
        verify(kafkaTemplate).send(eq("preseen-tasks"), any(TaskMessage.class));
    }

    @Test
    void handleTaskResult_NodeBCompletion_ShouldCompleteWorkflow() {
        // Given
        TaskResultMessage nodeBResult = new TaskResultMessage(
            "execution-id", "data-id", "NODE_B", "COMPLETED", "result"
        );
        OmniExecutionData nodeBData = new OmniExecutionData();
        nodeBData.setExecutionDataId("data-id");
        OmniExecution execution = new OmniExecution();
        execution.setExecutionId("execution-id");
        
        when(executionDataRepository.findByExecutionDataId("data-id"))
            .thenReturn(nodeBData);
        when(executionRepository.findByExecutionId("execution-id"))
            .thenReturn(execution);
        
        // When
        workflowService.handleTaskResult(objectMapper.writeValueAsString(nodeBResult));
        
        // Then
        verify(executionRepository).save(argThat(exec -> 
            "SUCCESS".equals(exec.getStatus())
        ));
    }

    @Test
    void recoverPendingWorkflows_ShouldRedispatchPendingTasks() {
        // Given
        List<OmniExecutionData> pendingTasks = Arrays.asList(
            createPendingTask("task1", "NODE_A"),
            createPendingTask("task2", "NODE_B")
        );
        when(executionDataRepository.findByStatus("PENDING"))
            .thenReturn(pendingTasks);
        
        // When
        int recovered = workflowService.recoverPendingWorkflows();
        
        // Then
        assertThat(recovered).isEqualTo(2);
        verify(kafkaTemplate, times(2)).send(eq("preseen-tasks"), any(TaskMessage.class));
    }

    private OmniExecutionData createPendingTask(String dataId, String nodeId) {
        OmniExecutionData task = new OmniExecutionData();
        task.setExecutionDataId(dataId);
        task.setNodeId(nodeId);
        task.setStatus("PENDING");
        return task;
    }
}
```

#### WorkflowController Tests
```java
// omni-main-service/src/test/java/com/preseen/omnimain/controller/WorkflowControllerTest.java
@WebMvcTest(WorkflowController.class)
class WorkflowControllerTest {

    @Autowired
    private MockMvc mockMvc;
    
    @MockBean
    private WorkflowOrchestrationService workflowService;

    @Test
    void executeWorkflow_ShouldReturnExecutionId() throws Exception {
        // Given
        String executionId = "test-execution-id";
        when(workflowService.startWorkflow()).thenReturn(executionId);
        
        // When & Then
        mockMvc.perform(post("/poc/execute")
                .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.executionId").value(executionId))
                .andExpect(jsonPath("$.status").value("RUNNING"));
    }

    @Test
    void recoverWorkflows_ShouldReturnRecoveredCount() throws Exception {
        // Given
        when(workflowService.recoverPendingWorkflows()).thenReturn(5);
        
        // When & Then
        mockMvc.perform(post("/poc/recover")
                .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.recoveredTasks").value(5))
                .andExpect(jsonPath("$.message").value("Recovered 5 pending tasks"));
    }
}
```

### Slave Service Unit Tests

#### TaskProcessingService Tests
```java
// omni-action-service/src/test/java/com/preseen/omniaction/service/TaskProcessingServiceTest.java
@ExtendWith(MockitoExtension.class)
class TaskProcessingServiceTest {

    @Mock
    private TaskExecutionRepository taskExecutionRepository;
    
    @Mock
    private KafkaTemplate<String, String> kafkaTemplate;
    
    @InjectMocks
    private TaskProcessingService taskProcessingService;

    @Test
    void executeTask_NewTask_ShouldProcessAndSendResult() {
        // Given
        TaskMessage task = new TaskMessage("exec-id", "data-id", "NODE_A", "PROCESS");
        when(taskExecutionRepository.existsByExecutionDataId("data-id"))
            .thenReturn(false);
        
        // When
        taskProcessingService.executeTask(task);
        
        // Then
        verify(taskExecutionRepository, times(2)).save(any(TaskExecution.class));
        verify(kafkaTemplate).send(eq("preseen-task-results"), anyString());
    }

    @Test
    void executeTask_DuplicateTask_ShouldSkipProcessing() {
        // Given
        TaskMessage task = new TaskMessage("exec-id", "data-id", "NODE_A", "PROCESS");
        when(taskExecutionRepository.existsByExecutionDataId("data-id"))
            .thenReturn(true);
        
        // When
        taskProcessingService.executeTask(task);
        
        // Then
        verify(taskExecutionRepository, never()).save(any(TaskExecution.class));
        verify(kafkaTemplate, never()).send(anyString(), anyString());
    }

    @Test
    void executeTask_InterruptedException_ShouldMarkAsFailed() {
        // Given
        TaskMessage task = new TaskMessage("exec-id", "data-id", "NODE_A", "PROCESS");
        when(taskExecutionRepository.existsByExecutionDataId("data-id"))
            .thenReturn(false);
        
        // Mock Thread.sleep to throw InterruptedException
        try (MockedStatic<Thread> threadMock = mockStatic(Thread.class)) {
            threadMock.when(() -> Thread.sleep(5000))
                .thenThrow(new InterruptedException("Test interruption"));
            
            // When
            taskProcessingService.executeTask(task);
            
            // Then
            verify(taskExecutionRepository).save(argThat(execution -> 
                "FAILED".equals(execution.getStatus())
            ));
        }
    }
}
```

### Running Unit Tests

```bash
# Run all unit tests for Master service
cd omni-main-service
./mvnw test

# Run specific test class
./mvnw test -Dtest=WorkflowOrchestrationServiceTest

# Run tests with coverage
./mvnw test jacoco:report

# Run all unit tests for Slave service
cd omni-action-service
./mvnw test

# Generate test reports
./mvnw surefire-report:report
```

## Integration Testing

### Database Integration Tests

#### Repository Tests
```java
// omni-main-service/src/test/java/com/preseen/omnimain/repository/OmniExecutionRepositoryTest.java
@DataJpaTest
@TestPropertySource(properties = {
    "spring.datasource.url=jdbc:h2:mem:testdb",
    "spring.jpa.hibernate.ddl-auto=create-drop"
})
class OmniExecutionRepositoryTest {

    @Autowired
    private TestEntityManager entityManager;
    
    @Autowired
    private OmniExecutionRepository executionRepository;

    @Test
    void findByExecutionId_ShouldReturnExecution() {
        // Given
        OmniExecution execution = new OmniExecution();
        execution.setExecutionId("test-id");
        execution.setStatus("RUNNING");
        execution.setCreatedAt(LocalDateTime.now());
        execution.setUpdatedAt(LocalDateTime.now());
        entityManager.persistAndFlush(execution);
        
        // When
        OmniExecution found = executionRepository.findByExecutionId("test-id");
        
        // Then
        assertThat(found).isNotNull();
        assertThat(found.getExecutionId()).isEqualTo("test-id");
        assertThat(found.getStatus()).isEqualTo("RUNNING");
    }

    @Test
    void findByStatus_ShouldReturnMatchingExecutions() {
        // Given
        createExecution("exec1", "RUNNING");
        createExecution("exec2", "SUCCESS");
        createExecution("exec3", "RUNNING");
        
        // When
        List<OmniExecution> runningExecutions = executionRepository.findByStatus("RUNNING");
        
        // Then
        assertThat(runningExecutions).hasSize(2);
        assertThat(runningExecutions)
            .extracting(OmniExecution::getExecutionId)
            .containsExactlyInAnyOrder("exec1", "exec3");
    }

    private void createExecution(String id, String status) {
        OmniExecution execution = new OmniExecution();
        execution.setExecutionId(id);
        execution.setStatus(status);
        execution.setCreatedAt(LocalDateTime.now());
        execution.setUpdatedAt(LocalDateTime.now());
        entityManager.persistAndFlush(execution);
    }
}
```

### Kafka Integration Tests

#### Message Flow Tests
```java
// omni-main-service/src/test/java/com/preseen/omnimain/integration/KafkaIntegrationTest.java
@SpringBootTest
@TestPropertySource(properties = {
    "spring.kafka.bootstrap-servers=${spring.embedded.kafka.brokers}",
    "spring.kafka.consumer.auto-offset-reset=earliest"
})
@EmbeddedKafka(partitions = 1, topics = {"preseen-tasks", "preseen-task-results"})
class KafkaIntegrationTest {

    @Autowired
    private WorkflowOrchestrationService workflowService;
    
    @Autowired
    private KafkaTemplate<String, Object> kafkaTemplate;
    
    @MockBean
    private OmniExecutionRepository executionRepository;
    
    @MockBean
    private OmniExecutionDataRepository executionDataRepository;

    @Test
    void startWorkflow_ShouldSendTaskMessage() throws Exception {
        // Given
        CountDownLatch latch = new CountDownLatch(1);
        AtomicReference<TaskMessage> receivedMessage = new AtomicReference<>();
        
        // Set up consumer to capture sent message
        kafkaTemplate.setConsumerFactory(consumerFactory);
        Consumer<String, TaskMessage> consumer = consumerFactory.createConsumer();
        consumer.subscribe(Collections.singletonList("preseen-tasks"));
        
        // When
        workflowService.startWorkflow();
        
        // Then
        ConsumerRecords<String, TaskMessage> records = consumer.poll(Duration.ofSeconds(5));
        assertThat(records).isNotEmpty();
        
        TaskMessage message = records.iterator().next().value();
        assertThat(message.getNodeId()).isEqualTo("NODE_A");
        assertThat(message.getTaskType()).isEqualTo("PROCESS");
    }

    @Test
    void handleTaskResult_ShouldProcessResultMessage() throws Exception {
        // Given
        TaskResultMessage result = new TaskResultMessage(
            "exec-id", "data-id", "NODE_A", "COMPLETED", "result"
        );
        
        OmniExecutionData mockData = new OmniExecutionData();
        mockData.setExecutionDataId("data-id");
        when(executionDataRepository.findByExecutionDataId("data-id"))
            .thenReturn(mockData);
        
        // When
        kafkaTemplate.send("preseen-task-results", objectMapper.writeValueAsString(result));
        
        // Then
        Thread.sleep(2000); // Wait for async processing
        verify(executionDataRepository).save(argThat(data -> 
            "COMPLETED".equals(data.getStatus())
        ));
    }
}
```

### Service Integration Tests

#### End-to-End Service Tests
```java
// integration-tests/src/test/java/com/preseen/integration/WorkflowIntegrationTest.java
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestPropertySource(properties = {
    "spring.datasource.url=jdbc:h2:mem:integrationdb",
    "spring.kafka.bootstrap-servers=${spring.embedded.kafka.brokers}"
})
@EmbeddedKafka(partitions = 1, topics = {"preseen-tasks", "preseen-task-results"})
class WorkflowIntegrationTest {

    @Autowired
    private TestRestTemplate restTemplate;
    
    @Autowired
    private OmniExecutionRepository executionRepository;
    
    @Autowired
    private OmniExecutionDataRepository executionDataRepository;

    @Test
    void completeWorkflow_ShouldExecuteNodeAAndNodeB() throws Exception {
        // When - Start workflow
        ResponseEntity<Map> response = restTemplate.postForEntity(
            "/poc/execute", null, Map.class
        );
        
        // Then - Verify workflow started
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        String executionId = (String) response.getBody().get("executionId");
        assertThat(executionId).isNotNull();
        
        // Wait for workflow completion
        await().atMost(15, TimeUnit.SECONDS).until(() -> {
            OmniExecution execution = executionRepository.findByExecutionId(executionId);
            return execution != null && "SUCCESS".equals(execution.getStatus());
        });
        
        // Verify final state
        OmniExecution execution = executionRepository.findByExecutionId(executionId);
        assertThat(execution.getStatus()).isEqualTo("SUCCESS");
        
        List<OmniExecutionData> executionData = executionDataRepository
            .findByExecutionIdOrderByCreatedAt(executionId);
        assertThat(executionData).hasSize(2);
        assertThat(executionData.get(0).getNodeId()).isEqualTo("NODE_A");
        assertThat(executionData.get(0).getStatus()).isEqualTo("COMPLETED");
        assertThat(executionData.get(1).getNodeId()).isEqualTo("NODE_B");
        assertThat(executionData.get(1).getStatus()).isEqualTo("COMPLETED");
    }

    @Test
    void recoverWorkflows_ShouldRedispatchPendingTasks() {
        // Given - Create pending tasks
        String executionId = UUID.randomUUID().toString();
        createPendingExecution(executionId, "NODE_A");
        createPendingExecution(executionId, "NODE_B");
        
        // When - Trigger recovery
        ResponseEntity<Map> response = restTemplate.postForEntity(
            "/poc/recover", null, Map.class
        );
        
        // Then - Verify recovery response
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody().get("recoveredTasks")).isEqualTo(2);
    }

    private void createPendingExecution(String executionId, String nodeId) {
        OmniExecutionData data = new OmniExecutionData();
        data.setExecutionDataId(UUID.randomUUID().toString());
        data.setExecutionId(executionId);
        data.setNodeId(nodeId);
        data.setStatus("PENDING");
        data.setCreatedAt(LocalDateTime.now());
        data.setUpdatedAt(LocalDateTime.now());
        executionDataRepository.save(data);
    }
}
```

## Chaos Testing

### Fault Injection Framework

#### Chaos Testing Base Class
```java
// chaos-tests/src/test/java/com/preseen/chaos/ChaosTestBase.java
@SpringBootTest
@TestPropertySource(properties = {
    "spring.datasource.url=jdbc:postgresql://localhost:5432/preseen_poc_test",
    "spring.kafka.bootstrap-servers=localhost:9092"
})
public abstract class ChaosTestBase {

    @Autowired
    protected TestRestTemplate restTemplate;
    
    @Autowired
    protected OmniExecutionRepository executionRepository;
    
    @Autowired
    protected OmniExecutionDataRepository executionDataRepository;
    
    protected DockerClient dockerClient;

    @BeforeEach
    void setUp() {
        dockerClient = DockerClientBuilder.getInstance().build();
    }

    protected String startWorkflow() {
        ResponseEntity<Map> response = restTemplate.postForEntity(
            "/poc/execute", null, Map.class
        );
        return (String) response.getBody().get("executionId");
    }

    protected void killContainer(String containerName) {
        try {
            List<Container> containers = dockerClient.listContainersCmd()
                .withNameFilter(Collections.singletonList(containerName))
                .exec();
            
            if (!containers.isEmpty()) {
                dockerClient.killContainerCmd(containers.get(0).getId()).exec();
            }
        } catch (Exception e) {
            throw new RuntimeException("Failed to kill container: " + containerName, e);
        }
    }

    protected void startContainer(String containerName) {
        try {
            List<Container> containers = dockerClient.listContainersCmd()
                .withShowAll(true)
                .withNameFilter(Collections.singletonList(containerName))
                .exec();
            
            if (!containers.isEmpty()) {
                dockerClient.startContainerCmd(containers.get(0).getId()).exec();
            }
        } catch (Exception e) {
            throw new RuntimeException("Failed to start container: " + containerName, e);
        }
    }

    protected void waitForWorkflowCompletion(String executionId, int timeoutSeconds) {
        await().atMost(timeoutSeconds, TimeUnit.SECONDS).until(() -> {
            OmniExecution execution = executionRepository.findByExecutionId(executionId);
            return execution != null && 
                   ("SUCCESS".equals(execution.getStatus()) || "FAILED".equals(execution.getStatus()));
        });
    }
}
```

#### Slave Crash Test
```java
// chaos-tests/src/test/java/com/preseen/chaos/SlaveCrashTest.java
class SlaveCrashTest extends ChaosTestBase {

    @Test
    void slaveCrashDuringNodeAProcessing_ShouldRecoverAndComplete() {
        // Given - Start workflow
        String executionId = startWorkflow();
        
        // Wait for Node A to start processing
        await().atMost(3, TimeUnit.SECONDS).until(() -> {
            List<OmniExecutionData> data = executionDataRepository
                .findByExecutionIdOrderByCreatedAt(executionId);
            return !data.isEmpty() && "NODE_A".equals(data.get(0).getNodeId());
        });
        
        // When - Kill slave service during processing
        killContainer("omni-action-service");
        
        // Wait a moment, then restart
        Thread.sleep(2000);
        startContainer("omni-action-service");
        
        // Wait for service to be ready
        Thread.sleep(5000);
        
        // Then - Workflow should complete successfully
        waitForWorkflowCompletion(executionId, 20);
        
        OmniExecution execution = executionRepository.findByExecutionId(executionId);
        assertThat(execution.getStatus()).isEqualTo("SUCCESS");
        
        // Verify idempotency - no duplicate processing
        List<TaskExecution> taskExecutions = taskExecutionRepository
            .findByExecutionDataIdContaining(executionId);
        
        // Should have exactly 2 task executions (Node A and Node B)
        assertThat(taskExecutions).hasSize(2);
    }

    @Test
    void multipleSlaveCrashes_ShouldEventuallyComplete() {
        // Given
        String executionId = startWorkflow();
        
        // When - Multiple crash/restart cycles
        for (int i = 0; i < 3; i++) {
            Thread.sleep(1000);
            killContainer("omni-action-service");
            Thread.sleep(2000);
            startContainer("omni-action-service");
            Thread.sleep(3000);
        }
        
        // Then - Should still complete
        waitForWorkflowCompletion(executionId, 30);
        
        OmniExecution execution = executionRepository.findByExecutionId(executionId);
        assertThat(execution.getStatus()).isEqualTo("SUCCESS");
    }
}
```

#### Master Crash Test
```java
// chaos-tests/src/test/java/com/preseen/chaos/MasterCrashTest.java
class MasterCrashTest extends ChaosTestBase {

    @Test
    void masterCrashAfterNodeACompletion_ShouldRecoverWithNodeB() {
        // Given - Start workflow and wait for Node A completion
        String executionId = startWorkflow();
        
        await().atMost(8, TimeUnit.SECONDS).until(() -> {
            List<OmniExecutionData> data = executionDataRepository
                .findByExecutionIdOrderByCreatedAt(executionId);
            return data.size() >= 1 && "COMPLETED".equals(data.get(0).getStatus());
        });
        
        // When - Kill master service
        killContainer("omni-main-service");
        
        // Wait and restart
        Thread.sleep(3000);
        startContainer("omni-main-service");
        Thread.sleep(5000);
        
        // Trigger recovery
        ResponseEntity<Map> recoveryResponse = restTemplate.postForEntity(
            "/poc/recover", null, Map.class
        );
        assertThat(recoveryResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        
        // Then - Workflow should complete
        waitForWorkflowCompletion(executionId, 15);
        
        OmniExecution execution = executionRepository.findByExecutionId(executionId);
        assertThat(execution.getStatus()).isEqualTo("SUCCESS");
        
        // Verify both nodes completed
        List<OmniExecutionData> executionData = executionDataRepository
            .findByExecutionIdOrderByCreatedAt(executionId);
        assertThat(executionData).hasSize(2);
        assertThat(executionData).allMatch(data -> "COMPLETED".equals(data.getStatus()));
    }

    @Test
    void masterCrashDuringWorkflowStart_ShouldRecoverPendingTasks() {
        // Given - Start multiple workflows
        List<String> executionIds = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            executionIds.add(startWorkflow());
            Thread.sleep(100);
        }
        
        // When - Kill master immediately
        Thread.sleep(500);
        killContainer("omni-main-service");
        Thread.sleep(3000);
        startContainer("omni-main-service");
        Thread.sleep(5000);
        
        // Trigger recovery
        ResponseEntity<Map> recoveryResponse = restTemplate.postForEntity(
            "/poc/recover", null, Map.class
        );
        
        // Then - All workflows should eventually complete
        for (String executionId : executionIds) {
            waitForWorkflowCompletion(executionId, 20);
            
            OmniExecution execution = executionRepository.findByExecutionId(executionId);
            assertThat(execution.getStatus()).isEqualTo("SUCCESS");
        }
    }
}
```

#### Infrastructure Failure Tests
```java
// chaos-tests/src/test/java/com/preseen/chaos/InfrastructureFailureTest.java
class InfrastructureFailureTest extends ChaosTestBase {

    @Test
    void kafkaRestart_ShouldResumeMessageProcessing() {
        // Given
        String executionId = startWorkflow();
        
        // When - Restart Kafka during processing
        Thread.sleep(2000);
        killContainer("preseen-kafka");
        Thread.sleep(3000);
        startContainer("preseen-kafka");
        Thread.sleep(10000); // Wait for Kafka to be fully ready
        
        // Then - Workflow should complete
        waitForWorkflowCompletion(executionId, 25);
        
        OmniExecution execution = executionRepository.findByExecutionId(executionId);
        assertThat(execution.getStatus()).isEqualTo("SUCCESS");
    }

    @Test
    void databaseConnectionLoss_ShouldRecoverGracefully() {
        // Given
        String executionId = startWorkflow();
        
        // When - Restart PostgreSQL
        Thread.sleep(1000);
        killContainer("preseen-postgres");
        Thread.sleep(2000);
        startContainer("preseen-postgres");
        Thread.sleep(8000); // Wait for DB to be ready
        
        // Restart services to reconnect to DB
        killContainer("omni-main-service");
        killContainer("omni-action-service");
        Thread.sleep(2000);
        startContainer("omni-main-service");
        startContainer("omni-action-service");
        Thread.sleep(10000);
        
        // Trigger recovery
        restTemplate.postForEntity("/poc/recover", null, Map.class);
        
        // Then - Should recover and complete
        waitForWorkflowCompletion(executionId, 20);
        
        OmniExecution execution = executionRepository.findByExecutionId(executionId);
        assertThat(execution.getStatus()).isEqualTo("SUCCESS");
    }
}
```

### Running Chaos Tests

```bash
# Prerequisites - Start infrastructure
./start-poc.sh

# Run all chaos tests
cd chaos-tests
./mvnw test

# Run specific chaos test category
./mvnw test -Dtest=SlaveCrashTest
./mvnw test -Dtest=MasterCrashTest
./mvnw test -Dtest=InfrastructureFailureTest

# Run with detailed logging
./mvnw test -Dlogging.level.com.preseen=DEBUG

# Generate chaos test report
./mvnw surefire-report:report
```

## Performance Testing

### Load Testing with JMeter

#### Workflow Load Test Plan
```xml
<!-- performance-tests/workflow-load-test.jmx -->
<?xml version="1.0" encoding="UTF-8"?>
<jmeterTestPlan version="1.2">
  <hashTree>
    <TestPlan guiclass="TestPlanGui" testclass="TestPlan" testname="PreSeen Workflow Load Test">
      <elementProp name="TestPlan.arguments" elementType="Arguments" guiclass="ArgumentsPanel">
        <collectionProp name="Arguments.arguments"/>
      </elementProp>
      <stringProp name="TestPlan.user_define_classpath"></stringProp>
      <boolProp name="TestPlan.serialize_threadgroups">false</boolProp>
      <boolProp name="TestPlan.functional_mode">false</boolProp>
    </TestPlan>
    <hashTree>
      <ThreadGroup guiclass="ThreadGroupGui" testclass="ThreadGroup" testname="Workflow Execution Load">
        <stringProp name="ThreadGroup.on_sample_error">continue</stringProp>
        <elementProp name="ThreadGroup.main_controller" elementType="LoopController">
          <boolProp name="LoopController.continue_forever">false</boolProp>
          <stringProp name="LoopController.loops">10</stringProp>
        </elementProp>
        <stringProp name="ThreadGroup.num_threads">50</stringProp>
        <stringProp name="ThreadGroup.ramp_time">30</stringProp>
      </ThreadGroup>
      <hashTree>
        <HTTPSamplerProxy guiclass="HttpTestSampleGui" testclass="HTTPSamplerProxy" testname="Start Workflow">
          <elementProp name="HTTPsampler.Arguments" elementType="Arguments">
            <collectionProp name="Arguments.arguments"/>
          </elementProp>
          <stringProp name="HTTPSampler.domain">localhost</stringProp>
          <stringProp name="HTTPSampler.port">8082</stringProp>
          <stringProp name="HTTPSampler.path">/poc/execute</stringProp>
          <stringProp name="HTTPSampler.method">POST</stringProp>
          <boolProp name="HTTPSampler.use_keepalive">true</boolProp>
        </HTTPSamplerProxy>
        <hashTree>
          <JSONPostProcessor guiclass="JSONPostProcessorGui" testclass="JSONPostProcessor" testname="Extract Execution ID">
            <stringProp name="JSONPostProcessor.referenceNames">executionId</stringProp>
            <stringProp name="JSONPostProcessor.jsonPathExprs">$.executionId</stringProp>
          </JSONPostProcessor>
        </hashTree>
        
        <ConstantTimer guiclass="ConstantTimerGui" testclass="ConstantTimer" testname="Wait for Completion">
          <stringProp name="ConstantTimer.delay">12000</stringProp>
        </ConstantTimer>
        
        <JDBCSampler guiclass="TestBeanGUI" testclass="JDBCSampler" testname="Verify Workflow Completion">
          <stringProp name="dataSource">postgres</stringProp>
          <stringProp name="query">SELECT status FROM omni_executions WHERE execution_id = '${executionId}'</stringProp>
          <stringProp name="queryArguments"></stringProp>
          <stringProp name="queryType">Select Statement</stringProp>
          <stringProp name="resultVariable">workflowStatus</stringProp>
        </JDBCSampler>
      </hashTree>
      
      <JDBCDataSource guiclass="TestBeanGUI" testclass="JDBCDataSource" testname="PostgreSQL Connection">
        <stringProp name="dataSource">postgres</stringProp>
        <stringProp name="poolMax">10</stringProp>
        <stringProp name="timeout">10000</stringProp>
        <stringProp name="trimInterval">60000</stringProp>
        <boolProp name="autocommit">true</boolProp>
        <stringProp name="transactionIsolation">DEFAULT</stringProp>
        <boolProp name="keepAlive">true</boolProp>
        <stringProp name="connectionAge">5000</stringProp>
        <stringProp name="checkQuery">SELECT 1</stringProp>
        <stringProp name="dbUrl">jdbc:postgresql://localhost:5432/preseen_poc</stringProp>
        <stringProp name="driver">org.postgresql.Driver</stringProp>
        <stringProp name="username">preseen</stringProp>
        <stringProp name="password">preseen123</stringProp>
      </JDBCDataSource>
    </hashTree>
  </hashTree>
</jmeterTestPlan>
```

#### Performance Test Execution
```bash
# Install JMeter
wget https://downloads.apache.org//jmeter/binaries/apache-jmeter-5.5.tgz
tar -xzf apache-jmeter-5.5.tgz

# Run load test
cd apache-jmeter-5.5/bin
./jmeter -n -t ../../performance-tests/workflow-load-test.jmx -l results.jtl

# Generate HTML report
./jmeter -g results.jtl -o performance-report/

# View results
open performance-report/index.html
```

### Stress Testing with Gatling

#### Gatling Stress Test
```scala
// performance-tests/src/test/scala/WorkflowStressTest.scala
import io.gatling.core.Predef._
import io.gatling.http.Predef._
import scala.concurrent.duration._

class WorkflowStressTest extends Simulation {

  val httpProtocol = http
    .baseUrl("http://localhost:8082")
    .acceptHeader("application/json")
    .contentTypeHeader("application/json")

  val workflowExecution = scenario("Workflow Execution Stress Test")
    .exec(
      http("Start Workflow")
        .post("/poc/execute")
        .check(status.is(200))
        .check(jsonPath("$.executionId").saveAs("executionId"))
    )
    .pause(12.seconds) // Wait for workflow completion
    .exec(
      http("Verify Completion")
        .get("/actuator/health")
        .check(status.is(200))
    )

  val recoveryTest = scenario("Recovery Stress Test")
    .exec(
      http("Trigger Recovery")
        .post("/poc/recover")
        .check(status.is(200))
        .check(jsonPath("$.recoveredTasks").saveAs("recoveredCount"))
    )

  setUp(
    workflowExecution.inject(
      rampUsers(100) during (60.seconds),
      constantUsersPerSec(10) during (120.seconds)
    ),
    recoveryTest.inject(
      rampUsers(5) during (30.seconds)
    )
  ).protocols(httpProtocol)
   .maxDuration(300.seconds)
   .assertions(
     global.responseTime.max.lt(5000),
     global.successfulRequests.percent.gt(95)
   )
}
```

### Memory and Resource Testing

#### Memory Leak Detection
```java
// performance-tests/src/test/java/MemoryLeakTest.java
@SpringBootTest
class MemoryLeakTest {

    @Autowired
    private TestRestTemplate restTemplate;

    @Test
    void continuousWorkflowExecution_ShouldNotLeakMemory() {
        // Get initial memory usage
        Runtime runtime = Runtime.getRuntime();
        long initialMemory = runtime.totalMemory() - runtime.freeMemory();
        
        // Execute many workflows
        for (int i = 0; i < 1000; i++) {
            restTemplate.postForEntity("/poc/execute", null, Map.class);
            
            if (i % 100 == 0) {
                System.gc(); // Suggest garbage collection
                Thread.sleep(1000);
                
                long currentMemory = runtime.totalMemory() - runtime.freeMemory();
                long memoryIncrease = currentMemory - initialMemory;
                
                // Memory increase should be reasonable
                assertThat(memoryIncrease).isLessThan(100 * 1024 * 1024); // 100MB
                
                System.out.printf("Iteration %d: Memory usage: %d MB%n", 
                    i, currentMemory / (1024 * 1024));
            }
        }
    }

    @Test
    void databaseConnectionPooling_ShouldNotExhaustConnections() {
        // Execute concurrent requests
        List<CompletableFuture<Void>> futures = new ArrayList<>();
        
        for (int i = 0; i < 200; i++) {
            CompletableFuture<Void> future = CompletableFuture.runAsync(() -> {
                restTemplate.postForEntity("/poc/execute", null, Map.class);
            });
            futures.add(future);
        }
        
        // Wait for all requests to complete
        CompletableFuture.allOf(futures.toArray(new CompletableFuture[0]))
            .join();
        
        // Verify system is still responsive
        ResponseEntity<Map> response = restTemplate.getForEntity(
            "/actuator/health", Map.class
        );
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
    }
}
```

## End-to-End Testing

### Frontend E2E Tests with Playwright

#### Workflow UI Tests
```javascript
// e2e-tests/tests/workflow.spec.js
const { test, expect } = require('@playwright/test');

test.describe('PreSeen PoC Workflow Tests', () => {
  test.beforeEach(async ({ page }) => {
    await page.goto('http://localhost:5173');
  });

  test('should display system architecture', async ({ page }) => {
    await expect(page.locator('h1')).toContainText('PreSeen PoC - Workflow Orchestration');
    await expect(page.locator('text=Master Service')).toBeVisible();
    await expect(page.locator('text=Slave Service')).toBeVisible();
    await expect(page.locator('text=Infrastructure')).toBeVisible();
  });

  test('should show WebSocket connection status', async ({ page }) => {
    await expect(page.locator('text=WebSocket Status:')).toBeVisible();
    await expect(page.locator('text=Connected')).toBeVisible();
  });

  test('should execute workflow successfully', async ({ page }) => {
    // Click start workflow button
    await page.click('button:has-text("Start PoC Workflow")');
    
    // Wait for workflow to start
    await expect(page.locator('text=Triggering workflow execution')).toBeVisible();
    await expect(page.locator('text=Workflow started with execution ID')).toBeVisible();
    
    // Wait for Node A completion
    await expect(page.locator('text=Received result for NODE_A - Status: COMPLETED')).toBeVisible({ timeout: 10000 });
    
    // Wait for Node B dispatch
    await expect(page.locator('text=Node A completed, dispatched Node B')).toBeVisible();
    
    // Wait for workflow completion
    await expect(page.locator('text=Workflow completed successfully')).toBeVisible({ timeout: 15000 });
  });

  test('should clear logs when clear button clicked', async ({ page }) => {
    // Start a workflow to generate logs
    await page.click('button:has-text("Start PoC Workflow")');
    await expect(page.locator('text=Triggering workflow execution')).toBeVisible();
    
    // Clear logs
    await page.click('button:has-text("Clear Logs")');
    
    // Verify logs are cleared
    await expect(page.locator('text=No logs yet')).toBeVisible();
  });

  test('should trigger recovery', async ({ page }) => {
    // Click recovery button
    await page.click('button:has-text("Recover Workflows")');
    
    // Wait for recovery message
    await expect(page.locator('text=Found')).toBeVisible();
    await expect(page.locator('text=pending tasks for recovery')).toBeVisible();
  });

  test('should handle multiple concurrent workflows', async ({ page }) => {
    // Start multiple workflows quickly
    for (let i = 0; i < 3; i++) {
      await page.click('button:has-text("Start PoC Workflow")');
      await page.waitForTimeout(500);
    }
    
    // Wait for all workflows to complete
    await expect(page.locator('text=Workflow completed successfully')).toHaveCount(3, { timeout: 30000 });
  });
});

test.describe('Error Handling Tests', () => {
  test('should handle service unavailable gracefully', async ({ page }) => {
    // Mock service unavailable
    await page.route('**/poc/execute', route => {
      route.fulfill({
        status: 503,
        contentType: 'application/json',
        body: JSON.stringify({ error: 'Service Unavailable' })
      });
    });
    
    await page.goto('http://localhost:5173');
    await page.click('button:has-text("Start PoC Workflow")');
    
    // Should show error in logs
    await expect(page.locator('text=Error')).toBeVisible();
  });

  test('should reconnect WebSocket on connection loss', async ({ page }) => {
    await page.goto('http://localhost:5173');
    
    // Verify initial connection
    await expect(page.locator('text=Connected')).toBeVisible();
    
    // Simulate connection loss and recovery
    await page.evaluate(() => {
      window.stompClient.disconnect();
    });
    
    // Should attempt to reconnect
    await expect(page.locator('text=Connected')).toBeVisible({ timeout: 10000 });
  });
});
```

#### Running E2E Tests
```bash
# Install Playwright
npm install -D @playwright/test

# Install browsers
npx playwright install

# Run E2E tests
npx playwright test

# Run with UI
npx playwright test --ui

# Generate test report
npx playwright show-report
```

### API Contract Testing

#### Contract Tests with Pact
```java
// contract-tests/src/test/java/WorkflowApiContractTest.java
@ExtendWith(PactConsumerTestExt.class)
@PactTestFor(providerName = "omni-main-service")
class WorkflowApiContractTest {

    @Pact(consumer = "workflow-client")
    public RequestResponsePact executeWorkflowPact(PactDslWithProvider builder) {
        return builder
            .given("service is healthy")
            .uponReceiving("a request to execute workflow")
            .path("/poc/execute")
            .method("POST")
            .willRespondWith()
            .status(200)
            .headers(Map.of("Content-Type", "application/json"))
            .body(new PactDslJsonBody()
                .stringType("executionId")
                .stringValue("status", "RUNNING")
            )
            .toPact();
    }

    @Test
    @PactTestFor(pactMethod = "executeWorkflowPact")
    void testExecuteWorkflow(MockServer mockServer) {
        RestTemplate restTemplate = new RestTemplate();
        
        ResponseEntity<Map> response = restTemplate.postForEntity(
            mockServer.getUrl() + "/poc/execute", 
            null, 
            Map.class
        );
        
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).containsKeys("executionId", "status");
        assertThat(response.getBody().get("status")).isEqualTo("RUNNING");
    }

    @Pact(consumer = "workflow-client")
    public RequestResponsePact recoverWorkflowsPact(PactDslWithProvider builder) {
        return builder
            .given("there are pending workflows")
            .uponReceiving("a request to recover workflows")
            .path("/poc/recover")
            .method("POST")
            .willRespondWith()
            .status(200)
            .headers(Map.of("Content-Type", "application/json"))
            .body(new PactDslJsonBody()
                .numberType("recoveredTasks")
                .stringType("message")
            )
            .toPact();
    }

    @Test
    @PactTestFor(pactMethod = "recoverWorkflowsPact")
    void testRecoverWorkflows(MockServer mockServer) {
        RestTemplate restTemplate = new RestTemplate();
        
        ResponseEntity<Map> response = restTemplate.postForEntity(
            mockServer.getUrl() + "/poc/recover", 
            null, 
            Map.class
        );
        
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).containsKeys("recoveredTasks", "message");
    }
}
```

## Test Automation

### CI/CD Pipeline Testing

#### GitHub Actions Workflow
```yaml
# .github/workflows/test.yml
name: PreSeen PoC Test Suite

on:
  push:
    branches: [ main, develop ]
  pull_request:
    branches: [ main ]

jobs:
  unit-tests:
    runs-on: ubuntu-latest
    
    steps:
    - uses: actions/checkout@v3
    
    - name: Set up JDK 17
      uses: actions/setup-java@v3
      with:
        java-version: '17'
        distribution: 'temurin'
    
    - name: Cache Maven dependencies
      uses: actions/cache@v3
      with:
        path: ~/.m2
        key: ${{ runner.os }}-m2-${{ hashFiles('**/pom.xml') }}
    
    - name: Run Master Service Unit Tests
      run: |
        cd omni-main-service
        ./mvnw test
    
    - name: Run Slave Service Unit Tests
      run: |
        cd omni-action-service
        ./mvnw test
    
    - name: Upload Test Results
      uses: actions/upload-artifact@v3
      if: always()
      with:
        name: unit-test-results
        path: |
          omni-main-service/target/surefire-reports/
          omni-action-service/target/surefire-reports/

  integration-tests:
    runs-on: ubuntu-latest
    needs: unit-tests
    
    services:
      postgres:
        image: postgres:15
        env:
          POSTGRES_DB: preseen_poc_test
          POSTGRES_USER: preseen
          POSTGRES_PASSWORD: preseen123
        options: >-
          --health-cmd pg_isready
          --health-interval 10s
          --health-timeout 5s
          --health-retries 5
        ports:
          - 5432:5432
      
      kafka:
        image: confluentinc/cp-kafka:7.4.0
        env:
          KAFKA_BROKER_ID: 1
          KAFKA_ZOOKEEPER_CONNECT: zookeeper:2181
          KAFKA_ADVERTISED_LISTENERS: PLAINTEXT://localhost:9092
          KAFKA_OFFSETS_TOPIC_REPLICATION_FACTOR: 1
        ports:
          - 9092:9092
    
    steps:
    - uses: actions/checkout@v3
    
    - name: Set up JDK 17
      uses: actions/setup-java@v3
      with:
        java-version: '17'
        distribution: 'temurin'
    
    - name: Run Integration Tests
      run: |
        cd integration-tests
        ./mvnw test -Dspring.profiles.active=ci
      env:
        DATABASE_URL: jdbc:postgresql://localhost:5432/preseen_poc_test
        KAFKA_BOOTSTRAP_SERVERS: localhost:9092

  e2e-tests:
    runs-on: ubuntu-latest
    needs: integration-tests
    
    steps:
    - uses: actions/checkout@v3
    
    - name: Set up Node.js
      uses: actions/setup-node@v3
      with:
        node-version: '18'
        cache: 'npm'
        cache-dependency-path: frontend/preseen-poc-frontend/package-lock.json
    
    - name: Start Infrastructure
      run: |
        docker-compose -f infrastructure/docker-compose.yml up -d
        sleep 30
    
    - name: Start Backend Services
      run: |
        cd omni-main-service && ./mvnw spring-boot:run &
        cd omni-action-service && ./mvnw spring-boot:run &
        sleep 30
    
    - name: Start Frontend
      run: |
        cd frontend/preseen-poc-frontend
        npm ci
        npm run build
        npm run preview &
        sleep 10
    
    - name: Install Playwright
      run: |
        cd e2e-tests
        npm ci
        npx playwright install
    
    - name: Run E2E Tests
      run: |
        cd e2e-tests
        npx playwright test
    
    - name: Upload E2E Test Results
      uses: actions/upload-artifact@v3
      if: always()
      with:
        name: e2e-test-results
        path: e2e-tests/test-results/

  chaos-tests:
    runs-on: ubuntu-latest
    needs: integration-tests
    if: github.ref == 'refs/heads/main'
    
    steps:
    - uses: actions/checkout@v3
    
    - name: Set up JDK 17
      uses: actions/setup-java@v3
      with:
        java-version: '17'
        distribution: 'temurin'
    
    - name: Start Full System
      run: |
        ./start-poc.sh
        sleep 60
    
    - name: Run Chaos Tests
      run: |
        cd chaos-tests
        ./mvnw test -Dtest=SlaveCrashTest,MasterCrashTest
    
    - name: Upload Chaos Test Results
      uses: actions/upload-artifact@v3
      if: always()
      with:
        name: chaos-test-results
        path: chaos-tests/target/surefire-reports/

  performance-tests:
    runs-on: ubuntu-latest
    needs: integration-tests
    if: github.ref == 'refs/heads/main'
    
    steps:
    - uses: actions/checkout@v3
    
    - name: Set up JMeter
      run: |
        wget https://downloads.apache.org//jmeter/binaries/apache-jmeter-5.5.tgz
        tar -xzf apache-jmeter-5.5.tgz
    
    - name: Start System
      run: |
        ./start-poc.sh
        sleep 60
    
    - name: Run Performance Tests
      run: |
        cd apache-jmeter-5.5/bin
        ./jmeter -n -t ../../performance-tests/workflow-load-test.jmx -l results.jtl
        ./jmeter -g results.jtl -o performance-report/
    
    - name: Upload Performance Results
      uses: actions/upload-artifact@v3
      with:
        name: performance-test-results
        path: apache-jmeter-5.5/bin/performance-report/
```

### Test Data Management

#### Test Data Factory
```java
// test-utils/src/main/java/com/preseen/testutils/TestDataFactory.java
@Component
public class TestDataFactory {

    public OmniExecution createExecution(String executionId, String status) {
        OmniExecution execution = new OmniExecution();
        execution.setExecutionId(executionId != null ? executionId : UUID.randomUUID().toString());
        execution.setStatus(status != null ? status : "RUNNING");
        execution.setCreatedAt(LocalDateTime.now());
        execution.setUpdatedAt(LocalDateTime.now());
        return execution;
    }

    public OmniExecutionData createExecutionData(String executionId, String nodeId, String status) {
        OmniExecutionData data = new OmniExecutionData();
        data.setExecutionDataId(UUID.randomUUID().toString());
        data.setExecutionId(executionId);
        data.setNodeId(nodeId);
        data.setStatus(status);
        data.setCreatedAt(LocalDateTime.now());
        data.setUpdatedAt(LocalDateTime.now());
        return data;
    }

    public TaskMessage createTaskMessage(String executionId, String nodeId) {
        return new TaskMessage(
            executionId,
            UUID.randomUUID().toString(),
            nodeId,
            "PROCESS"
        );
    }

    public TaskResultMessage createTaskResult(String executionId, String nodeId, String status) {
        return new TaskResultMessage(
            executionId,
            UUID.randomUUID().toString(),
            nodeId,
            status,
            "Test result data"
        );
    }

    public List<OmniExecution> createMultipleExecutions(int count, String status) {
        return IntStream.range(0, count)
            .mapToObj(i -> createExecution(null, status))
            .collect(Collectors.toList());
    }

    public WorkflowTestScenario createCompleteWorkflowScenario() {
        String executionId = UUID.randomUUID().toString();
        
        return WorkflowTestScenario.builder()
            .execution(createExecution(executionId, "RUNNING"))
            .nodeAData(createExecutionData(executionId, "NODE_A", "PENDING"))
            .nodeBData(createExecutionData(executionId, "NODE_B", "PENDING"))
            .nodeATask(createTaskMessage(executionId, "NODE_A"))
            .nodeBTask(createTaskMessage(executionId, "NODE_B"))
            .nodeAResult(createTaskResult(executionId, "NODE_A", "COMPLETED"))
            .nodeBResult(createTaskResult(executionId, "NODE_B", "COMPLETED"))
            .build();
    }

    @Data
    @Builder
    public static class WorkflowTestScenario {
        private OmniExecution execution;
        private OmniExecutionData nodeAData;
        private OmniExecutionData nodeBData;
        private TaskMessage nodeATask;
        private TaskMessage nodeBTask;
        private TaskResultMessage nodeAResult;
        private TaskResultMessage nodeBResult;
    }
}
```

#### Database Test Configuration
```java
// test-utils/src/main/java/com/preseen/testutils/TestDatabaseConfig.java
@TestConfiguration
public class TestDatabaseConfig {

    @Bean
    @Primary
    public DataSource testDataSource() {
        HikariConfig config = new HikariConfig();
        config.setJdbcUrl("jdbc:h2:mem:testdb;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE");
        config.setDriverClassName("org.h2.Driver");
        config.setUsername("sa");
        config.setPassword("");
        config.setMaximumPoolSize(5);
        return new HikariDataSource(config);
    }

    @Bean
    public TestDatabaseCleaner testDatabaseCleaner(JdbcTemplate jdbcTemplate) {
        return new TestDatabaseCleaner(jdbcTemplate);
    }

    @Component
    public static class TestDatabaseCleaner {
        private final JdbcTemplate jdbcTemplate;

        public TestDatabaseCleaner(JdbcTemplate jdbcTemplate) {
            this.jdbcTemplate = jdbcTemplate;
        }

        public void cleanDatabase() {
            jdbcTemplate.execute("DELETE FROM task_executions");
            jdbcTemplate.execute("DELETE FROM omni_execution_data");
            jdbcTemplate.execute("DELETE FROM omni_executions");
        }

        public void resetSequences() {
            jdbcTemplate.execute("ALTER SEQUENCE task_executions_id_seq RESTART WITH 1");
        }
    }
}
```

## Continuous Testing

### Test Metrics and Reporting

#### Test Coverage Configuration
```xml
<!-- pom.xml - JaCoCo configuration -->
<plugin>
    <groupId>org.jacoco</groupId>
    <artifactId>jacoco-maven-plugin</artifactId>
    <version>0.8.8</version>
    <executions>
        <execution>
            <goals>
                <goal>prepare-agent</goal>
            </goals>
        </execution>
        <execution>
            <id>report</id>
            <phase>test</phase>
            <goals>
                <goal>report</goal>
            </goals>
        </execution>
        <execution>
            <id>check</id>
            <goals>
                <goal>check</goal>
            </goals>
            <configuration>
                <rules>
                    <rule>
                        <element>PACKAGE</element>
                        <limits>
                            <limit>
                                <counter>LINE</counter>
                                <value>COVEREDRATIO</value>
                                <minimum>0.80</minimum>
                            </limit>
                        </limits>
                    </rule>
                </rules>
            </configuration>
        </execution>
    </executions>
</plugin>
```

#### Test Quality Gates
```bash
#!/bin/bash
# scripts/quality-gate.sh

echo "Running PreSeen PoC Quality Gates..."

# Unit test coverage threshold
COVERAGE_THRESHOLD=80

# Run tests and generate coverage
cd omni-main-service
./mvnw clean test jacoco:report
MAIN_COVERAGE=$(grep -o 'Total.*[0-9]\+%' target/site/jacoco/index.html | grep -o '[0-9]\+' | tail -1)

cd ../omni-action-service
./mvnw clean test jacoco:report
ACTION_COVERAGE=$(grep -o 'Total.*[0-9]\+%' target/site/jacoco/index.html | grep -o '[0-9]\+' | tail -1)

# Check coverage thresholds
if [ "$MAIN_COVERAGE" -lt "$COVERAGE_THRESHOLD" ]; then
    echo "❌ Main service coverage ($MAIN_COVERAGE%) below threshold ($COVERAGE_THRESHOLD%)"
    exit 1
fi

if [ "$ACTION_COVERAGE" -lt "$COVERAGE_THRESHOLD" ]; then
    echo "❌ Action service coverage ($ACTION_COVERAGE%) below threshold ($COVERAGE_THRESHOLD%)"
    exit 1
fi

echo "✅ Coverage requirements met:"
echo "  - Main service: $MAIN_COVERAGE%"
echo "  - Action service: $ACTION_COVERAGE%"

# Run integration tests
cd ../integration-tests
./mvnw test
if [ $? -ne 0 ]; then
    echo "❌ Integration tests failed"
    exit 1
fi

echo "✅ All quality gates passed"
```

### Test Environment Management

#### Docker Test Environment
```yaml
# docker-compose.test.yml
version: '3.8'

services:
  postgres-test:
    image: postgres:15
    environment:
      POSTGRES_DB: preseen_poc_test
      POSTGRES_USER: preseen
      POSTGRES_PASSWORD: preseen123
    ports:
      - "5433:5432"
    volumes:
      - ./infrastructure/init.sql:/docker-entrypoint-initdb.d/init.sql
    tmpfs:
      - /var/lib/postgresql/data

  kafka-test:
    image: confluentinc/cp-kafka:7.4.0
    depends_on:
      - zookeeper-test
    environment:
      KAFKA_BROKER_ID: 1
      KAFKA_ZOOKEEPER_CONNECT: zookeeper-test:2181
      KAFKA_ADVERTISED_LISTENERS: PLAINTEXT://localhost:9093
      KAFKA_OFFSETS_TOPIC_REPLICATION_FACTOR: 1
    ports:
      - "9093:9092"

  zookeeper-test:
    image: confluentinc/cp-zookeeper:7.4.0
    environment:
      ZOOKEEPER_CLIENT_PORT: 2181
      ZOOKEEPER_TICK_TIME: 2000
    tmpfs:
      - /var/lib/zookeeper/data
      - /var/lib/zookeeper/log
```

#### Test Environment Scripts
```bash
#!/bin/bash
# scripts/test-env.sh

case "$1" in
    start)
        echo "Starting test environment..."
        docker-compose -f docker-compose.test.yml up -d
        sleep 30
        echo "Test environment ready"
        ;;
    stop)
        echo "Stopping test environment..."
        docker-compose -f docker-compose.test.yml down
        ;;
    reset)
        echo "Resetting test environment..."
        docker-compose -f docker-compose.test.yml down -v
        docker-compose -f docker-compose.test.yml up -d
        sleep 30
        ;;
    *)
        echo "Usage: $0 {start|stop|reset}"
        exit 1
        ;;
esac
```

---

This comprehensive testing guide provides complete coverage of all testing aspects for the PreSeen PoC system, from unit tests to chaos testing and performance validation.
