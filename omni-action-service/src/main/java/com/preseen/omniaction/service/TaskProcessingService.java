package com.preseen.omniaction.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.preseen.omniaction.dto.TaskMessage;
import com.preseen.omniaction.dto.TaskResultMessage;
import com.preseen.omniaction.entity.TaskExecution;
import com.preseen.omniaction.repository.TaskExecutionRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TaskProcessingService {
    
    private static final Logger logger = LoggerFactory.getLogger(TaskProcessingService.class);
    private static final String RESULTS_TOPIC = "preseen-task-results";
    
    @Autowired
    private TaskExecutionRepository taskExecutionRepository;
    
    @Autowired
    private KafkaTemplate<String, String> kafkaTemplate;
    
    private final ObjectMapper objectMapper = new ObjectMapper();
    
    @KafkaListener(topics = "preseen-tasks", groupId = "omni-action-service")
    public void processTask(com.preseen.omnimain.dto.TaskMessage task) {
        logger.info("Received task: executionId={}, nodeId={}", task.getExecutionId(), task.getNodeId());
        executeTask(task);
    }
    
    @Transactional
    public void executeTask(com.preseen.omnimain.dto.TaskMessage task) {
        logger.info("Processing task for execution: {}, node: {}", 
                   task.getExecutionId(), task.getNodeId());
        
        if (taskExecutionRepository.existsByExecutionDataId(task.getExecutionDataId())) {
            logger.info("Task {} already processed, skipping", task.getExecutionDataId());
            return;
        }
        
        TaskExecution taskExecution = new TaskExecution();
        taskExecution.setExecutionDataId(task.getExecutionDataId());
        taskExecution.setStatus("PROCESSING");
        taskExecutionRepository.save(taskExecution);
        
        logger.info("Started processing {} for execution {}", task.getNodeId(), task.getExecutionId());
        
        try {
            Thread.sleep(5000);
            
            taskExecution.setStatus("COMPLETED");
            taskExecutionRepository.save(taskExecution);
            
            String resultData = "Processed " + task.getNodeId() + " successfully at " + 
                              java.time.LocalDateTime.now();
            
            TaskResultMessage result = new TaskResultMessage(
                task.getExecutionId(),
                task.getExecutionDataId(),
                task.getNodeId(),
                "COMPLETED",
                resultData
            );
            
            String resultJson = objectMapper.writeValueAsString(result);
            kafkaTemplate.send(RESULTS_TOPIC, resultJson);
            
            logger.info("Completed processing {} for execution {}", task.getNodeId(), task.getExecutionId());
            
        } catch (InterruptedException e) {
            logger.error("Task processing interrupted: {}", e.getMessage());
            taskExecution.setStatus("FAILED");
            taskExecutionRepository.save(taskExecution);
            Thread.currentThread().interrupt();
            
        } catch (JsonProcessingException e) {
            logger.error("Error serializing result message: {}", e.getMessage());
            taskExecution.setStatus("FAILED");
            taskExecutionRepository.save(taskExecution);
        }
    }
}
