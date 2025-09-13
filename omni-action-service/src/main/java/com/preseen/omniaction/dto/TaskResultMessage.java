package com.preseen.omniaction.dto;

public class TaskResultMessage {
    private String executionId;
    private String executionDataId;
    private String nodeId;
    private String status;
    private String resultData;
    
    public TaskResultMessage() {}
    
    public TaskResultMessage(String executionId, String executionDataId, String nodeId, String status, String resultData) {
        this.executionId = executionId;
        this.executionDataId = executionDataId;
        this.nodeId = nodeId;
        this.status = status;
        this.resultData = resultData;
    }
    
    public String getExecutionId() { return executionId; }
    public void setExecutionId(String executionId) { this.executionId = executionId; }
    
    public String getExecutionDataId() { return executionDataId; }
    public void setExecutionDataId(String executionDataId) { this.executionDataId = executionDataId; }
    
    public String getNodeId() { return nodeId; }
    public void setNodeId(String nodeId) { this.nodeId = nodeId; }
    
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    
    public String getResultData() { return resultData; }
    public void setResultData(String resultData) { this.resultData = resultData; }
}
