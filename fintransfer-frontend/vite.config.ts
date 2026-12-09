import { defineConfig, loadEnv } from 'vite'
import react from '@vitejs/plugin-react'

// Tarayici /api isteklerini Vite uzerinden backend'e iletir; boylece CORS ayari gerekmez.
// Backend baska bir adreste ise .env.local dosyasina yazin: VITE_API_TARGET=http://localhost:8080
export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, '.', '')
  const target = env.VITE_API_TARGET || 'http://localhost:8080'
  return {
    plugins: [react()],
    server: { port: 5173, proxy: { '/api': target } },
  }
})
