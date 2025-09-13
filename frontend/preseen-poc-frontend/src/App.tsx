import React, { useState, useEffect, useRef } from 'react';
import { Button } from '@/components/ui/button';
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card';
import { Badge } from '@/components/ui/badge';
import { ScrollArea } from '@/components/ui/scroll-area';
import { Play, RotateCcw, Activity } from 'lucide-react';
import SockJS from 'sockjs-client';
import { Stomp } from '@stomp/stompjs';

interface LogMessage {
  id: number;
  message: string;
  timestamp: string;
}

function App() {
  const [logs, setLogs] = useState<LogMessage[]>([]);
  const [isExecuting, setIsExecuting] = useState(false);
  const [connectionStatus, setConnectionStatus] = useState<'connecting' | 'connected' | 'disconnected'>('disconnected');
  const stompClientRef = useRef<any>(null);
  const logIdRef = useRef(0);

  const API_URL = import.meta.env.VITE_API_URL || 'http://localhost:8080';
  const WS_URL = import.meta.env.VITE_WS_URL || 'http://localhost:8080';

  useEffect(() => {
    connectWebSocket();
    return () => {
      if (stompClientRef.current) {
        stompClientRef.current.disconnect();
      }
    };
  }, []);

  const connectWebSocket = () => {
    setConnectionStatus('connecting');
    
    const socket = new SockJS(`${WS_URL}/ws`);
    const stompClient = Stomp.over(socket);
    
    stompClient.connect({}, 
      () => {
        console.log('Connected to WebSocket');
        setConnectionStatus('connected');
        
        stompClient.subscribe('/topic/logs', (message) => {
          const logMessage = message.body;
          addLog(logMessage);
        });
      },
      (error: any) => {
        console.error('WebSocket connection error:', error);
        setConnectionStatus('disconnected');
        setTimeout(connectWebSocket, 3000);
      }
    );
    
    stompClientRef.current = stompClient;
  };

  const addLog = (message: string) => {
    const newLog: LogMessage = {
      id: logIdRef.current++,
      message,
      timestamp: new Date().toLocaleTimeString()
    };
    setLogs(prev => [...prev, newLog]);
  };

  const executeWorkflow = async () => {
    setIsExecuting(true);
    addLog('Triggering workflow execution...');
    
    try {
      const response = await fetch(`${API_URL}/poc/execute`, {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
        },
      });
      
      if (response.ok) {
        const result = await response.json();
        addLog(`Workflow started with ID: ${result.executionId}`);
      } else {
        addLog('Failed to start workflow');
      }
    } catch (error) {
      addLog(`Error starting workflow: ${error}`);
    } finally {
      setIsExecuting(false);
    }
  };

  const recoverWorkflows = async () => {
    addLog('Triggering workflow recovery...');
    
    try {
      const response = await fetch(`${API_URL}/poc/recover`, {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
        },
      });
      
      if (response.ok) {
        addLog('Recovery initiated successfully');
      } else {
        addLog('Failed to initiate recovery');
      }
    } catch (error) {
      addLog(`Error during recovery: ${error}`);
    }
  };

  const clearLogs = () => {
    setLogs([]);
    logIdRef.current = 0;
  };

  const getConnectionBadge = () => {
    switch (connectionStatus) {
      case 'connected':
        return <Badge variant="default" className="bg-green-500">Connected</Badge>;
      case 'connecting':
        return <Badge variant="secondary">Connecting...</Badge>;
      case 'disconnected':
        return <Badge variant="destructive">Disconnected</Badge>;
    }
  };

  return (
    <div className="min-h-screen bg-gray-50 p-8">
      <div className="max-w-6xl mx-auto space-y-6">
        <div className="text-center">
          <h1 className="text-3xl font-bold text-gray-900 mb-2">
            PreSeen PoC - Workflow Orchestration
          </h1>
          <p className="text-gray-600">
            Master-Slave Architecture with Fault Tolerance Demo
          </p>
        </div>

        <div className="grid grid-cols-1 lg:grid-cols-3 gap-6">
          {/* Control Panel */}
          <Card className="lg:col-span-1">
            <CardHeader>
              <CardTitle className="flex items-center gap-2">
                <Activity className="h-5 w-5" />
                Control Panel
              </CardTitle>
              <CardDescription>
                Trigger workflows and manage system state
              </CardDescription>
            </CardHeader>
            <CardContent className="space-y-4">
              <div className="flex items-center justify-between">
                <span className="text-sm font-medium">WebSocket Status:</span>
                {getConnectionBadge()}
              </div>
              
              <div className="space-y-3">
                <Button 
                  onClick={executeWorkflow} 
                  disabled={isExecuting || connectionStatus !== 'connected'}
                  className="w-full"
                >
                  <Play className="h-4 w-4 mr-2" />
                  {isExecuting ? 'Executing...' : 'Start PoC Workflow'}
                </Button>
                
                <Button 
                  onClick={recoverWorkflows} 
                  variant="outline"
                  disabled={connectionStatus !== 'connected'}
                  className="w-full"
                >
                  <RotateCcw className="h-4 w-4 mr-2" />
                  Recover Workflows
                </Button>
                
                <Button 
                  onClick={clearLogs} 
                  variant="secondary"
                  className="w-full"
                >
                  Clear Logs
                </Button>
              </div>

              <div className="pt-4 border-t">
                <h4 className="font-medium mb-2">Test Scenarios:</h4>
                <div className="text-sm text-gray-600 space-y-1">
                  <p>1. Normal execution: Click "Start PoC Workflow"</p>
                  <p>2. Slave crash: Start workflow, kill Slave during Node A</p>
                  <p>3. Master crash: Start workflow, kill Master after Node A</p>
                  <p>4. Recovery: Use "Recover Workflows" after crashes</p>
                </div>
              </div>
            </CardContent>
          </Card>

          {/* Real-time Logs */}
          <Card className="lg:col-span-2">
            <CardHeader>
              <CardTitle>Real-time Execution Logs</CardTitle>
              <CardDescription>
                Live updates from Master and Slave services
              </CardDescription>
            </CardHeader>
            <CardContent>
              <ScrollArea className="h-96 w-full border rounded-md p-4 bg-gray-900 text-green-400 font-mono text-sm">
                {logs.length === 0 ? (
                  <div className="text-gray-500 text-center py-8">
                    No logs yet. Start a workflow to see real-time updates.
                  </div>
                ) : (
                  <div className="space-y-1">
                    {logs.map((log) => (
                      <div key={log.id} className="flex gap-2">
                        <span className="text-gray-400 shrink-0">[{log.timestamp}]</span>
                        <span>{log.message}</span>
                      </div>
                    ))}
                  </div>
                )}
              </ScrollArea>
            </CardContent>
          </Card>
        </div>

        {/* Architecture Overview */}
        <Card>
          <CardHeader>
            <CardTitle>System Architecture</CardTitle>
            <CardDescription>
              Current PoC demonstrates Node A → Node B workflow with fault tolerance
            </CardDescription>
          </CardHeader>
          <CardContent>
            <div className="grid grid-cols-1 md:grid-cols-4 gap-4 text-center">
              <div className="p-4 border rounded-lg">
                <h4 className="font-medium">Frontend</h4>
                <p className="text-sm text-gray-600">React + WebSocket</p>
              </div>
              <div className="p-4 border rounded-lg">
                <h4 className="font-medium">Master Service</h4>
                <p className="text-sm text-gray-600">OmniMainService:8080</p>
              </div>
              <div className="p-4 border rounded-lg">
                <h4 className="font-medium">Slave Service</h4>
                <p className="text-sm text-gray-600">OmniActionService:8081</p>
              </div>
              <div className="p-4 border rounded-lg">
                <h4 className="font-medium">Infrastructure</h4>
                <p className="text-sm text-gray-600">PostgreSQL + Kafka</p>
              </div>
            </div>
          </CardContent>
        </Card>
      </div>
    </div>
  );
}

export default App;
