import { defineConfig } from '@playwright/test';

export default defineConfig({
  testDir: './tests',
  use: { baseURL: 'http://127.0.0.1:5173', browserName: 'chromium' },
  webServer: { command: 'npm run dev -- --host 127.0.0.1', env: { VITE_LOCAL_DEMO: 'true' }, url: 'http://127.0.0.1:5173' },
});
