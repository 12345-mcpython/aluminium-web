import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'

// The built page is served by Spring from src/main/resources/static, so a build is all it takes to ship it.
export default defineConfig({
  plugins: [vue()],
  build: {
    outDir: '../src/main/resources/static',
    emptyOutDir: true
  },
  server: {
    proxy: { '/api': 'http://localhost:8080' }
  }
})
