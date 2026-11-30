import { defineConfig } from 'vite';

// In development, forward API calls to the Spring Boot backend (backend/, port 8080)
// so the app and the API share one origin, as they will in production.
export default defineConfig({
  server: {
    proxy: { '/api': 'http://localhost:8080' },
  },
});
