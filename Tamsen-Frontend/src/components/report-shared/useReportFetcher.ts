import { useRef, useEffect, useCallback } from 'react';

/**
 * Prevents double-fire on mount and handles stale closures via refs.
 * Returns a ref to abort previous requests.
 */
export const useReportAbort = () => {
  const abortRef = useRef<AbortController | null>(null);
  useEffect(() => () => { abortRef.current?.abort(); }, []);
  return abortRef;
};

/**
 * Debounced function with cleanup on unmount.
 */
export const useDebounce = <T extends (...args: any[]) => void>(fn: T, ms = 300) => {
  const timerRef = useRef<ReturnType<typeof setTimeout> | null>(null);
  useEffect(() => () => { if (timerRef.current) clearTimeout(timerRef.current); }, []);
  return useCallback((...args: Parameters<T>) => {
    if (timerRef.current) clearTimeout(timerRef.current);
    timerRef.current = setTimeout(() => fn(...args), ms);
  }, [fn, ms]);
};

export default useReportAbort;
