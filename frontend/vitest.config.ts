import { defineConfig } from 'vitest/config'
import react from '@vitejs/plugin-react'

// Unit tests for the web UI. They run in jsdom (a simulated browser), so no server or
// real browser is needed. `npm run test:ci` also writes a JUnit report and coverage.
export default defineConfig({
    plugins: [react()],
    test: {
        environment: 'jsdom',
        include: ['test/**/*.test.{ts,tsx}'],
        setupFiles: ['test/setup.ts'],
        restoreMocks: true,
        coverage: {
            provider: 'v8',
            include: ['src/**/*.{ts,tsx}'],
            exclude: ['src/main.tsx', 'src/vite-env.d.ts', 'src/types/**'],
            reporter: ['text-summary', 'html', 'json-summary', 'cobertura'],
            reportsDirectory: 'reports/coverage',
            // The build fails if frontend coverage drops below these numbers.
            thresholds: { lines: 85, functions: 85, branches: 65, statements: 85 },
        },
    },
})
