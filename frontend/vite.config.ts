import { defineConfig } from 'vite'
import { svelte } from '@sveltejs/vite-plugin-svelte'

export default defineConfig(({ mode }) => ({
  plugins: [svelte()],
  // Relative base so the same build works behind any path and inside a wrapped Android app.
  base: './',
  // open.html is for people without an account (see src/open). The guest site gets only that page.
  build:
    mode === 'guest'
      ? { outDir: 'dist-guest', rolldownOptions: { input: ['open.html'] } }
      : { rolldownOptions: { input: ['index.html', 'open.html'] } },
  server: {
    proxy: { '/api': 'http://127.0.0.1:8000' },
  },
}))
