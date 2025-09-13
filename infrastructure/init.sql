
CREATE TABLE omni_executions (
    id SERIAL PRIMARY KEY,
    execution_id VARCHAR(255) UNIQUE NOT NULL,
    status VARCHAR(50) NOT NULL DEFAULT 'PENDING',
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE omni_execution_data (
    id SERIAL PRIMARY KEY,
    execution_data_id VARCHAR(255) UNIQUE NOT NULL,
    execution_id VARCHAR(255) NOT NULL,
    node_id VARCHAR(255) NOT NULL,
    status VARCHAR(50) NOT NULL DEFAULT 'PENDING',
    result_data TEXT,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (execution_id) REFERENCES omni_executions(execution_id)
);

CREATE TABLE task_executions (
    id SERIAL PRIMARY KEY,
    execution_data_id VARCHAR(255) UNIQUE NOT NULL,
    status VARCHAR(50) NOT NULL,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_omni_executions_execution_id ON omni_executions(execution_id);
CREATE INDEX idx_omni_execution_data_execution_id ON omni_execution_data(execution_id);
CREATE INDEX idx_omni_execution_data_execution_data_id ON omni_execution_data(execution_data_id);
CREATE INDEX idx_omni_execution_data_status ON omni_execution_data(status);
CREATE INDEX idx_task_executions_execution_data_id ON task_executions(execution_data_id);
