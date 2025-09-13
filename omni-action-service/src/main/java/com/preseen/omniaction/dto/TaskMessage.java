package com.preseen.omniaction.dto;

public class TaskMessage {
    private String executionId;
    private String executionDataId;
    private String nodeId;
    private String taskType;
    
    public TaskMessage() {}
    
    public TaskMessage(String executionId, String executionDataId, String nodeId, String taskType) {
        this.executionId = executionId;
        this.executionDataId = executionDataId;
        this.nodeId = nodeId;
        this.taskType = taskType;
    }
    
    public String getExecutionId() { return executionId; }
    public void setExecutionId(String executionId) { this.executionId = executionId; }
    
    public String getExecutionDataId() { return executionDataId; }
    public void setExecutionDataId(String executionDataId) { this.executionDataId = executionDataId; }
    
    public String getNodeId() { return nodeId; }
    public void setNodeId(String nodeId) { this.nodeId = nodeId; }
    
    public String getTaskType() { return taskType; }
    public void setTaskType(String taskType) { this.taskType = taskType; }
}
