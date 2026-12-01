import { AxiosError, AxiosHeaders, type AxiosAdapter, type AxiosResponse } from 'axios';
import { describe, expect, it, vi } from 'vitest';
import { http, newIdempotencyKey, setUnauthorizedHandler, toUiError, tokenStore } from '../api/client';
import { catalogApi } from '../api/endpoints';

function httpError(status: number, data: unknown, url = '/orders') {
  const config = { url, headers: new AxiosHeaders() };
  return new AxiosError('failed', 'ERR_BAD_REQUEST', config, {},
    { status, data, config, headers: {}, statusText: '' } as AxiosResponse);
}

describe('toUiError', () => {
  it('keeps the server code, message, field details and reference', () => {
    const error = toUiError(httpError(400, {
      status: 400, code: 'VALIDATION_FAILED', message: 'Request validation failed', correlationId: 'abc',
      details: [{ field: 'email', message: 'must be a valid email address' }],
    }));

    expect(error).toEqual({
      code: 'VALIDATION_FAILED', message: 'Request validation failed', correlationId: 'abc',
      details: ['email: must be a valid email address'],
    });
  });

  it('explains rate limiting, which has an empty body', () => {
    expect(toUiError(httpError(429, '')).code).toBe('TOO_MANY_REQUESTS');
  });

  it('explains network failures and never leaks unknown errors', () => {
    expect(toUiError(new AxiosError('Network Error')).code).toBe('NETWORK_ERROR');
    expect(toUiError(new Error('internal stack detail')).message).toBe('Something went wrong.');
  });
});

describe('http client', () => {
  const rejectWith = (status: number): AxiosAdapter => async (config) => {
    throw httpError(status, {}, config.url);
  };

  it('sends the bearer token', async () => {
    tokenStore.set('abc.def.ghi');
    let sent: unknown;
    await http.get('/orders', {
      adapter: async (config) => {
        sent = config.headers.Authorization;
        return { data: {}, status: 200, statusText: 'OK', headers: {}, config };
      },
    });
    expect(sent).toBe('Bearer abc.def.ghi');
  });

  it('ends the session on 401, but not for a failed sign-in', async () => {
    const handler = vi.fn();
    setUnauthorizedHandler(handler);

    await expect(http.post('/auth/login', {}, { adapter: rejectWith(401) })).rejects.toThrow();
    expect(handler).not.toHaveBeenCalled();
    await expect(http.get('/orders', { adapter: rejectWith(401) })).rejects.toThrow();
    expect(handler).toHaveBeenCalledOnce();
  });

  it('does not send empty filters', async () => {
    const spy = vi.spyOn(http, 'get').mockResolvedValue({ data: {} });
    await catalogApi.products({ q: '', category: 'books', minPrice: '', page: 0 });
    expect(spy).toHaveBeenCalledWith('/products', { params: { category: 'books', page: 0 } });
    spy.mockRestore();
  });

  it('creates distinct idempotency keys', () => {
    expect(newIdempotencyKey()).not.toBe(newIdempotencyKey());
  });
});
