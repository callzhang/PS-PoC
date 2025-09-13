package com.preseen.omnimain.controller;

import com.preseen.omnimain.service.WorkflowOrchestrationService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/poc")
@CrossOrigin(origins = "*")
public class WorkflowController {

    @Autowired
    private WorkflowOrchestrationService workflowService;

    @PostMapping("/execute")
    public ResponseEntity<Map<String, String>> executeWorkflow() {
        try {
            String executionId = workflowService.startWorkflow();
            return ResponseEntity.ok(Map.of(
                "status", "started",
                "executionId", executionId,
                "message", "Workflow execution started successfully"
            ));
        } catch (Exception e) {
            return ResponseEntity.internalServerError().body(Map.of(
                "status", "error",
                "message", "Failed to start workflow: " + e.getMessage()
            ));
        }
    }

    @PostMapping("/recover")
    public ResponseEntity<Map<String, String>> recoverWorkflows() {
        try {
            int recoveredCount = workflowService.recoverPendingWorkflows();
            return ResponseEntity.ok(Map.of(
                "status", "recovered",
                "count", String.valueOf(recoveredCount),
                "message", "Recovered " + recoveredCount + " pending workflows"
            ));
        } catch (Exception e) {
            return ResponseEntity.internalServerError().body(Map.of(
                "status", "error",
                "message", "Failed to recover workflows: " + e.getMessage()
            ));
        }
    }
}
