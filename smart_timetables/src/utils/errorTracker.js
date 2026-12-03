const ERROR_TRACKING_ENDPOINT = import.meta.env.VITE_ERROR_TRACKING_URL || '';

export function reportFrontendError(error, context = {}) {
  const payload = {
    timestamp: new Date().toISOString(),
    message: error?.message || String(error),
    stack: error?.stack || null,
    url: typeof window !== 'undefined' ? window.location.pathname : null,
    context,
  };

  if (import.meta.env.DEV) {
    console.error('[FrontendErrorTracker]', payload);
  }

  if (ERROR_TRACKING_ENDPOINT && typeof navigator !== 'undefined' && navigator.sendBeacon) {
    try {
      const blob = new Blob([JSON.stringify(payload)], { type: 'application/json' });
      navigator.sendBeacon(ERROR_TRACKING_ENDPOINT, blob);
    } catch {
      // Non-blocking error telemetry hook
    }
  }
}

export default reportFrontendError;
