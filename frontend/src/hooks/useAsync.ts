import { useCallback, useEffect, useRef, useState } from 'react';
import { toUiError, type UiError } from '../api/client';

/**
 * Loads data whenever `key` changes. Responses that arrive out of order are discarded, so fast
 * filter changes cannot show stale results.
 */
export function useAsync<T>(load: () => Promise<T>, key: string) {
  const [data, setData] = useState<T | null>(null);
  const [error, setError] = useState<UiError | null>(null);
  const [loading, setLoading] = useState(true);
  const latest = useRef(0);
  const loader = useRef(load);
  loader.current = load;

  const reload = useCallback(async () => {
    const request = ++latest.current;
    setLoading(true);
    try {
      const result = await loader.current();
      if (request === latest.current) {
        setData(result);
        setError(null);
      }
    } catch (failure) {
      if (request === latest.current) {
        setError(toUiError(failure));
        setData(null);
      }
    } finally {
      if (request === latest.current) setLoading(false);
    }
  }, []);

  useEffect(() => {
    void reload();
  }, [key, reload]);

  return { data, error, loading, reload, setData };
}
