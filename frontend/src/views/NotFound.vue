<template>
  <div class="not-found">
    <p class="code">404</p>
    <p class="desc">页面不存在，或者你访问的链接已经失效。</p>
    <el-button type="primary" @click="router.replace('/home')">返回工作台</el-button>
  </div>
</template>

<script setup>
import { useRouter } from 'vue-router'

const router = useRouter()
</script>

<style scoped>
.not-found {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  height: 100vh;
  gap: 12px;
}

.code {
  margin: 0;
  font-size: 56px;
  font-weight: 500;
  color: var(--el-text-color-placeholder);
  line-height: 1;
}

.desc {
  margin: 0 0 8px;
  font-size: 14px;
  color: var(--el-text-color-secondary);
}
</style>
