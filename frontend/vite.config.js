import { fileURLToPath, URL } from 'node:url'
import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'

export default defineConfig({
  plugins: [vue()],

  resolve: {
    alias: {
      '@': fileURLToPath(new URL('./src', import.meta.url))
    }
  },

  server: {
    port: 5173,
    host: '127.0.0.1',
    open: false,
    proxy: {
      // 后端 context-path 就是 /api，所以这里不做 rewrite，
      // /api/health 会原样转发到 http://127.0.0.1:8080/api/health
      '/api': {
        target: 'http://127.0.0.1:8080',
        changeOrigin: true
      }
    }
  },

  build: {
    outDir: 'dist',
    assetsDir: 'assets',
    sourcemap: false,
    chunkSizeWarningLimit: 1500,
    rollupOptions: {
      output: {
        // 把体积大的第三方库拆出来，避免单文件过大触发构建警告。
        // 用函数形式而不是对象形式：对象形式会在"暂时没引用该库"时生成空 chunk 并报警告。
        manualChunks(id) {
          if (!id.includes('node_modules')) return undefined
          if (id.includes('echarts') || id.includes('zrender')) return 'echarts'
          if (id.includes('element-plus') || id.includes('@element-plus')) return 'element'
          if (id.includes('/vue/') || id.includes('vue-router') || id.includes('/pinia/')) {
            return 'vue'
          }
          return undefined
        }
      }
    }
  }
})
