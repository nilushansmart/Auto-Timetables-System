import apiClient from '../api/client';

const API_BASE_URL = import.meta.env.VITE_API_BASE_URL || 'http://localhost:8080/api/v1';

export function getPreSolveIssueMeta(code = '') {
  if (code === 'NO_TEACHING_SLOTS' || code === 'NO_CONSECUTIVE_SLOTS_FOR_DOUBLE_PERIOD') {
    return {
      category: 'Time Grid',
      route: '/time-grid',
      actionLabel: 'Fix in Time Grid',
    };
  }
  if (
    code === 'NO_ROOMS' ||
    code.startsWith('FIXED_ROOM_') ||
    code === 'NO_MATCHING_ROOM' ||
    code.startsWith('ROOM_') ||
    code === 'PARALLEL_GROUP_ROOM_SHORTAGE'
  ) {
    return {
      category: 'Rooms & Labs',
      route: '/rooms',
      actionLabel: 'Fix in Rooms',
    };
  }
  if (code.startsWith('TEACHER_') || code === 'INACTIVE_TEACHER' || code === 'PARALLEL_GROUP_TEACHER_CLASH') {
    return {
      category: 'Teachers',
      route: '/teachers',
      actionLabel: 'Fix in Teachers',
    };
  }
  if (code.startsWith('CLASS_')) {
    return {
      category: 'Classes',
      route: '/classes',
      actionLabel: 'Fix in Classes',
    };
  }
  return {
    category: 'Lessons & Groups',
    route: '/lessons',
    actionLabel: 'Fix in Lessons',
  };
}

export const solverService = {
  checkData: async (termId) => {
    const response = await apiClient.get('/solver/check', {
      params: { termId },
    });
    return response.data;
  },

  submitJob: async (termId, timeLimitSeconds = 30) => {
    const response = await apiClient.post('/solver/jobs', {
      termId: Number(termId),
      timeLimitSeconds: Number(timeLimitSeconds),
    });
    return response.data;
  },

  getJob: async (jobId) => {
    const response = await apiClient.get(`/solver/jobs/${jobId}`);
    return response.data;
  },

  listJobs: async (termId = null, params = {}) => {
    const queryParams = { size: 20, sort: 'queuedAt,desc', ...params };
    if (termId) {
      queryParams.termId = termId;
    }
    const response = await apiClient.get('/solver/jobs', { params: queryParams });
    return response.data;
  },

  cancelJob: async (jobId) => {
    const response = await apiClient.post(`/solver/jobs/${jobId}/cancel`);
    return response.data;
  },

  /**
   * Subscribe to Server-Sent Events using fetch() + ReadableStream so JWT Bearer auth headers work.
   * Automatically reconnects with exponential backoff when interrupted before a terminal status.
   */
  subscribeJobEvents: (
    jobId,
    { onEvent, onReconnecting, onConnected, onError, onComplete } = {}
  ) => {
    let closed = false;
    let activeController = null;
    let reconnectTimer = null;
    let attempt = 0;

    const terminalStatuses = new Set(['DONE', 'FAILED', 'CANCELLED']);

    const scheduleReconnect = async () => {
      if (closed) return;
      attempt += 1;
      const delayMs = Math.min(1000 * 2 ** (attempt - 1), 8000);
      onReconnecting?.(attempt, delayMs);

      reconnectTimer = setTimeout(async () => {
        if (closed) return;
        try {
          const latest = await solverService.getJob(jobId);
          onEvent?.(latest.status, latest);
          if (terminalStatuses.has(latest.status)) {
            onComplete?.(latest);
            return;
          }
        } catch (pollErr) {
          onError?.(pollErr);
        }
        connect();
      }, delayMs);
    };

    const connect = async () => {
      if (closed) return;
      activeController = new AbortController();

      try {
        const token = localStorage.getItem('token');
        const response = await fetch(`${API_BASE_URL}/solver/jobs/${jobId}/events`, {
          method: 'GET',
          headers: {
            Accept: 'text/event-stream',
            ...(token ? { Authorization: `Bearer ${token}` } : {}),
          },
          signal: activeController.signal,
        });

        if (!response.ok) {
          throw new Error(`SSE stream failed with HTTP ${response.status}`);
        }
        if (!response.body) {
          throw new Error('SSE stream body unavailable');
        }

        attempt = 0;
        onConnected?.();

        const reader = response.body.getReader();
        const decoder = new TextDecoder('utf-8');
        let buffer = '';
        let currentEvent = 'message';
        let dataLines = [];
        let sawTerminal = false;

        const flushFrame = () => {
          if (dataLines.length === 0) {
            currentEvent = 'message';
            return;
          }
          const rawData = dataLines.join('\n');
          dataLines = [];
          const eventName = currentEvent || 'message';
          currentEvent = 'message';

          let parsed = rawData;
          try {
            parsed = JSON.parse(rawData);
          } catch {
            // plain text / heartbeat keepalive
          }

          onEvent?.(eventName, parsed);

          const statusVal =
            typeof parsed === 'object' && parsed !== null ? parsed.status : eventName;
          if (terminalStatuses.has(statusVal)) {
            sawTerminal = true;
            onComplete?.(parsed);
          }
        };

        while (!closed) {
          const { value, done } = await reader.read();
          if (done) break;
          buffer += decoder.decode(value, { stream: true });

          const lines = buffer.split(/\r?\n/);
          buffer = lines.pop() ?? '';

          for (const line of lines) {
            if (line === '') {
              flushFrame();
              if (sawTerminal) {
                closed = true;
                reader.cancel().catch(() => {});
                return;
              }
            } else if (line.startsWith(':')) {
              // SSE comment / heartbeat
            } else if (line.startsWith('event:')) {
              currentEvent = line.slice(6).trim();
            } else if (line.startsWith('data:')) {
              dataLines.push(line.slice(5).trimStart());
            }
          }
        }

        if (!closed && !sawTerminal) {
          await scheduleReconnect();
        }
      } catch (err) {
        if (closed || err.name === 'AbortError') {
          return;
        }
        onError?.(err);
        await scheduleReconnect();
      }
    };

    connect();

    return () => {
      closed = true;
      if (reconnectTimer) clearTimeout(reconnectTimer);
      if (activeController) activeController.abort();
    };
  },
};

export default solverService;
