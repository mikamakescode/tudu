import { defineConfig } from 'vite'
import { svelte } from '@sveltejs/vite-plugin-svelte'

export default defineConfig({
  plugins: [svelte()],
  // Relative base so the same build works behind any path and inside a wrapped Android app.
  base: './',
  server: {
    proxy: { '/api': 'http://127.0.0.1:8000' },
  },
})
