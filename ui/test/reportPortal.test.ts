import { describe, expect, it } from 'vitest';

import { createReportPortal, strayRequests } from './reportPortal';

describe('the stand-in of ReportPortal', () => {
  it.each([
    ['get', '/api/v1/else/settings/notification'],
    ['get', '/api/v2/demo/settings/notification'],
    ['get', '/api/v1/demo/settings/notification/1'],
    ['patch', '/api/v1/demo/settings/notification'],
    ['post', '/api/v1/demo/launch/names'],
    ['get', '/api/v1/demo/unknown'],
    ['put', '/api/v1/plugin/demo/telegram/common/unknown'],
    ['get', '/api/v1/plugin/demo/telegram/common/showChats'],
    ['put', '/api/v1/plugin/demo/email/common/showChats'],
    ['put', '/api/v1/plugin/else/telegram/common/showChats'],
    ['put', '/api/v2/plugin/demo/telegram/common/showChats'],
  ])('refuses %s %s and remembers it', async (method, url) => {
    const { props, state } = createReportPortal();
    const before = state.rules;
    await expect(props.utils.fetch(url, { method, data: { chatIds: [] } })).rejects.toThrow();
    expect(state.rules).toBe(before);
    expect(strayRequests.splice(0)).toHaveLength(1);
  });
});
