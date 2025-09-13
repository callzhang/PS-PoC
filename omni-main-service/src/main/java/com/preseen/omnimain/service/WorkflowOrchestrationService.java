package com.preseen.omnimain.service;

import com.preseen.omnimain.dto.TaskMessage;
import com.preseen.omnimain.dto.TaskResultMessage;
import com.preseen.omnimain.entity.OmniExecution;
import com.preseen.omnimain.entity.OmniExecutionData;
import com.preseen.omnimain.repository.OmniExecutionRepository;
import com.preseen.omnimain.repository.OmniExecutionDataRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@Service
public class WorkflowOrchestrationService {

    private static final Logger logger = LoggerFactory.getLogger(WorkflowOrchestrationService.class);

    @Autowired
    private OmniExecutionRepository executionRepository;

    @Autowired
    private OmniExecutionDataRepository executionDataRepository;

    @Autowired
    private KafkaTemplate<String, Object> kafkaTemplate;

    @Autowired
    private WebSocketService webSocketService;

    @Transactional
    public String startWorkflow() {
        String executionId = UUID.randomUUID().toString();
        
        OmniExecution execution = new OmniExecution();
        execution.setExecutionId(executionId);
        execution.setStatus("RUNNING");
        execution.setCreatedAt(LocalDateTime.now());
        execution.setUpdatedAt(LocalDateTime.now());
        executionRepository.save(execution);

        String nodeADataId = UUID.randomUUID().toString();
        OmniExecutionData nodeAData = new OmniExecutionData();
        nodeAData.setExecutionDataId(nodeADataId);
        nodeAData.setExecutionId(executionId);
        nodeAData.setNodeId("NODE_A");
        nodeAData.setStatus("PENDING");
        nodeAData.setCreatedAt(LocalDateTime.now());
        nodeAData.setUpdatedAt(LocalDateTime.now());
        executionDataRepository.save(nodeAData);

        logger.info("Started workflow execution: {}", executionId);
        webSocketService.sendLog("Workflow started with execution ID: " + executionId);
        webSocketService.sendLog("Created Node A task with ID: " + nodeADataId);

        TaskMessage taskMessage = new TaskMessage(executionId, nodeADataId, "NODE_A", "PROCESS");
        kafkaTemplate.send("preseen-tasks", taskMessage);
        webSocketService.sendLog("Dispatched Node A task to Kafka");

        return executionId;
    }

    @KafkaListener(topics = "preseen-task-results")
    @Transactional
    public void handleTaskResult(String resultJson) {
        logger.info("Received task result JSON: {}", resultJson);
        
        try {
            com.fasterxml.jackson.databind.ObjectMapper objectMapper = new com.fasterxml.jackson.databind.ObjectMapper();
            TaskResultMessage result = objectMapper.readValue(resultJson, TaskResultMessage.class);
            logger.info("Parsed task result: {}", result);
            
            webSocketService.sendLog("Received result for " + result.getNodeId() + " - Status: " + result.getStatus());

            OmniExecutionData completedData = executionDataRepository.findByExecutionDataId(result.getExecutionDataId());
            if (completedData != null) {
                completedData.setStatus(result.getStatus());
                completedData.setResultData(result.getResultData());
                completedData.setUpdatedAt(LocalDateTime.now());
                executionDataRepository.save(completedData);
                webSocketService.sendLog("Updated " + result.getNodeId() + " status to " + result.getStatus());
            }

            if ("COMPLETED".equals(result.getStatus())) {
                if ("NODE_A".equals(result.getNodeId())) {
                    String nodeBDataId = UUID.randomUUID().toString();
                    OmniExecutionData nodeBData = new OmniExecutionData();
                    nodeBData.setExecutionDataId(nodeBDataId);
                    nodeBData.setExecutionId(result.getExecutionId());
                    nodeBData.setNodeId("NODE_B");
                    nodeBData.setStatus("PENDING");
                    nodeBData.setCreatedAt(LocalDateTime.now());
                    nodeBData.setUpdatedAt(LocalDateTime.now());
                    executionDataRepository.save(nodeBData);

                    TaskMessage taskMessage = new TaskMessage(result.getExecutionId(), nodeBDataId, "NODE_B", "PROCESS");
                    kafkaTemplate.send("preseen-tasks", taskMessage);
                    webSocketService.sendLog("Node A completed, dispatched Node B task with ID: " + nodeBDataId);

                } else if ("NODE_B".equals(result.getNodeId())) {
                    OmniExecution execution = executionRepository.findByExecutionId(result.getExecutionId());
                    if (execution != null) {
                        execution.setStatus("SUCCESS");
                        execution.setUpdatedAt(LocalDateTime.now());
                        executionRepository.save(execution);
                        webSocketService.sendLog("Workflow completed successfully! Execution ID: " + result.getExecutionId());
                    }
                }
            } else if ("FAILED".equals(result.getStatus())) {
                OmniExecution execution = executionRepository.findByExecutionId(result.getExecutionId());
                if (execution != null) {
                    execution.setStatus("FAILED");
                    execution.setUpdatedAt(LocalDateTime.now());
                    executionRepository.save(execution);
                    webSocketService.sendLog("Workflow failed at " + result.getNodeId() + ": " + result.getResultData());
                }
            }
        } catch (Exception e) {
            logger.error("Error processing task result: {}", e.getMessage(), e);
            webSocketService.sendLog("Error processing task result: " + e.getMessage());
        }
    }

    @Transactional
    public int recoverPendingWorkflows() {
        List<OmniExecutionData> pendingTasks = executionDataRepository.findByStatus("PENDING");
        webSocketService.sendLog("Found " + pendingTasks.size() + " pending tasks for recovery");
        
        for (OmniExecutionData task : pendingTasks) {
            TaskMessage taskMessage = new TaskMessage(task.getExecutionId(), task.getExecutionDataId(), task.getNodeId(), "PROCESS");
            kafkaTemplate.send("preseen-tasks", taskMessage);
            webSocketService.sendLog("Recovered and re-dispatched task: " + task.getNodeId() + " (ID: " + task.getExecutionDataId() + ")");
        }
        
        return pendingTasks.size();
    }
}
