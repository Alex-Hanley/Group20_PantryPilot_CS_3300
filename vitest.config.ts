import { defineConfig } from 'vitest/config';

export default defineConfig({
  test: {
    include: ['src/**/*.test.ts'],
    coverage: { provider: 'v8', include: ['src/pantry.ts', 'src/waste.ts', 'src/mealPlan.ts'], reporter: ['text'] },
  },
});
